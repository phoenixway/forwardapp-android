package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalSnapshot
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toEntity
import com.romankozak.forwardappmobile.data.recurrence.toCanonicalSeries

private data class DayTextCandidate(val id: String, val version: Long, val title: String, val notes: String?)

/** Full recovery must never turn an ambiguous text delta into an unconditional overwrite. */
internal suspend fun AppDatabase.requireCompatibleDayText(snapshot: SnapshotBundle) {
    val sql = openHelper.writableDatabase
    check(sql.inTransaction())
    fun validate(table: String, candidates: Sequence<DayTextCandidate>) {
        for (batch in candidates.chunked(100)) {
            val rows = batch.associateBy { it.id }
            val placeholders = rows.keys.joinToString { "?" }
            sql.query("""SELECT id,version,title,notes FROM $table
                WHERE id IN ($placeholders) AND isDeleted=0""",
                rows.keys.toTypedArray()).use { local ->
                while (local.moveToNext()) {
                    val incoming = rows.getValue(local.getString(0))
                    if (local.getLong(1) == incoming.version) {
                        require(local.getString(2) == incoming.title && local.getString(3) == incoming.notes) {
                            "Conflicting Day text revision"
                        }
                    }
                }
            }
        }
    }
    validate("day_tasks", snapshot.dayTasks.asSequence().filter { !it.isDeleted }
        .map { DayTextCandidate(it.id, it.version, it.title, it.notes) })
    validate("day_focus_items", snapshot.dayFocusItems.asSequence().filter { !it.isDeleted && it.recurrence == null }
        .map { DayTextCandidate(it.id, it.version, it.title, it.notes) })
    for (batch in snapshot.recurringSeries.asSequence().chunked(32)) {
        val incomingById = batch.associateBy { it.id }
        for (local in canonicalRecurringSeriesDao().getSeriesForCheckpoint(incomingById.keys.toList())) {
            val incoming = incomingById.getValue(local.id)
            if (local.version == incoming.version && !local.isDeleted && !incoming.isDeleted) {
                // A full retry cannot turn two independently edited versions into a timestamp race.
                require(local.copy(syncedAt = null, updatedAt = incoming.updatedAt).toCanonicalSeries() ==
                    incoming.toEntity().copy(syncedAt = null).toCanonicalSeries()) {
                    "Conflicting recurring series revision"
                }
            }
        }
    }
    for (batch in snapshot.dayThemeAssignmentDocuments.orEmpty().asSequence().chunked(32)) {
        val incomingByPlan = batch.associateBy { it.dayPlanId }
        for (local in canonicalDayThemeDao().getAssignmentsForCheckpoint(incomingByPlan.keys.toList())) {
            val incoming = incomingByPlan.getValue(local.dayPlanId)
            if (local.version == incoming.version) {
                require(local.isDeleted == incoming.isDeleted && (local.isDeleted ||
                    local.toCanonicalSnapshot().memberships() == incoming.memberships())) {
                    "Conflicting Day theme assignments"
                }
            }
        }
    }
}
