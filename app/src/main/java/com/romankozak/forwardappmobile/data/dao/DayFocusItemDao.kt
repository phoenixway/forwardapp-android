package com.romankozak.forwardappmobile.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayFocusItem
import com.romankozak.forwardappmobile.core.data.models.entities.RelatedLink
import com.romankozak.forwardappmobile.core.data.models.entities.sameReferenceAs
import kotlinx.coroutines.flow.Flow

@Dao
interface DayFocusItemDao {
    @Query("SELECT id, version, updatedAt, isDeleted FROM day_focus_items WHERE id IN (:ids)")
    suspend fun findMergeRevisions(ids: List<String>): List<DayFocusMergeRevision>

    @Query("""
        SELECT id, dayPlanId, recurringKey FROM day_focus_items
        WHERE dayPlanId IN (:planIds) AND recurringKey IN (:recurringKeys)
    """)
    suspend fun findLegacyMergeIdentities(planIds: List<String>, recurringKeys: List<String>): List<LegacyDayFocusMergeIdentity>

    @Query("""
        SELECT id, dayPlanId, recurrenceSeriesId, recurrenceOccurrenceDayKey
        FROM day_focus_items
        WHERE recurrenceSeriesId IN (:seriesIds) AND recurrenceOccurrenceDayKey IN (:dayKeys)
    """)
    suspend fun findRecurrenceMergeIdentities(seriesIds: List<String>, dayKeys: List<String>): List<DayRecurrenceMergeIdentity>

    @Query("SELECT * FROM day_focus_items WHERE isDeleted = 0 ORDER BY dayPlanId ASC, `order` ASC, createdAt ASC")
    fun getAllVisibleItemsFlow(): Flow<List<DayFocusItem>>

    @Query("""
        SELECT * FROM day_focus_items
        WHERE id >= COALESCE(:afterId, '') AND (:afterId IS NULL OR id > :afterId)
        ORDER BY id LIMIT :limit
    """)
    suspend fun loadSnapshotPage(afterId: String?, limit: Int): List<DayFocusItem>

    @Query("SELECT * FROM day_focus_items ORDER BY dayPlanId ASC, `order` ASC, createdAt ASC")
    suspend fun getAllSync(): List<DayFocusItem>

    @Query(
        """
        SELECT * FROM day_focus_items
        WHERE dayPlanId = :dayPlanId
        ORDER BY `order` ASC, createdAt ASC
        """,
    )
    suspend fun getItemsForDayPlanSync(dayPlanId: String): List<DayFocusItem>

    @Query(
        """
        SELECT * FROM day_focus_items
        WHERE dayPlanId = :dayPlanId AND isDeleted = 0
        ORDER BY `order` ASC, createdAt ASC
        """,
    )
    fun getItemsForDayPlan(dayPlanId: String): Flow<List<DayFocusItem>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: DayFocusItem)

    @Update
    suspend fun update(item: DayFocusItem)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<DayFocusItem>)

    @Query("SELECT * FROM day_focus_items WHERE id = :itemId LIMIT 1")
    suspend fun getByIdForCanonicalRecurrenceSync(itemId: String): DayFocusItem?

    /** Current occurrence only. Reads the latest row so unrelated edits and provenance survive. */
    @Transaction
    suspend fun removeRelatedLink(itemId: String, link: RelatedLink, now: Long): DayFocusItem {
        val current = requireNotNull(getByIdForCanonicalRecurrenceSync(itemId)) { "Фокус дня недоступний" }
        require(!current.isDeleted) { "Фокус дня видалений" }
        val links = current.relatedLinks.orEmpty()
        val remaining = links.filterNot { it.sameReferenceAs(link) }
        if (remaining.size == links.size) return current
        val updated = current.copy(
            relatedLinks = remaining,
            updatedAt = maxOf(now, current.updatedAt ?: current.createdAt),
            syncedAt = null,
            version = Math.addExact(current.version, 1L),
        )
        update(updated)
        return updated
    }

    @Query(
        """
        UPDATE day_focus_items
        SET isDeleted = 1,
            updatedAt = :updatedAt,
            syncedAt = NULL,
            version = version + 1
        WHERE id = :itemId
        """,
    )
    suspend fun softDelete(itemId: String, updatedAt: Long)

    @Query(
        """
        UPDATE canonical_recurring_series
        SET isDeleted = 1,
            updatedAt = :updatedAt,
            syncedAt = NULL,
            version = version + 1
        WHERE id = :seriesId
          AND isDeleted = 0
        """,
    )
    suspend fun softDeleteCanonicalSeriesMaster(seriesId: String, updatedAt: Long)

    @Query(
        """
        UPDATE day_focus_items
        SET isDeleted = 1,
            updatedAt = :updatedAt,
            syncedAt = NULL,
            version = version + 1
        WHERE recurrenceSeriesId = :seriesId
          AND isDeleted = 0
        """,
    )
    suspend fun softDeleteByRecurrenceSeriesId(seriesId: String, updatedAt: Long)

    @Transaction
    suspend fun softDeleteCanonicalRecurrenceSeries(
        seriesId: String,
        updatedAt: Long,
    ) {
        softDeleteCanonicalSeriesMaster(seriesId = seriesId, updatedAt = updatedAt)
        softDeleteByRecurrenceSeriesId(seriesId = seriesId, updatedAt = updatedAt)
    }

    @Query(
        """
        UPDATE day_focus_items
        SET `order` = :order,
            updatedAt = :updatedAt,
            syncedAt = NULL,
            version = version + 1
        WHERE id = :itemId
        """,
    )
    suspend fun updateOrder(itemId: String, order: Long, updatedAt: Long)
}
