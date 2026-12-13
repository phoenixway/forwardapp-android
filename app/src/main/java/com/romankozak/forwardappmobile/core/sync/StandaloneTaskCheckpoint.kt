package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.entities.TaskStatus
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayTaskSnapshot
import com.romankozak.forwardappmobile.data.planning.day.dayTaskParticipationId
import com.romankozak.forwardappmobile.database.AppDatabase

internal fun DayTaskSnapshot.requireAuthoredTask() {
    requireWorkspaceCoverage(version > 0 && recurrence == null && realizesOverride == null &&
        ((status == TaskStatus.NOT_STARTED.name && !completed && completedAt == null) ||
            (version > 1 && status == TaskStatus.COMPLETED.name && completed && completedAt != null)) &&
        actualDurationMinutes == null && (!isDeleted || version > 1)) { "Unsupported standalone task creation" }
}

// A later editor save may follow creation, carry or detachment in the
// same suffix. Identity, external references and execution evidence stay fixed.
internal fun DayTaskSnapshot.withStandaloneEdits(next: DayTaskSnapshot) = copy(
    title = next.title, description = next.description, notes = next.notes, priority = next.priority,
    estimatedDurationMinutes = next.estimatedDurationMinutes, scheduledTime = next.scheduledTime,
    dueTime = next.dueTime, executionStrictness = next.executionStrictness, points = next.points,
    order = next.order, realizedDayFocusItemIds = next.realizedDayFocusItemIds,
    version = next.version, updatedAt = next.updatedAt,
)

internal fun DayTaskSnapshot.requireStandaloneRevision(local: DayTaskSnapshot?, previous: Set<*>) {
    require(null !in previous) { "Unproven standalone task" }
    requireWorkspaceCoverage(local != null && local.withStandaloneEdits(this).copy(
        completed = completed, completedAt = completedAt, status = status,
    ) == this) { "Unsupported standalone task revision" }
    require(local == this || dayFingerprint(requireNotNull(local)) in previous) {
        if (local?.order != order) "Conflicting task order revision" else "Conflicting task property revision"
    }
}

// A missing SOURCE, RELATED or assignment can look like an intentionally
// unlinked task. Bind the actual final set, after all packet rows are staged.
internal suspend fun AppDatabase.taskCreationResult(task: DayTaskSnapshot): String {
    val member = planningDao().getCommitment(dayTaskParticipationId(task.id).value)
    requireWorkspaceCoverage(member == null || member.provenanceKind == "MANUAL") { "Unexpected task origin" }
    val themes = dayCreationThemes(task.dayPlanId, task.id)
    requireWorkspaceCoverage(!task.isDeleted || themes.isEmpty()) { "Retired task retains themes" }
    return dayFingerprint(listOf(dayFingerprint(task), taskWithCompositionResult(task.id), themes))
}

internal suspend fun AppDatabase.dayCreationThemes(plan: String, id: String): List<String> {
    val sql = openHelper.writableDatabase
    sql.query("""SELECT length(CAST(assignmentsJson AS BLOB)) FROM day_theme_assignment_documents
        WHERE dayPlanId=?""", arrayOf(plan)).use {
        requireWorkspaceCoverage(!it.moveToFirst() || it.getLong(0) <= DAY_TEXT_BYTES) { "Large theme assignment document" }
    }
    return canonicalDayThemeDao().getAssignmentDocumentByDayPlanId(plan)
        ?.takeUnless { it.isDeleted }?.toCanonicalSnapshot()?.memberships()?.get(id).orEmpty().sorted()
}

internal class StandaloneTaskAdmission {
    private data class Expected(val result: String, val carried: Boolean)
    private val results = mutableMapOf<String, Expected>()

    fun expect(next: DayTaskSnapshot, result: String, carried: Boolean) {
        require(result.length == 64 && results.put(next.id, Expected(result, carried)) == null)
    }

    suspend fun finish(db: AppDatabase) {
        for ((id, expected) in results) {
            if (expected.carried) {
                require(expected.result == db.taskWithCompositionResult(id)) { "Incomplete task carry" }
            } else {
                val task = requireNotNull(db.dayTaskDao().getTaskById(id)).toCanonicalDaySnapshot()
                require(expected.result == db.taskCreationResult(task)) { "Incomplete task creation" }
            }
        }
    }
}
