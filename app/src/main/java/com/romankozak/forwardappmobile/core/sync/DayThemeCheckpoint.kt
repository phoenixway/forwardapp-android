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
internal const val DAY_THEME_PARTICIPATION = "day_theme_participation"

// A status or order change revises both owners. Budget edits revise only the daily row.
internal fun SupportSQLiteDatabase.changedThemeParticipants(after: Long): MutableSet<String> =
    query("""SELECT DISTINCT rowId FROM day_checkpoint_changes
        WHERE sequence>? AND family=?""", arrayOf<Any?>(after, DAY_THEME_PARTICIPATION)).use { rows ->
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

internal suspend fun AppDatabase.themeState(id: String, allowRetired: Boolean = false): ThemeState {
    val dao = canonicalDayThemeDao()
    val item = dao.getDayThemeById(id)?.toCanonicalSnapshot()?.copy(syncedAt = null)
        ?: throw WorkspaceFullRequired("Missing Day theme")
    val plan = item.dayPlanId
    requireWorkspaceCoverage((allowRetired || !item.isDeleted) && item.budgetPercent in 0..100 &&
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
    requireWorkspaceCoverage(commitment.scopeId.value == plan && commitment.role == PlanningRoleCode.DAY_THEME &&
        commitment.orientationId == subject && item.matchesParticipation(commitment)) { "Day theme projection mismatch" }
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

private fun themeStatus(active: Boolean) =
    if (active) PlanningCommitmentStatus.ACTIVE else PlanningCommitmentStatus.PAUSED

// A tombstone retains the last daily isActive value. Planning records DROPPED.
// The editor writes both retirement clocks together, even after budget-only edits.
private fun DayThemeSnapshot.matchesParticipation(member: PlanningCommitment): Boolean =
    member.order == order && member.isDeleted == isDeleted &&
        if (isDeleted) member.status == PlanningCommitmentStatus.DROPPED && member.updatedAt == updatedAt
        else member.status == themeStatus(isActive)

// Compare both paths, including intermediate pauses that a resume can hide.
// Ignore repeated projections from budget-only edits and coalesced relays.
private class ThemePath {
    private val steps = mutableListOf<Pair<Long, PlanningCommitmentStatus>>()

    fun add(order: Long, status: PlanningCommitmentStatus) {
        val step = order to status
        if (steps.lastOrNull() != step) steps.add(step)
    }

    fun endingAt(member: PlanningCommitment): List<Pair<Long, PlanningCommitmentStatus>> {
        add(member.order, member.status)
        return steps
    }
}

internal suspend fun AppDatabase.writeDayTheme(
    id: String, after: Long, json: JsonWriter, changedParticipants: MutableSet<String>,
) {
    val state = themeState(id, allowRetired = true)
    val (item, member) = state
    if (item.isDeleted) {
        openHelper.writableDatabase.requireBoundedRealization(item.dayPlanId)
        requireRetiredThemeLinks(item.dayPlanId, setOf(id))
    }
    json.beginObject().name("family").value(DAY_THEMES).name("id").value(id)
    val daily = ThemePath()
    val planning = ThemePath()
    writeDayPredecessors(json, after, DAY_THEMES, id) { old ->
        val prior = item.copy(version = old.getLong(2), updatedAt = old.getLong(3),
            order = old.getLong(16), budgetPercent = old.getInt(25), isActive = old.getString(26) == "ACTIVE", isDeleted = false)
        daily.add(prior.order, themeStatus(prior.isActive))
        state.themeDigest(prior)
    }
    if (changedParticipants.remove(member.id.value)) {
        json.name("commitmentOrder").value(member.order)
        json.name("commitmentStatus").value(member.status.name)
        json.name("version").value(member.version).name("updatedAt").value(requireNotNull(member.updatedAt))
        writeDayPredecessors(json, after, DAY_THEME_PARTICIPATION, member.id.value, "planningPrevious") { old ->
            val prior = member.copy(version = old.getLong(2), updatedAt = if (old.isNull(3)) null else old.getLong(3),
                order = old.getLong(16), status = PlanningCommitmentStatus.valueOf(old.getString(19)), isDeleted = false)
            planning.add(prior.order, prior.status)
            state.memberDigest(prior)
        }
    }
    requireWorkspaceCoverage(daily.endingAt(member) == planning.endingAt(member)) { "Unpaired Day theme projection" }
    json.writeCheckpointImage(item, state.result(), "result")
}

internal suspend fun AppDatabase.applyDayTheme(row: Map<String, Any?>, id: String): DayThemeSnapshot {
    val participationChanged = "planningPrevious" in row
    val image = if (participationChanged) row - "planningPrevious" - "version" - "updatedAt" - "commitmentOrder" - "commitmentStatus" else row
    val next = image.checkpointImage(DayThemeSnapshot::class.java, "result")
    val current = themeState(id, allowRetired = next.isDeleted)
    val (item, member) = current
    require(next.budgetPercent in 0..100 && item.copy(budgetPercent = next.budgetPercent, order = next.order, isActive = next.isActive,
        version = next.version, updatedAt = next.updatedAt, isDeleted = next.isDeleted) == next) { "Invalid Day theme edit" }
    val projected = if (participationChanged) member.copy(order = row.required("commitmentOrder"),
        status = PlanningCommitmentStatus.valueOf(row.required<String>("commitmentStatus")), version = row.required("version"),
        updatedAt = row.required<Long>("updatedAt"), isDeleted = next.isDeleted) else member
    val result = row.required<String>("result")
    require((!next.isDeleted || participationChanged) && next.matchesParticipation(projected) &&
        ThemeState(next, projected).result() == result) {
        "Incomplete Day theme projection"
    }
    if (current.result() == result) return item
    require(!item.isDeleted) { "Conflicting Day theme retirement" }
    require(next.version > item.version && current.themeDigest() in row.required<Set<*>>("previous")) {
        "Conflicting Day theme properties"
    }
    if (participationChanged && projected != member) {
        require(projected.version > member.version && current.memberDigest() in row.required<Set<*>>("planningPrevious")) {
            "Conflicting Day theme participation"
        }
        val winner = requireNotNull(commitmentWinner(member, projected))
        planningDao().upsertCommitment(winner.toPlanningCommitmentEntity())
    }
    check(canonicalDayThemeDao().updateDayTheme(next.toCanonicalEntity()) == 1)
    check(themeState(id, allowRetired = next.isDeleted).result() == result)
    return next
}
