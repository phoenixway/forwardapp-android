package com.romankozak.forwardappmobile.core.sync

import androidx.sqlite.db.SupportSQLiteDatabase
import com.google.gson.stream.JsonWriter
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalEntity
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayThemeSnapshot
import com.romankozak.forwardappmobile.data.orientation.requireLiveThemeSubjectId
import com.romankozak.forwardappmobile.data.planning.*
import com.romankozak.forwardappmobile.data.planning.day.canonicalDayThemeCommitmentId
import com.romankozak.forwardappmobile.data.recurrence.verifiedRecurrenceDay
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.shared.core.domain.planning.*
import com.romankozak.forwardappmobile.shared.core.models.day.canonicalDayThemeId

internal const val DAY_THEMES = "day_themes"
internal const val DAY_THEME_ORDER = "day_theme_order"

// The editor updates the Planning order only when it moves a theme.
// Both histories have to survive coalescing, including a move followed
// by a budget-only edit with a different timestamp.
internal fun SupportSQLiteDatabase.changedThemeOrders(after: Long): MutableSet<String> =
    query("""SELECT DISTINCT rowId FROM day_checkpoint_changes
        WHERE sequence>? AND family=?""", arrayOf<Any?>(after, DAY_THEME_ORDER)).use { rows ->
        mutableSetOf<String>().apply { while (rows.moveToNext()) add(rows.getString(0)) }
    }

internal data class ThemeState(val theme: DayThemeSnapshot, val member: PlanningCommitment) {
    // Two phones may have materialized the very same first carry at different times.
    // Keep the exact provenance in the proof. Only the initial clock can differ.
    private val carried get() = member.provenance.kind == PlanningProvenanceKind.CARRIED_FORWARD

    fun themeDigest(value: DayThemeSnapshot = theme): String =
        dayFingerprint(if (carried && value.version == 1L && value.createdAt == 0L) value.copy(updatedAt = 0L) else value)

    fun memberDigest(value: PlanningCommitment = member): String {
        val snapshot = value.toTransportSnapshot()
        return dayFingerprint(if (carried && value.version == 1L && value.createdAt == 0L)
            snapshot.copy(updatedAt = 0L) else snapshot)
    }

    fun result() = dayFingerprint(listOf(themeDigest(), memberDigest()))
}

// A carry decision captures the defaults at switch time. Later Day edits
// can legitimately change budget and order without changing those defaults.
internal suspend fun AppDatabase.requireThemeCarrySource(themeId: String, plan: String, start: Long) {
    val state = themeState(canonicalDayThemeId(plan, themeId))
    requireWorkspaceCoverage(state.theme.themeId == themeId && state.theme.dayPlanId == plan &&
        verifiedRecurrenceDay(plan)?.start == start) { "Mismatched Day theme carry source" }
}

internal suspend fun AppDatabase.themeState(id: String): ThemeState {
    val dao = canonicalDayThemeDao()
    val item = dao.getDayThemeById(id)?.toCanonicalSnapshot()?.copy(syncedAt = null)
        ?: throw WorkspaceFullRequired("Missing Day theme")
    val plan = item.dayPlanId
    requireWorkspaceCoverage(!item.isDeleted && item.budgetPercent in 0..100 &&
        id == canonicalDayThemeId(plan, item.themeId) && verifiedRecurrenceDay(plan) != null &&
        dayPlanDao().getPlanById(plan)?.isDeleted == false) { "Invalid Day theme owner" }
    requireWorkspaceCoverage(dao.hasLiveThemeDefinition(item.themeId)) {
        "Unavailable theme definition"
    }
    val subject = try {
        orientationDao().requireLiveThemeSubjectId(item.themeId)
    } catch (_: IllegalArgumentException) {
        throw WorkspaceFullRequired("Unavailable Theme Orientation")
    }
    val commitment = planningDao().getCommitment(canonicalDayThemeCommitmentId(id).value)
        ?.toPlanningCommitmentStrict(PlanningRoleRegistry.INITIAL)?.copy(syncedAt = null)
        ?: throw WorkspaceFullRequired("Missing Day theme participation")
    val status = if (item.isActive) PlanningCommitmentStatus.ACTIVE else PlanningCommitmentStatus.PAUSED
    requireWorkspaceCoverage(!commitment.isDeleted && commitment.scopeId.value == plan &&
        commitment.role == PlanningRoleCode.DAY_THEME && commitment.orientationId == subject &&
        commitment.status == status && commitment.order == item.order) { "Day theme projection mismatch" }
    val source = commitment.provenance
    if (source.kind == PlanningProvenanceKind.CARRIED_FORWARD) {
        val origin = source.sourceId?.let { planningDao().getCommitment(it) }
        requireWorkspaceCoverage(source.sourceType == "PLANNING_COMMITMENT" && origin != null &&
            origin.scopeId != plan && origin.role == commitment.role.value && origin.orientationId == subject &&
            origin.id == canonicalDayThemeCommitmentId(canonicalDayThemeId(origin.scopeId, item.themeId)).value) {
            "Invalid Day theme carry"
        }
    } else {
        requireWorkspaceCoverage(source.sourceType == "DAY_THEME" && source.sourceId == id) { "Wrong Day theme source" }
    }
    return ThemeState(item, commitment)
}

