package com.romankozak.forwardappmobile.data.repository

import androidx.room.withTransaction
import com.romankozak.forwardappmobile.core.data.models.entities.ai.WeeklyInsights
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DailyMetric
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayPlan
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayTask
import com.romankozak.forwardappmobile.data.dao.DayTaskTotals
import com.romankozak.forwardappmobile.data.dao.progressMetricId
import com.romankozak.forwardappmobile.database.AppDatabase
import javax.inject.Inject

/** Current task aggregates belong to a Day. Historical UUID observations
 * remain available for exact backup and restore, including personal fields. */
class DayProgressStore @Inject constructor(private val db: AppDatabase) {
    // Keep the edit, priority sort and any existing Day summary at the
    // same transaction boundary. A pure property edit never starts tracking.
    internal suspend fun editTask(
        id: String, reorder: suspend (String) -> Unit, change: (DayTask) -> DayTask,
    ): DayTask? = db.withTransaction {
        val tasks = db.dayTaskDao()
        val old = tasks.getTaskById(id)?.takeUnless { it.isDeleted } ?: return@withTransaction null
        val next = change(old)
        tasks.update(next)
        reorder(old.dayPlanId)
        if (old.recurrenceSeriesId == null &&
            ((old.estimatedDurationMinutes ?: 0L) != (next.estimatedDurationMinutes ?: 0L) ||
                old.completed && old.points.coerceAtLeast(0) != next.points.coerceAtLeast(0)) &&
            db.dailyMetricDao().getMetricForDay(old.dayPlanId) != null) {
            refresh(old.dayPlanId)
        }
        requireNotNull(tasks.getTaskById(id))
    }

    suspend fun refresh(id: String) = db.withTransaction {
        val plan = db.dayPlanDao().getPlanById(id)?.takeUnless { it.isDeleted } ?: return@withTransaction
        val dao = db.dailyMetricDao()
        val key = progressMetricId(id)
        val current = dao.byId(key)
        require(current == null || (current.dayPlanId == id && !current.isDeleted && current.date == plan.date)) {
            "Incompatible Day progress identity"
        }
        val totals = db.dayTaskDao().progressTotals(id)
        if (current != null && current.matches(totals) && plan.totalCompletedMinutes == totals.activeMinutes &&
            plan.completionPercentage == totals.completionRate()) return@withTransaction

        val now = System.currentTimeMillis()
        val basis = current ?: dao.latestObservation(id) ?: DailyMetric(id = key, dayPlanId = id, date = plan.date)
        val metric = basis.copy(
            id = key, date = plan.date, tasksPlanned = totals.planned, tasksCompleted = totals.completed,
            completionRate = totals.completionRate(), totalPlannedTime = totals.plannedMinutes,
            totalActiveTime = totals.activeMinutes, completedPoints = totals.points,
            createdAt = current?.createdAt ?: now, updatedAt = now, syncedAt = null,
            version = Math.addExact(current?.version ?: 0L, 1L),
        )
        db.saveDayProgress(plan, current, metric, Math.addExact(plan.version, 1L))
    }
}

internal fun DailyMetric.matches(totals: DayTaskTotals) =
    tasksPlanned == totals.planned && tasksCompleted == totals.completed && completionRate == totals.completionRate() &&
        totalPlannedTime == totals.plannedMinutes && totalActiveTime == totals.activeMinutes &&
        completedPoints == totals.points

internal fun DayPlan.withProgress(metric: DailyMetric, revision: Long) = copy(
    totalCompletedMinutes = metric.totalActiveTime, completionPercentage = metric.completionRate,
    version = revision, updatedAt = metric.updatedAt, syncedAt = null,
)

internal suspend fun AppDatabase.saveDayProgress(
    plan: DayPlan, prior: DailyMetric?, metric: DailyMetric, revision: Long,
) {
    check(openHelper.writableDatabase.inTransaction())
    val capture = beginProgressCapture()
    dailyMetricDao().insert(metric)
    dayPlanDao().update(plan.withProgress(metric, revision))
    if (capture != null) finishProgressCapture(capture, plan, prior)
}

internal fun weeklyInsights(metrics: List<DailyMetric>) = WeeklyInsights(
    totalDays = metrics.size,
    averageCompletionRate = if (metrics.isEmpty()) 0f else metrics.map { it.completionRate }.average().toFloat(),
    totalActiveTime = metrics.sumOf { it.totalActiveTime },
    averageTasksPerDay = if (metrics.isEmpty()) 0f else metrics.map { it.tasksPlanned }.average().toFloat(),
    bestDay = metrics.maxByOrNull { it.completionRate },
    worstDay = metrics.minByOrNull { it.completionRate },
    totalTasks = metrics.sumOf { it.tasksPlanned },
    completedTasks = metrics.sumOf { it.tasksCompleted },
)
