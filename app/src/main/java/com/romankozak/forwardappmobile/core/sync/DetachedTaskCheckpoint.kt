package com.romankozak.forwardappmobile.core.sync

import androidx.sqlite.db.SupportSQLiteDatabase
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayTaskSnapshot
import com.romankozak.forwardappmobile.data.planning.day.dayTaskParticipationId
import com.romankozak.forwardappmobile.data.planning.toPlanningCommitmentStrict
import com.romankozak.forwardappmobile.data.planning.toTransportSnapshot
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.shared.core.domain.planning.PlanningRoleRegistry

internal fun SupportSQLiteDatabase.detachedReplacements(after: Long): Map<String, String> {
    val pairs = mutableMapOf<String, String>()
    query("""SELECT c.rowId,c.detachedFrom,EXISTS(SELECT 1 FROM day_checkpoint_changes old
        WHERE old.sequence>?1 AND old.sequence<c.sequence AND old.family='day_tasks'
        AND old.rowId=c.detachedFrom AND old.priorDeleted=0)
        FROM day_checkpoint_changes c JOIN day_tasks t ON t.id=c.rowId
        WHERE c.sequence>?1 AND c.family='day_tasks' AND c.version IS NULL
        AND c.authored IS NULL AND c.carrySource IS NULL AND t.recurrenceSeriesId IS NULL""", arrayOf<Any?>(after)).use { rows ->
        while (rows.moveToNext()) {
            requireWorkspaceCoverage(rows.getInt(2) == 1 && pairs.put(rows.getString(1), rows.getString(0)) == null) {
                "Standalone task without a unique captured retirement"
            }
        }
    }
    return pairs
}

// A detached task has no recurrence fields. Only the explicit pair captured
// by the author (or relayed from an admitted packet) proves its origin.
internal suspend fun AppDatabase.requireDetachment(
    original: String, next: DayTaskSnapshot,
) {
    val old = dayTaskDao().getTaskById(original)?.toCanonicalDaySnapshot()
        ?: throw WorkspaceFullRequired("Missing detached occurrence")
    requireWorkspaceCoverage(old.isDeleted && old.recurrence != null && original != next.id &&
        next.recurrence == null && next.dayPlanId == old.dayPlanId && next.createdAt == old.updatedAt &&
        next.realizesOverride == null && !next.isDeleted) { "Invalid task replacement" }
    val initial = old.copy(id = next.id, recurrence = null, realizesOverride = null, createdAt = old.updatedAt,
        updatedAt = old.updatedAt, version = 1, isDeleted = false)
    // Only text and explicit priority changes can coalesce with the initial
    // standalone insert. Check the same immutable fields on every relay.
    val expected = if (next.version == 1L) initial else initial.copy(title = next.title, notes = next.notes,
        realizedDayFocusItemIds = next.realizedDayFocusItemIds, updatedAt = next.updatedAt, version = next.version)
    requireWorkspaceCoverage(next.version > 0 && next == expected) { "Detached content differs from original" }
}

// Bind the final state even when a missing RELATED row would otherwise
// look like an intentionally empty reference set. Owner bounds are checked
// by requireDayReferences before this read on both sender and receiver.
internal suspend fun AppDatabase.detachmentResult(plan: String, original: String, replacement: String): String {
    openHelper.writableDatabase.requireBoundedRealization(plan)
    val document = canonicalDayThemeDao().getAssignmentDocumentByDayPlanId(plan)
    val memberships = document?.takeUnless { it.isDeleted }?.toCanonicalSnapshot()?.memberships().orEmpty()
    require(original !in memberships) { "Detached occurrence retains theme assignments" }
    return dayFingerprint(listOf(taskPlanningResult(replacement), memberships[replacement].orEmpty().sorted()))
}

internal suspend fun AppDatabase.taskPlanningResult(replacement: String): String {
    val links = planningReferenceDao().getForOwner("DAY_TASK", replacement)
        .map { dayFingerprint(it.copy(syncedAt = null)) }.sorted()
    val participation = planningDao().getCommitment(dayTaskParticipationId(replacement).value)
        ?.toPlanningCommitmentStrict(PlanningRoleRegistry.INITIAL)?.copy(syncedAt = null)?.toTransportSnapshot()
    return dayFingerprint(listOf(links, participation?.let(::dayFingerprint)))
}

internal class DetachmentAdmission {
    private val pending = mutableMapOf<String, String>()
    private data class Replacement(val original: String, val id: String, val plan: String, val result: String)
    private val replacements = mutableListOf<Replacement>()

    suspend fun checkTask(
        db: AppDatabase, next: DayTaskSnapshot, local: DayTaskSnapshot?, previous: Set<*>,
        from: String?, to: String?, result: String?,
    ) {
        if (to != null) {
            require(from == null && next.isDeleted && next.recurrence != null && to.isNotBlank() &&
                to.toByteArray().size <= 4096 && pending.put(next.id, to) == null)
            require(local?.isDeleted != true || db.dayTaskDao().getTaskById(to) != null) {
                "Occurrence was already retired independently"
            }
        }
        if (from == null) {
            require(next.recurrence != null || (local != null && next.isDeleted)) { "Unproven standalone task" }
            return
        }
        require(pending.remove(from) == next.id && null in previous) { "Unpaired detached task" }
        db.requireDetachment(from, next)
        replacements.add(Replacement(from, next.id, next.dayPlanId, requireNotNull(result)))
    }

    suspend fun finish(db: AppDatabase) {
        require(pending.isEmpty()) { "Missing detached task" }
        for ((original, id, plan, result) in replacements) {
            require(result == db.detachmentResult(plan, original, id)) { "Incomplete task detachment" }
        }
    }
}