internal suspend fun AppDatabase.writeDayTheme(
    id: String, after: Long, json: JsonWriter, changedOrders: MutableSet<String>,
) {
    val state = themeState(id)
    val (item, member) = state
    json.beginObject().name("family").value(DAY_THEMES).name("id").value(id)
    val moved = changedOrders.remove(member.id.value)
    writeDayPredecessors(json, after, DAY_THEMES, id) { old ->
        requireWorkspaceCoverage(moved || old.getLong(16) == member.order) { "Unpaired Day theme projection" }
        state.themeDigest(item.copy(version = old.getLong(2), updatedAt = old.getLong(3),
            order = old.getLong(16), budgetPercent = old.getInt(25)))
    }
    if (moved) {
        json.name("commitmentOrder").value(member.order)
        json.name("version").value(member.version).name("updatedAt").value(requireNotNull(member.updatedAt))
        writeDayPredecessors(json, after, DAY_THEME_ORDER, member.id.value, "planningPrevious") { old ->
            state.memberDigest(member.copy(version = old.getLong(2), updatedAt = if (old.isNull(3)) null else old.getLong(3),
                order = old.getLong(16)))
        }
    }
    json.writeCheckpointImage(item, state.result(), "result")
}

internal suspend fun AppDatabase.applyDayTheme(row: Map<String, Any?>, id: String): String {
    val moved = "planningPrevious" in row
    val image = if (moved) row - "planningPrevious" - "version" - "updatedAt" - "commitmentOrder" else row
    val next = image.checkpointImage(DayThemeSnapshot::class.java, "result")
    val current = themeState(id)
    val (item, member) = current
    require(next.budgetPercent in 0..100 && item.copy(budgetPercent = next.budgetPercent, order = next.order,
        version = next.version, updatedAt = next.updatedAt) == next) { "Invalid Day theme edit" }
    val projected = if (moved) member.copy(order = row.required("commitmentOrder"), version = row.required("version"),
        updatedAt = row.required<Long>("updatedAt")) else member
    val result = row.required<String>("result")
    require(projected.order == next.order && ThemeState(next, projected).result() == result) {
        "Incomplete Day theme projection"
    }
    if (current.result() == result) return item.dayPlanId
    require(next.version > item.version && current.themeDigest() in row.required<Set<*>>("previous")) {
        "Conflicting Day theme properties"
    }
    if (moved && projected != member) {
        require(projected.version > member.version && current.memberDigest() in row.required<Set<*>>("planningPrevious")) {
            "Conflicting Day theme order"
        }
        val winner = requireNotNull(commitmentWinner(member, projected))
        planningDao().upsertCommitment(winner.toPlanningCommitmentEntity())
    }
    check(canonicalDayThemeDao().updateDayTheme(next.toCanonicalEntity()) == 1)
    check(themeState(id).result() == result)
    return item.dayPlanId
}
