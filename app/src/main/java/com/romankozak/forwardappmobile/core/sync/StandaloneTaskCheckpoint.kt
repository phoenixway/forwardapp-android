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

// Priority sorting also moves existing tasks. A revision without creation
// evidence can change only position and the fields of a compact text edit.
internal fun DayTaskSnapshot.requireStandaloneRevision(local: DayTaskSnapshot?, previous: Set<*>) {
    require(null !in previous) { "Unproven standalone task" }
    requireWorkspaceCoverage(local != null && local.copy(order = order, version = version, updatedAt = updatedAt,
        completed = completed, completedAt = completedAt, status = status,
        title = title, notes = notes, realizedDayFocusItemIds = realizedDayFocusItemIds) == this) {
        "Unsupported standalone task revision"
    }
    require(local == this || dayFingerprint(requireNotNull(local)) in previous) { "Conflicting task order revision" }
}

// A missing SOURCE, RELATED or assignment can look like an intentionally
// unlinked task. Bind the actual final set, after all packet rows are staged.
internal suspend fun AppDatabase.taskCreationResult(task: DayTaskSnapshot): String {
    val member = planningDao().getCommitment(dayTaskParticipationId(task.id).value)
    requireWorkspaceCoverage(member == null || member.provenanceKind == "MANUAL") { "Unexpected task origin" }
    val sql = openHelper.writableDatabase
    sql.query("""SELECT length(CAST(assignmentsJson AS BLOB)) FROM day_theme_assignment_documents
        WHERE dayPlanId=?""", arrayOf(task.dayPlanId)).use {
        requireWorkspaceCoverage(!it.moveToFirst() || it.getLong(0) <= DAY_TEXT_BYTES) { "Large theme assignment document" }
    }
    val themes = canonicalDayThemeDao().getAssignmentDocumentByDayPlanId(task.dayPlanId)
        ?.takeUnless { it.isDeleted }?.toCanonicalSnapshot()?.memberships()?.get(task.id).orEmpty()
    requireWorkspaceCoverage(!task.isDeleted || themes.isEmpty()) { "Retired task retains themes" }
    return dayFingerprint(listOf(dayFingerprint(task), taskWithCompositionResult(task.id), themes.sorted()))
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
