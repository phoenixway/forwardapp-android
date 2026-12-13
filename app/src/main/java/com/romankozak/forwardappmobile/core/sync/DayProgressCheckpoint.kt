package com.romankozak.forwardappmobile.core.sync

import com.google.gson.stream.JsonWriter
import com.romankozak.forwardappmobile.core.data.models.entities.TaskStatus
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DailyMetric
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayPlan
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toEntity
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DailyMetricSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayTaskSnapshot
import com.romankozak.forwardappmobile.data.dao.progressMetricId
import com.romankozak.forwardappmobile.data.recurrence.verifiedRecurrenceDay
import com.romankozak.forwardappmobile.data.repository.*
import com.romankozak.forwardappmobile.database.AppDatabase

internal fun AppDatabase.requireProgressInSuffix(id: String, after: Long) {
    val present = openHelper.writableDatabase.query("""SELECT 1 FROM day_checkpoint_changes
        WHERE family=? AND rowId=? AND sequence>? LIMIT 1""", arrayOf<Any?>(DAY_PROGRESS, id, after))
        .use { it.moveToFirst() }
    requireWorkspaceCoverage(present) { "Completion without captured progress" }
}

// Editing duration or completed points may affect a stored summary. A
// Day without a summary stays untracked until a normal refresh command.
private suspend fun AppDatabase.currentTaskTotalsMatch(id: String): Boolean {
    val metric = dailyMetricDao().getMetricForDay(id) ?: return true
    return metric.matches(dayTaskDao().progressTotals(id))
}

internal suspend fun AppDatabase.checkEditedDayTotals(after: Long) {
    val plans = openHelper.writableDatabase.query("""SELECT DISTINCT t.dayPlanId
        FROM day_checkpoint_changes c JOIN day_tasks t ON t.id=c.rowId
        WHERE c.sequence>? AND c.family='day_tasks' AND c.progressImpact=1""", arrayOf<Any?>(after)).use { rows ->
        buildList { while (rows.moveToNext()) add(rows.getString(0)) }
    }
    for (id in plans) {
        requireWorkspaceCoverage(currentTaskTotalsMatch(id)) { "Stale Day totals after task edit" }
    }
}

private suspend fun AppDatabase.progressPlan(id: String): DayPlan {
    val plan = dayPlanDao().getPlanById(id) ?: throw WorkspaceFullRequired("Missing progress Day")
    requireWorkspaceCoverage(!plan.isDeleted && verifiedRecurrenceDay(id)?.start == plan.date) {
        "Progress requires a keyed Day"
    }
    return plan
}

private fun DailyMetric.requireIdentity(plan: DayPlan) {
    require(id == progressMetricId(plan.id) && dayPlanId == plan.id && date == plan.date &&
        version > 0 && !isDeleted && updatedAt != null) { "Invalid daily metric identity" }
}

internal suspend fun AppDatabase.writeDayProgress(id: String, after: Long, json: JsonWriter) {
    val plan = progressPlan(id)
    val metric = dailyMetricDao().byId(progressMetricId(id)) ?: throw WorkspaceFullRequired("Missing metric")
    metric.requireIdentity(plan)
    requireWorkspaceCoverage(metric.matches(dayTaskDao().progressTotals(id)) &&
        plan == plan.withProgress(metric, plan.version).copy(syncedAt = plan.syncedAt)) {
        "Day progress needs a fresh baseline"
    }
    json.beginObject().name("family").value(DAY_PROGRESS).name("id").value(id)
        .name("version").value(plan.version).name("previous").beginArray()
    openHelper.writableDatabase.query("""SELECT payload,COUNT(*) FROM day_checkpoint_changes
        WHERE family=? AND rowId=? AND sequence>? GROUP BY payload ORDER BY MIN(sequence)""",
        arrayOf<Any?>(DAY_PROGRESS, id, after)).use { rows ->
        while (rows.moveToNext()) {
            requireWorkspaceCoverage(rows.getInt(1) == 2) { "Incomplete progress capture" }
            json.value(rows.getString(0))
        }
    }
    json.endArray()
    json.writeCheckpointImage(metric.toSnapshot(), progressDigest(plan, metric), "result")
}

// Validate after the final task winners. A peer-only task can change a
// denominator even when every changed task had the expected predecessor.
internal class ProgressAdmission(private val db: AppDatabase) {
    private val requiredPlans = mutableSetOf<String>()
    private val editedPlans = mutableSetOf<String>()
    private val pending = mutableMapOf<String, Map<String, Any?>>()

    fun checkTaskChange(current: DayTaskSnapshot?, next: DayTaskSnapshot) {
        if (current != null && next.recurrence == null &&
            ((current.estimatedDurationMinutes ?: 0L) != (next.estimatedDurationMinutes ?: 0L) ||
                next.completed && current.points.coerceAtLeast(0) != next.points.coerceAtLeast(0))) {
            editedPlans.add(next.dayPlanId)
        }
        if (current == null && !next.completed) return
        if (current != null && current.completed == next.completed && current.status == next.status &&
            current.completedAt == next.completedAt) return
        require((next.completed && next.status == TaskStatus.COMPLETED.name && next.completedAt != null) ||
            (!next.completed && next.status == TaskStatus.NOT_STARTED.name && next.completedAt == null)) {
            "Inconsistent task completion"
        }
        requiredPlans.add(next.dayPlanId)
    }

    fun accept(row: Map<String, Any?>, id: String) {
        require(pending.put(id, row) == null)
    }

    suspend fun finish() {
        require(pending.keys.containsAll(requiredPlans)) { "Missing Day progress for task completion" }
        for (id in editedPlans - pending.keys) {
            require(db.currentTaskTotalsMatch(id)) { "Missing Day progress for task edit" }
        }
        for ((id, row) in pending) {
            val metric = (row - "version").checkpointImage(DailyMetricSnapshot::class.java, "result").toEntity()
            val plan = db.progressPlan(id)
            metric.requireIdentity(plan)
            val revision = row.required<Long>("version")
            val next = plan.withProgress(metric, revision)
            val result = row.required<String>("result")
            val current = db.dailyMetricDao().byId(metric.id)
            val observations = current ?: db.dailyMetricDao().latestObservation(id)
            require(observations == null || metric.sameObservations(observations)) { "Conflicting daily observations" }
            val prior = progressDigest(plan, current)
            require(metric.matches(db.dayTaskDao().progressTotals(id))) { "Day progress conflicts with local tasks" }
            if (prior == result && plan.version == revision && current?.toSnapshot() == metric.toSnapshot()) continue
            requireWorkspaceCoverage(prior in row.required<Set<*>>("previous") &&
                revision > plan.version && metric.version > (current?.version ?: 0L)) {
                "Different Day progress predecessor"
            }
            require(progressDigest(next, metric) == result) { "Invalid Day progress proof" }
            db.saveDayProgress(plan, current, metric, revision)
        }
    }
}
