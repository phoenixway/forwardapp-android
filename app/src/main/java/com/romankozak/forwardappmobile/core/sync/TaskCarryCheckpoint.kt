package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayTaskSnapshot
import com.romankozak.forwardappmobile.data.planning.day.carriedCopy
import com.romankozak.forwardappmobile.data.planning.day.dayTaskParticipationId
import com.romankozak.forwardappmobile.data.planning.toRecord
import com.romankozak.forwardappmobile.data.recurrence.verifiedRecurrenceDay
import com.romankozak.forwardappmobile.database.AppDatabase

// Validate the command's actual copy rules. The marker exists only in the
// retained journal. A matching title or timestamp is never evidence of carry.
internal suspend fun AppDatabase.requireTaskCarry(source: String, next: DayTaskSnapshot) {
    require(source.isNotBlank() && source.toByteArray().size <= 4096)
    val old = dayTaskDao().getTaskById(source) ?: throw WorkspaceFullRequired("Missing carry source")
    requireWorkspaceCoverage(!old.isDeleted && old.dayPlanId != next.dayPlanId &&
        verifiedRecurrenceDay(old.dayPlanId) != null && next.version > 0) { "Invalid task carry source" }
    val initial = old.carriedCopy(next.dayPlanId, next.order, next.createdAt).toCanonicalDaySnapshot()
    val expected = if (next.version == 1L) initial else initial.copy(title = next.title, notes = next.notes,
        realizedDayFocusItemIds = next.realizedDayFocusItemIds, updatedAt = next.updatedAt, version = next.version)
    requireWorkspaceCoverage(next == expected) { "Task carry differs from source" }
}

// The result includes tombstones from subsequent edits. Read only outgoing
// edges of this new participation, after first bounding their number and size.
internal suspend fun AppDatabase.taskCarryResult(id: String): String {
    val member = dayTaskParticipationId(id).value
    val sql = openHelper.writableDatabase
    val bytes = sql.dayTextByteExpression(COMPOSITION)
    sql.query("""SELECT count(*),coalesce(sum($bytes),0) FROM planning_commitment_relations
        WHERE sourceCommitmentId=?""", arrayOf(member)).use {
        it.moveToFirst()
        requireWorkspaceCoverage(it.getLong(0) <= 256 && it.getLong(1) <= 1048576) { "Large carried composition" }
    }
    val ids = sql.query("""SELECT id FROM planning_commitment_relations
        WHERE sourceCommitmentId=? ORDER BY id""", arrayOf(member)).use { rows ->
        buildList { while (rows.moveToNext()) add(rows.getString(0)) }
    }
    val edges = ids.map { key ->
        dayFingerprint(requireNotNull(planningCommitmentRelationDao().get(key)).copy(syncedAt = null).toRecord())
    }
    return dayFingerprint(listOf(taskPlanningResult(id), edges))
}

internal class TaskCarryAdmission {
    private val results = mutableMapOf<String, String>()

    suspend fun accept(db: AppDatabase, source: String, next: DayTaskSnapshot, result: String) {
        db.requireTaskCarry(source, next)
        require(result.length == 64 && results.put(next.id, result) == null)
    }

    suspend fun finish(db: AppDatabase) {
        for ((id, result) in results) {
            require(result == db.taskCarryResult(id)) { "Incomplete task carry" }
        }
    }
}
