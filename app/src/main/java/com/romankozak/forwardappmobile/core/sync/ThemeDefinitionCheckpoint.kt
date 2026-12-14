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

internal const val THEME_DEFINITIONS = "theme_definitions"
private const val MAX_DEFINITION_EDITS = 64

// One revision may change appearance, the dated switch or both. A receiver may already have an intermediate
// result from the reverse direction. Replaying the remaining commands preserves
// those same intermediate revisions in its own journal for the next peer.
private data class DefinitionEdit(
    @SerializedName("decision") val decision: DayThemeCarryDecision?,
    @SerializedName("colorArgb") val colorArgb: Long?,
    @SerializedName("iconKey") val iconKey: String?,
    @SerializedName("version") val version: Long,
    @SerializedName("updatedAt") val updatedAt: Long,
    @SerializedName("digest") val digest: String,
)

private data class DefinitionChanges(@SerializedName("edits") val edits: List<DefinitionEdit>)

// Equal intent at the same version may have different write clocks. Title and
// description are Orientation projections and never travel with these edits.
private fun ThemeDefinitionSnapshot.definitionDigest() =
    dayFingerprint(copy(title = "", description = "", updatedAt = 0, syncedAt = null))

internal suspend fun AppDatabase.checkpointDefinition(id: String): ThemeDefinitionSnapshot {
    val sql = openHelper.writableDatabase
    val bytes = sql.dayTextByteExpression(THEME_DEFINITIONS)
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
    throw WorkspaceFullRequired("Missing Theme Orientation")
}

private suspend fun AppDatabase.replayDefinitionEdit(
    before: ThemeDefinitionSnapshot, edit: DefinitionEdit,
): ThemeDefinitionSnapshot {
    val decision = edit.decision
    if (decision == null && edit.colorArgb == null && edit.iconKey == null) {
        requireWorkspaceCoverage(edit.version == before.version) { "Invalid theme clock edit" }
        return before.copy(updatedAt = maxOf(before.updatedAt, edit.updatedAt))
    }
    requireWorkspaceCoverage(before.version < Long.MAX_VALUE && edit.version == before.version + 1 &&
        (edit.colorArgb == null || edit.colorArgb != before.colorArgb) &&
        (edit.iconKey == null || (edit.iconKey != before.iconKey && edit.iconKey.isNotBlank() &&
            edit.iconKey.toByteArray().size <= DAY_TEXT_BYTES))) {
        "Invalid Day theme definition edit"
    }
    val next = before.copy(colorArgb = edit.colorArgb ?: before.colorArgb, iconKey = edit.iconKey ?: before.iconKey,
        version = edit.version, updatedAt = edit.updatedAt)
    if (decision == null) return next
    val enabled = before.carryRule?.switchOn(decision.afterDayStartMillis) ?: before.carryForward
    requireWorkspaceCoverage(decision.enabled != enabled && decision.budgetPercent in 0..100 && decision.sourceDayPlanId.isNotBlank()) {
        "Invalid Day theme switch transition"
    }
    requireThemeCarrySource(before.id, decision.sourceDayPlanId, decision.afterDayStartMillis)
    return next.copy(carryForward = decision.enabled, carryRule = before.decideCarry(decision))
}

internal suspend fun AppDatabase.writeThemeDefinition(id: String, after: Long, json: JsonWriter) {
    val final = checkpointDefinition(id)
    val base = final.toCanonicalEntity()
    val edits = mutableListOf<DefinitionEdit>()
    var next = final
    openHelper.writableDatabase.query("""SELECT version,updatedAt,payload,priorCarryForward,priorThemeColor,priorThemeIcon
        FROM day_checkpoint_changes WHERE family=? AND rowId=? AND sequence>? ORDER BY sequence DESC""",
        arrayOf<Any?>(THEME_DEFINITIONS, id, after)).use { rows ->
        requireWorkspaceCoverage(rows.count in 1..MAX_DEFINITION_EDITS) { "Large theme edit history" }
        while (rows.moveToNext()) {
            val old = base.copy(version = rows.getLong(0), updatedAt = rows.getLong(1),
                carryRuleJson = rows.getString(2), carryForward = rows.getInt(3) != 0,
                colorArgb = rows.getLong(4), iconKey = rows.getString(5)).toCanonicalSnapshot()
            val decision = if (next.carryRule == old.carryRule) null else next.carryRule?.decisions?.lastOrNull()
            val edit = DefinitionEdit(decision, next.colorArgb.takeIf { it != old.colorArgb },
                next.iconKey.takeIf { it != old.iconKey }, next.version, next.updatedAt, next.definitionDigest())
            requireWorkspaceCoverage(replayDefinitionEdit(old, edit) == next) { "Unsupported theme definition replacement" }
            edits.add(edit)
            next = old
        }
    }
    json.beginObject().name("family").value(THEME_DEFINITIONS).name("id").value(id)
        .name("previous").beginArray().value(next.definitionDigest()).endArray()
    json.writeCheckpointImage(DefinitionChanges(edits.asReversed()), themeEndpoint(id), "endpoints")
}

internal suspend fun AppDatabase.applyThemeDefinition(row: Map<String, Any?>, id: String, limit: Int): Int {
    val edits = row.checkpointImage(DefinitionChanges::class.java, "endpoints").edits
    require(edits.size in 1..minOf(MAX_DEFINITION_EDITS, limit)) { "Too many theme definition edits" }
    require(row.required<String>("endpoints") == themeEndpoint(id)) { "Different Theme Orientation" }
    val first = requireNotNull(row.required<Set<*>>("previous").singleOrNull() as? String)
    var current = checkpointDefinition(id)
    val digest = current.definitionDigest()
    val matched = edits.indexOfLast { it.digest == digest && it.version == current.version }
    require(matched >= 0 || digest == first) { "Conflicting Day theme definition" }
    val dao = canonicalDayThemeDao()
    if (matched == edits.lastIndex && edits.last().updatedAt > current.updatedAt) {
        // The full merge winner for identical revisions is the later clock.
        current = current.copy(updatedAt = edits.last().updatedAt)
        dao.upsertThemeDefinitions(listOf(current.toCanonicalEntity()))
    }
    for (index in matched + 1 until edits.size) {
        val edit = edits[index]
        val next = replayDefinitionEdit(current, edit)
        require(next.definitionDigest() == edit.digest) { "Incomplete Day theme definition edit" }
        val entity = next.toCanonicalEntity()
        requireWorkspaceCoverage((entity.carryRuleJson?.toByteArray()?.size ?: 0) <= DAY_TEXT_BYTES) {
            "Large Day theme carry rule"
        }
        if (next != current) dao.upsertThemeDefinitions(listOf(entity))
        current = next
    }
    check(checkpointDefinition(id) == current)
    return edits.size
}
