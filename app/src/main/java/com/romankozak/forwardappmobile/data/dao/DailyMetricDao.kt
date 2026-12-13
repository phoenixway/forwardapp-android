
package com.romankozak.forwardappmobile.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DailyMetric
import kotlinx.coroutines.flow.Flow

internal const val PROGRESS_ID_PREFIX = "day-progress:v1:"
internal fun progressMetricId(plan: String) = PROGRESS_ID_PREFIX + plan

// SQLite selects the bare id from the row supplying the single MAX.
// The primary key breaks ties. Canonical tombstones hide legacy history.
// One grouped scan avoids a correlated scan for every historical sample.
private const val CURRENT = """SELECT * FROM daily_metrics WHERE isDeleted=0 AND id IN (
    SELECT winner FROM (
        SELECT id AS winner, MAX(printf('%d:%020d:%020d:%s',
            id=('$PROGRESS_ID_PREFIX' || dayPlanId), COALESCE(updatedAt,createdAt), version, id)) AS rankKey
        FROM daily_metrics WHERE isDeleted=0 OR id=('$PROGRESS_ID_PREFIX' || dayPlanId)
        GROUP BY dayPlanId
    )
)"""

// Most property edits can read the current metric directly by primary key.
// Search only this Day's legacy records when the canonical ID is absent.
// A canonical tombstone must also suppress this fallback.
private const val CURRENT_DAY = """SELECT * FROM daily_metrics WHERE dayPlanId=:dayPlanId AND isDeleted=0 AND id=COALESCE(
    (SELECT id FROM daily_metrics WHERE id=('$PROGRESS_ID_PREFIX' || :dayPlanId)),
    (SELECT id FROM daily_metrics WHERE dayPlanId=:dayPlanId AND isDeleted=0
     ORDER BY COALESCE(updatedAt,createdAt) DESC, version DESC, id DESC LIMIT 1)
)"""

@Dao
interface DailyMetricDao {
    @Query("SELECT * FROM daily_metrics WHERE id=:id")
    suspend fun byId(id: String): DailyMetric?

    @Query("SELECT * FROM daily_metrics WHERE id IN (:ids)")
    suspend fun byIds(ids: List<String>): List<DailyMetric>

    @Query("""SELECT * FROM daily_metrics WHERE dayPlanId=:plan AND isDeleted=0 AND
        (totalBreakTime<>0 OR morningEnergyLevel IS NOT NULL OR eveningEnergyLevel IS NOT NULL OR
        overallMood IS NOT NULL OR stressLevel IS NOT NULL OR customMetrics IS NOT NULL)
        ORDER BY COALESCE(updatedAt,createdAt) DESC, version DESC, id DESC LIMIT 1""")
    suspend fun latestObservation(plan: String): DailyMetric?

    @Upsert
    suspend fun insert(metric: DailyMetric)

    @Update
    suspend fun update(metric: DailyMetric)

    @Delete
    suspend fun delete(metric: DailyMetric)

    @Query(CURRENT_DAY)
    suspend fun getMetricForDay(dayPlanId: String): DailyMetric?

    @Query(CURRENT + " AND date = :date ORDER BY dayPlanId LIMIT 1")
    suspend fun getMetricByDate(date: Long): DailyMetric?

    @Query(CURRENT + " AND date BETWEEN :startDate AND :endDate ORDER BY date ASC")
    fun getMetricsForDateRange(
        startDate: Long,
        endDate: Long,
    ): Flow<List<DailyMetric>>

    @Query(CURRENT + " ORDER BY date DESC LIMIT :limit")
    fun getRecentMetrics(limit: Int = 30): Flow<List<DailyMetric>>

    @Query(CURRENT + " ORDER BY date ASC")
    fun getAllMetrics(): Flow<List<DailyMetric>>

    @Query("SELECT AVG(completionRate) FROM ($CURRENT) WHERE date BETWEEN :startDate AND :endDate")
    suspend fun getAverageCompletionRate(
        startDate: Long,
        endDate: Long,
    ): Float?

    @Query(
        """
        SELECT AVG(morningEnergyLevel) FROM ($CURRENT)
        WHERE date BETWEEN :startDate AND :endDate
          AND morningEnergyLevel IS NOT NULL
        """,
    )
    suspend fun getAverageEnergyLevel(
        startDate: Long,
        endDate: Long,
    ): Float?

    @Query(CURRENT_DAY)
    fun getMetricForDayStream(dayPlanId: String): Flow<DailyMetric?>

    @Query("SELECT MAX(completedPoints) FROM ($CURRENT)")
    suspend fun getMaxCompletedPoints(): Int?

    // --- Backup Methods ---
    @Query("SELECT * FROM daily_metrics")
    suspend fun getAll(): List<DailyMetric>

    @Query("DELETE FROM daily_metrics")
    suspend fun deleteAllMetrics()

    @Upsert
    suspend fun insertMetrics(metrics: List<DailyMetric>)
}
