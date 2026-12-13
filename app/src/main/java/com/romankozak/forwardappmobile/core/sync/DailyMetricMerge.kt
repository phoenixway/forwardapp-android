package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DailyMetric
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toEntity
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DailyMetricSnapshot
import com.romankozak.forwardappmobile.data.dao.DailyMetricDao
import com.romankozak.forwardappmobile.data.dao.PROGRESS_ID_PREFIX
import com.romankozak.forwardappmobile.data.dao.progressMetricId
import com.romankozak.forwardappmobile.database.AppDatabase

// Pre-existing UUID observations remain independent backup records.
internal suspend fun AppDatabase.mergeDailyMetrics(
    dao: DailyMetricDao, incoming: List<DailyMetricSnapshot>, remap: Map<String, String>, restore: Boolean,
) {
    if (incoming.isEmpty()) return
    if (restore) {
        dao.insertMetrics(incoming.map { it.toEntity() })
        return
    }
    withTransaction {
        val seen = mutableSetOf<String>()
        for (batch in incoming.asSequence().chunked(DAY_MERGE_BATCH_SIZE)) {
            val rows = batch.map { row ->
                val canonical = row.id.startsWith(PROGRESS_ID_PREFIX)
                require(!canonical || row.id == progressMetricId(row.dayPlanId)) { "Invalid Day progress key" }
                val plan = remap[row.dayPlanId] ?: row.dayPlanId
                row.copy(dayPlanId = plan, id = if (canonical) progressMetricId(plan) else row.id).toEntity()
            }
            val local = dao.byIds(rows.map { it.id }).associateBy { it.id }
            dao.insertMetrics(rows.mapNotNull { next ->
                require(seen.add(next.id)) { "Duplicate daily metric" }
                val prior = local[next.id]
                when {
                    prior == null -> next
                    prior.toSnapshot() == next.toSnapshot() -> null
                    next.id == progressMetricId(next.dayPlanId) -> metricWinner(prior, next)
                    else -> next
                }
            })
        }
    }
}

private fun metricWinner(local: DailyMetric, incoming: DailyMetric): DailyMetric? {
    require(local.dayPlanId == incoming.dayPlanId && local.date == incoming.date) { "Day progress moved" }
    if (incoming.version < local.version) return null
    require(incoming.sameObservations(local)) { "Conflicting daily observations" }
    if (incoming.version > local.version) return incoming
    val left = local.toSnapshot()
    val right = incoming.toSnapshot()
    require(left == right.copy(createdAt = left.createdAt, updatedAt = left.updatedAt)) {
        "Conflicting daily metric revision"
    }
    return incoming.copy(createdAt = minOf(left.createdAt, right.createdAt), updatedAt = maxOf(left.updatedAt, right.updatedAt))
        .takeUnless { it.toSnapshot() == left }
}

internal fun DailyMetric.sameObservations(other: DailyMetric) =
    totalBreakTime == other.totalBreakTime && morningEnergyLevel == other.morningEnergyLevel &&
        eveningEnergyLevel == other.eveningEnergyLevel && overallMood == other.overallMood &&
        stressLevel == other.stressLevel && customMetrics == other.customMetrics
