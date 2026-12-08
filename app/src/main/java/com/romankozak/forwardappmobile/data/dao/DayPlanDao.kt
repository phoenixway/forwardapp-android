
package com.romankozak.forwardappmobile.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import com.romankozak.forwardappmobile.core.data.models.entities.DayStatus
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayPlan
import kotlinx.coroutines.flow.Flow

@Dao
interface DayPlanDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(plan: DayPlan)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(plans: List<DayPlan>)

    @Update
    suspend fun update(plan: DayPlan)

    @Delete
    suspend fun delete(plan: DayPlan)

    @Query("SELECT * FROM day_plans WHERE id = :planId LIMIT 1")
    suspend fun getPlanById(planId: String): DayPlan?

    @Query(
        """
        SELECT * FROM day_plans
        WHERE date = :dayStartMillis AND isDeleted = 0
        ORDER BY CASE WHEN id LIKE 'day_plan_%' THEN 1 ELSE 0 END ASC,
                 createdAt ASC,
                 updatedAt ASC
        LIMIT 1
        """,
    )
    suspend fun getPlanForDateSync(dayStartMillis: Long): DayPlan?

    @Query(
        """
        SELECT * FROM day_plans
        WHERE date = :dayStartMillis AND isDeleted = 0
        ORDER BY CASE WHEN id LIKE 'day_plan_%' THEN 1 ELSE 0 END ASC,
                 createdAt ASC,
                 updatedAt ASC
        """,
    )
    suspend fun getActivePlansForDateSync(dayStartMillis: Long): List<DayPlan>

    @Query(PERSONAL_DAY_ROWS)
    suspend fun getActivePersonalDayPlans(start: Long, scopeId: String): List<DayPlan>

    @Query(PERSONAL_DAY_ROWS + " LIMIT 1")
    fun observePersonalDay(start: Long, scopeId: String): Flow<DayPlan?>

    @Query(
        """
        SELECT * FROM day_plans
        WHERE date >= :startInclusiveMillis
          AND date < :endExclusiveMillis
          AND isDeleted = 0
        ORDER BY CASE WHEN id LIKE 'day_plan_%' THEN 1 ELSE 0 END ASC,
                 ABS(date - :anchorMillis) ASC,
                 createdAt ASC,
                 updatedAt ASC
        LIMIT 1
        """,
    )
    suspend fun getPlanForDateWindowSync(
        startInclusiveMillis: Long,
        endExclusiveMillis: Long,
        anchorMillis: Long,
    ): DayPlan?

    @Query(
        """
        SELECT * FROM day_plans
        WHERE date < :dayStartMillis AND isDeleted = 0
        ORDER BY date DESC,
                 CASE WHEN id LIKE 'day_plan_%' THEN 1 ELSE 0 END ASC,
                 createdAt ASC,
                 updatedAt ASC
        LIMIT 1
        """,
    )
    suspend fun getLatestPlanBeforeDate(dayStartMillis: Long): DayPlan?

    @Query(
        """
        SELECT * FROM day_plans
        WHERE date = :dayStartMillis AND isDeleted = 0
        ORDER BY CASE WHEN id LIKE 'day_plan_%' THEN 1 ELSE 0 END ASC,
                 createdAt ASC,
                 updatedAt ASC
        LIMIT 1
        """,
    )
    fun getPlanForDate(dayStartMillis: Long): Flow<DayPlan?>

    @Query("SELECT * FROM day_plans WHERE date BETWEEN :startDate AND :endDate ORDER BY date ASC")
    fun getPlansForDateRange(
        startDate: Long,
        endDate: Long,
    ): Flow<List<DayPlan>>

    @Query("SELECT * FROM day_plans ORDER BY date DESC LIMIT :limit")
    fun getRecentPlans(limit: Int = 30): Flow<List<DayPlan>>

    @Query("SELECT * FROM day_plans WHERE status = :status ORDER BY date ASC")
    fun getPlansByStatus(status: DayStatus): Flow<List<DayPlan>>

    @Query("SELECT * FROM day_plans ORDER BY date ASC")
    fun getAllPlans(): Flow<List<DayPlan>>

    @Query(
        """
        UPDATE day_plans
        SET status = :status,
            updatedAt = :updatedAt,
            version = version + 1,
            syncedAt = NULL
        WHERE id = :planId
        """,
    )
    suspend fun updatePlanStatus(
        planId: String,
        status: DayStatus,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE day_plans 
        SET totalCompletedMinutes = :minutes, 
            completionPercentage = :percentage, 
            updatedAt = :updatedAt,
            version = version + 1,
            syncedAt = NULL
        WHERE id = :planId
        """,
    )
    suspend fun updatePlanProgress(
        planId: String,
        minutes: Long,
        percentage: Float,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE day_plans
        SET predictedDurationMinutes = :minutes,
            updatedAt = :updatedAt,
            version = version + 1,
            syncedAt = NULL
        WHERE id = :planId
        """,
    )
    suspend fun updatePredictedDurationMinutes(
        planId: String,
        minutes: Long?,
        updatedAt: Long,
    )

    /** Derived compatibility projection; canonical Day planning owns these fields after activation. */
    @Query(
        """
        UPDATE day_plans
        SET date = :date,
            name = :name,
            status = :status,
            predictedDurationMinutes = :predictedDurationMinutes
        WHERE id = :planId
        """,
    )
    suspend fun projectCanonicalPlanningFields(
        planId: String,
        date: Long,
        name: String?,
        status: DayStatus,
        predictedDurationMinutes: Long?,
    )

    @Query("SELECT id FROM day_plans WHERE date >= :date")
    suspend fun getFutureDayPlanIds(date: Long): List<String>

    @Query("SELECT * FROM day_plans WHERE id = :planId LIMIT 1")
    fun getPlanByIdStream(planId: String): Flow<DayPlan?>

    @Query("""
        SELECT * FROM day_plans
        WHERE id >= COALESCE(:afterId, '') AND (:afterId IS NULL OR id > :afterId)
        ORDER BY id LIMIT :limit
    """)
    suspend fun loadSnapshotPage(afterId: String?, limit: Int): List<DayPlan>

    // --- Backup Methods ---
    @Query("SELECT * FROM day_plans")
    suspend fun getAllPlansSync(): List<DayPlan>

    @Query("DELETE FROM day_plans")
    suspend fun deleteAllPlans()

    @Upsert
    suspend fun insertPlans(plans: List<DayPlan>)
}

// A legacy row has no stored zone. It remains accessible by its original calendar start.
private const val PERSONAL_DAY_ROWS = """
    SELECT p.* FROM day_plans p
    LEFT JOIN day_planning_scope_extensions e ON e.scopeId = p.id
    WHERE p.isDeleted = 0 AND (p.id = :scopeId OR (e.localDate IS NULL AND p.date = :start))
    ORDER BY (p.id = :scopeId) DESC, (p.id LIKE 'day_plan_%') ASC, p.createdAt ASC, p.updatedAt ASC, p.id ASC
"""
