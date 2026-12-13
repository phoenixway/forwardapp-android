package com.romankozak.forwardappmobile.core.sync

import com.google.gson.annotations.SerializedName
import com.google.gson.stream.JsonWriter
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalEntity
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.requireValidCanonicalDayThemePayload
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayThemeCarryDecision
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.ThemeDefinitionSnapshot
import com.romankozak.forwardappmobile.data.daythemes.decideCarry
import com.romankozak.forwardappmobile.data.orientation.requireLiveThemeSubjectId
import com.romankozak.forwardappmobile.database.AppDatabase

internal const val THEME_CARRY = "theme_definitions"
private const val MAX_SWITCH_EDITS = 64

// Only the changed decisions travel. A receiver may already have an intermediate
// result from the reverse direction. Replaying the remaining commands preserves
// those same intermediate revisions in its own journal for the next peer.
private data class SwitchEdit(
    @SerializedName("decision") val decision: DayThemeCarryDecision?,
    @SerializedName("version") val version: Long,
    @SerializedName("updatedAt") val updatedAt: Long,
    @SerializedName("digest") val digest: String,
)

private data class CarryChanges(@SerializedName("edits") val edits: List<SwitchEdit>)

// Equal intent at the same version may have different write clocks. Title and
// description are Orientation projections and must never be supplied by a switch.
private fun ThemeDefinitionSnapshot.carryDigest() =
    dayFingerprint(copy(title = "", description = "", updatedAt = 0, syncedAt = null))

internal suspend fun AppDatabase.carryDefinition(id: String): ThemeDefinitionSnapshot {
    val sql = openHelper.writableDatabase
    val bytes = sql.dayTextByteExpression(THEME_CARRY)
    sql.query("""SELECT $bytes, coalesce(length(CAST(carryRuleJson AS BLOB)),0)
        FROM theme_definitions WHERE id=? AND archived=0 AND isDeleted=0""", arrayOf(id)).use {
        requireWorkspaceCoverage(it.moveToFirst() && it.getLong(0) <= 32768 && it.getLong(1) <= DAY_TEXT_BYTES) {
            "Unavailable or oversized theme definition"
        }
    }
    val definition = requireNotNull(canonicalDayThemeDao().getThemeDefinitionById(id)).toCanonicalSnapshot()
    requireValidCanonicalDayThemePayload(SnapshotBundle(themeDefinitions = listOf(definition),
        dayThemes = emptyList(), dayThemeAssignmentDocuments = emptyList()))
    return definition.copy(syncedAt = null)
}

private suspend fun AppDatabase.themeEndpoint(id: String): String = try {
    dayFingerprint(orientationDao().requireLiveThemeSubjectId(id))
} catch (_: IllegalArgumentException) {
    throw WorkspaceFullRequired("Missing carry Orientation")
}

private suspend fun AppDatabase.replaySwitch(
    before: ThemeDefinitionSnapshot, edit: SwitchEdit,
): ThemeDefinitionSnapshot {
    val decision = edit.decision
    if (decision == null) {
        requireWorkspaceCoverage(before.carryRule != null && edit.version == before.version) { "Invalid carry clock edit" }
        return before.copy(updatedAt = maxOf(before.updatedAt, edit.updatedAt))
    }
    val enabled = before.carryRule?.switchOn(decision.afterDayStartMillis) ?: before.carryForward
    requireWorkspaceCoverage(before.version < Long.MAX_VALUE && edit.version == before.version + 1 &&
        decision.enabled != enabled && decision.budgetPercent in 0..100 && decision.sourceDayPlanId.isNotBlank()) {
        "Invalid Day theme switch transition"
    }
    requireThemeCarrySource(before.id, decision.sourceDayPlanId, decision.afterDayStartMillis)
    return before.copy(carryForward = decision.enabled, carryRule = before.decideCarry(decision),
        version = edit.version, updatedAt = edit.updatedAt)
}

internal suspend fun AppDatabase.writeThemeCarry(id: String, after: Long, json: JsonWriter) {
    val final = carryDefinition(id)
    val base = final.toCanonicalEntity()
    val edits = mutableListOf<SwitchEdit>()
    var next = final
    openHelper.writableDatabase.query("""SELECT version,updatedAt,payload,priorCarryForward
        FROM day_checkpoint_changes WHERE family=? AND rowId=? AND sequence>? ORDER BY sequence DESC""",
        arrayOf<Any?>(THEME_CARRY, id, after)).use { rows ->
        requireWorkspaceCoverage(rows.count in 1..MAX_SWITCH_EDITS) { "Large carry edit history" }
        while (rows.moveToNext()) {
            val old = base.copy(version = rows.getLong(0), updatedAt = rows.getLong(1),
                carryRuleJson = rows.getString(2), carryForward = rows.getInt(3) != 0).toCanonicalSnapshot()
            val decision = if (next.version == old.version) null else next.carryRule?.decisions?.lastOrNull()
            val edit = SwitchEdit(decision, next.version, next.updatedAt, next.carryDigest())
            requireWorkspaceCoverage(replaySwitch(old, edit) == next) { "Unsupported theme rule replacement" }
            edits.add(edit)
            next = old
        }
    }
    json.beginObject().name("family").value(THEME_CARRY).name("id").value(id)
        .name("previous").beginArray().value(next.carryDigest()).endArray()
    json.writeCheckpointImage(CarryChanges(edits.asReversed()), themeEndpoint(id), "endpoints")
}

internal suspend fun AppDatabase.applyThemeCarry(row: Map<String, Any?>, id: String, limit: Int): Int {
    val edits = row.checkpointImage(CarryChanges::class.java, "endpoints").edits
    require(edits.size in 1..minOf(MAX_SWITCH_EDITS, limit)) { "Too many theme switch edits" }
    require(row.required<String>("endpoints") == themeEndpoint(id)) { "Different carry Orientation" }
    val first = requireNotNull(row.required<Set<*>>("previous").singleOrNull() as? String)
    var current = carryDefinition(id)
    val digest = current.carryDigest()
    val matched = edits.indexOfLast { it.digest == digest && it.version == current.version }
    require(matched >= 0 || digest == first) { "Conflicting Day theme carry rule" }
    val dao = canonicalDayThemeDao()
    if (matched == edits.lastIndex && edits.last().updatedAt > current.updatedAt) {
        // The full merge winner for identical revisions is the later clock.
        current = current.copy(updatedAt = edits.last().updatedAt)
        dao.upsertThemeDefinitions(listOf(current.toCanonicalEntity()))
    }
    for (index in matched + 1 until edits.size) {
        val edit = edits[index]
        val next = replaySwitch(current, edit)
        require(next.carryDigest() == edit.digest) { "Incomplete Day theme carry edit" }
        val entity = next.toCanonicalEntity()
        requireWorkspaceCoverage(requireNotNull(entity.carryRuleJson).toByteArray().size <= DAY_TEXT_BYTES) {
            "Large Day theme carry rule"
        }
        if (next != current) dao.upsertThemeDefinitions(listOf(entity))
        current = next
    }
    check(carryDefinition(id) == current)
    return edits.size
}
