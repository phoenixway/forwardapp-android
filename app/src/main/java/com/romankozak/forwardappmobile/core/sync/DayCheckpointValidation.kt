package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalSnapshot
import com.romankozak.forwardappmobile.data.dao.progressMetricId
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toEntity
import com.romankozak.forwardappmobile.data.recurrence.toCanonicalSeries

private data class DayTextCandidate(
    val id: String, val version: Long, val title: String, val notes: String?, val deleted: Boolean,
    val plan: String? = null, val completed: Boolean = false, val status: String? = null,
)

// Equal progress numbers can describe different completed tasks. Keep one
// count per tied Day and check exact task identities in the existing ID batches.
private suspend fun AppDatabase.tiedCompletions(snapshot: SnapshotBundle): MutableMap<String, Long> {
    val counts = mutableMapOf<String, Long>()
    val incoming = snapshot.dailyMetrics.asSequence().filter { !it.isDeleted && it.id == progressMetricId(it.dayPlanId) }
    for (batch in incoming.chunked(100)) {
        val versions = batch.associate { it.id to it.version }
        val tied = dailyMetricDao().byIds(versions.keys.toList())
            .filter { !it.isDeleted && it.version == versions[it.id] }.map { it.dayPlanId }
        if (tied.isEmpty()) continue
        for (id in tied) counts[id] = 0
        val placeholders = tied.joinToString { "?" }
        openHelper.writableDatabase.query("""SELECT dayPlanId, COUNT(*) FROM day_tasks
            WHERE dayPlanId IN ($placeholders) AND completed=1 AND isDeleted=0 GROUP BY dayPlanId""",
            tied.toTypedArray()).use { rows ->
            while (rows.moveToNext()) counts[rows.getString(0)] = rows.getLong(1)
        }
    }
    return counts
}

/** Full recovery must never turn an ambiguous text delta into an unconditional overwrite. */
internal suspend fun AppDatabase.requireCompatibleDayText(snapshot: SnapshotBundle) {
    val sql = openHelper.writableDatabase
    check(sql.inTransaction())
    val remaining = tiedCompletions(snapshot)
    fun validate(table: String, candidates: Sequence<DayTextCandidate>) {
        for (batch in candidates.chunked(100)) {
            val rows = batch.associateBy { it.id }
            val placeholders = rows.keys.joinToString { "?" }
            val execution = if (table == "day_tasks") ",dayPlanId,completed,status" else ""
            val unmatched = rows.values.filter { it.plan != null && it.plan in remaining && it.completed && !it.deleted }.mapTo(hashSetOf()) { it.id }
            sql.query("""SELECT id,version,title,notes,isDeleted$execution FROM $table
                WHERE id IN ($placeholders)""",
                rows.keys.toTypedArray()).use { local ->
                while (local.moveToNext()) {
                    val incoming = rows.getValue(local.getString(0))
                    if (unmatched.remove(incoming.id)) {
                        val plan = requireNotNull(incoming.plan)
                        require(local.getString(5) == plan && local.getInt(4) == 0 && local.getInt(6) == 1) {
                            "Conflicting completed tasks at equal Day progress"
                        }
                        remaining[plan] = remaining.getValue(plan) - 1
                    }
                    if (local.getLong(1) == incoming.version) {
                        require((local.getInt(4) != 0) == incoming.deleted) { "Conflicting Day retirement" }
                        if (incoming.deleted) continue
                        if (incoming.plan != null) {
                            require((local.getInt(6) != 0) == incoming.completed && local.getString(7) == incoming.status) {
                                "Conflicting Day completion revision"
                            }
                        }
                        require(local.getString(2) == incoming.title && local.getString(3) == incoming.notes) {
                            "Conflicting Day text revision"
                        }
                    }
                }
            }
            require(unmatched.isEmpty()) { "Missing completed tasks at equal Day progress" }
        }
    }
    validate("day_tasks", snapshot.dayTasks.asSequence()
        .map { DayTextCandidate(it.id, it.version, it.title, it.notes, it.isDeleted, it.dayPlanId, it.completed, it.status) })
    require(remaining.values.all { it == 0L }) { "Unmatched local completion at equal Day progress" }
    validate("day_focus_items", snapshot.dayFocusItems.asSequence()
        .map { DayTextCandidate(it.id, it.version, it.title, it.notes, it.isDeleted) })
    for (batch in snapshot.recurringSeries.asSequence().chunked(32)) {
        val incomingById = batch.associateBy { it.id }
        for (local in canonicalRecurringSeriesDao().getSeriesForCheckpoint(incomingById.keys.toList())) {
            val incoming = incomingById.getValue(local.id)
            if (local.version == incoming.version) {
                require(local.isDeleted == incoming.isDeleted) { "Conflicting series retirement" }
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

// An offline peer can have materialized additional days. Never acknowledge a
// shortened series while a receiver-only occurrence remains live beyond its end.
internal fun AppDatabase.requireClosedSeries(ids: List<String>? = null) {
    val sql = openHelper.writableDatabase
    check(sql.inTransaction())
    val scope = ids?.joinToString(prefix = "AND s.id IN (", postfix = ")") { "?" }.orEmpty()
    for (table in listOf("day_tasks", "day_focus_items")) {
        sql.query("""SELECT 1 FROM canonical_recurring_series s JOIN $table o ON o.recurrenceSeriesId=s.id
            WHERE o.isDeleted=0 AND (s.isDeleted=1 OR o.recurrenceOccurrenceDayKey>s.endDayKey)
            $scope LIMIT 1""", ids.orEmpty().toTypedArray()).use {
            require(!it.moveToFirst()) { "Live occurrence outside retired series" }
        }
    }
}
