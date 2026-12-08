package com.romankozak.forwardappmobile.data.planning.day

import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayThemeSnapshot
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.shared.core.domain.planning.PlanningCommitment
import com.romankozak.forwardappmobile.shared.core.domain.planning.PlanningCommitmentId
import com.romankozak.forwardappmobile.shared.core.domain.planning.PlanningScopeId
import com.romankozak.forwardappmobile.shared.core.domain.planning.PlanningCommitmentStatus
import com.romankozak.forwardappmobile.shared.core.domain.planning.PlanningProvenanceKind
import com.romankozak.forwardappmobile.shared.core.domain.planning.PlanningRoleCode
import com.romankozak.forwardappmobile.shared.core.models.day.canonicalDayThemeId

private suspend fun AppDatabase.hasPersonalCalendar(scopeId: String): Boolean {
    val row = dayPlanningScopeExtensionDao().get(scopeId) ?: return false
    return verifyPersonalPlanningDay(row.scopeId, row.calendarDayStartMillis, row.localDate, row.timeZoneId) != null
}

/** Returns a deterministic winner when two automatic creations share a proven carry chain. */
internal suspend fun AppDatabase.reconcilePersonalThemeCarryOrigin(
    local: PlanningCommitment,
    incoming: PlanningCommitment,
    equivalentDayThemes: Set<PlanningCommitmentId>,
    lookup: (PlanningCommitmentId) -> PlanningCommitment?,
    dayStart: (PlanningScopeId) -> Long?,
): PlanningCommitment? {
    if (local.role != PlanningRoleCode.DAY_THEME || local.createdAt != 0L ||
        local.provenance == incoming.provenance || !hasPersonalCalendar(local.scopeId.value) ||
        (local.provenance.kind != PlanningProvenanceKind.CARRIED_FORWARD &&
            incoming.provenance.kind != PlanningProvenanceKind.CARRIED_FORWARD)) return null

    fun PlanningCommitment.parentId(): PlanningCommitmentId? =
        provenance.sourceId?.takeIf {
            provenance.kind == PlanningProvenanceKind.CARRIED_FORWARD &&
                provenance.sourceType == "PLANNING_COMMITMENT" && it.isNotBlank()
        }?.let(::PlanningCommitmentId)

    fun extends(descendant: PlanningCommitment, ancestor: PlanningCommitment): Boolean {
        val ancestorId = ancestor.parentId() ?: return false
        var cursor = descendant
        var before = dayStart(cursor.scopeId) ?: return false
        val seen = mutableSetOf(cursor.id)
        while (true) {
            val id = cursor.parentId() ?: return false
            if (!seen.add(id)) return false
            val row = lookup(id) ?: return false
            val start = dayStart(row.scopeId) ?: return false
            if (start >= before || row.role != local.role || row.orientationId != local.orientationId) return false
            if (id == ancestorId) return true
            cursor = row
            before = start
        }
    }

    val comparable = local.id in equivalentDayThemes && local.version == 1L && incoming.version == 1L && !local.isDeleted &&
        local.copy(provenance = incoming.provenance, updatedAt = incoming.updatedAt, syncedAt = incoming.syncedAt) == incoming
    if (comparable) {
        if (extends(local, incoming)) return local
        if (extends(incoming, local)) return incoming
    }
    throw IllegalArgumentException("A personal Day Theme cannot change its carry origin")
}

/** Called only after an exact comparison of all commitment facts except the first update clock. */
internal suspend fun AppDatabase.isInitialPersonalDayThemeCarry(row: PlanningCommitment): Boolean {
    if (row.version != 1L || row.createdAt != 0L || row.isDeleted || row.role != PlanningRoleCode.DAY_THEME ||
        row.status != PlanningCommitmentStatus.ACTIVE || row.provenance.kind != PlanningProvenanceKind.CARRIED_FORWARD ||
        row.provenance.sourceType != "PLANNING_COMMITMENT" || !hasPersonalCalendar(row.scopeId.value)) return false
    val previousId = row.provenance.sourceId ?: return false
    val origin = planningDao().getCommitment(previousId) ?: return false
    if (origin.scopeId == row.scopeId.value || origin.orientationId != row.orientationId || origin.role != row.role.value) return false
    return canonicalDayThemeDao().getDayThemesForDay(row.scopeId.value).any { theme ->
        theme.id == canonicalDayThemeId(row.scopeId.value, theme.themeId) &&
            canonicalDayThemeCommitmentId(theme.id) == row.id &&
            canonicalDayThemeCommitmentId(canonicalDayThemeId(origin.scopeId, theme.themeId)).value == previousId
    }
}

/** DAY.THEME does not own the occurrence budget. Verify its domain facts before normal freshness selection. */
internal suspend fun AppDatabase.requireCompatibleInitialThemeCarries(
    incoming: List<DayThemeSnapshot>,
    local: List<DayThemeSnapshot>,
) {
    val indexed = local.associateBy { it.id }
    for (candidate in incoming) {
        val existing = indexed[candidate.id] ?: continue
        if (existing.version != 1L || candidate.version != 1L || existing.createdAt != 0L || candidate.createdAt != 0L) continue
        if (candidate.copy(updatedAt = existing.updatedAt, syncedAt = existing.syncedAt) != existing && hasPersonalCalendar(existing.dayPlanId)) {
            throw IllegalArgumentException("Equal-version carried Day Theme content differs between devices")
        }
    }
}


/** Budget and occurrence lifecycle live outside the Planning participation. */
internal fun equivalentCarryThemeCommitments(
    incoming: List<DayThemeSnapshot>,
    local: List<DayThemeSnapshot>,
): Set<PlanningCommitmentId> {
    val indexed = local.associateBy { it.id }
    return incoming.mapNotNullTo(hashSetOf()) { candidate ->
        val existing = indexed[candidate.id] ?: return@mapNotNullTo null
        if (existing.isDeleted || candidate.copy(updatedAt = existing.updatedAt, syncedAt = existing.syncedAt) != existing) {
            null
        } else {
            canonicalDayThemeCommitmentId(candidate.id)
        }
    }
}
