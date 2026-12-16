package com.romankozak.forwardappmobile.features.missions.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.romankozak.forwardappmobile.core.data.models.entities.tactical.TacticalActivitySlot
import kotlinx.coroutines.flow.Flow

@Dao
interface TacticalActivitySlotDao {
    @Query(
        """
        SELECT * FROM tactical_activity_slots
        WHERE is_deleted = 0
        ORDER BY slot_order ASC, created_at ASC
        """,
    )
    fun observeSlots(): Flow<List<TacticalActivitySlot>>

    @Query("SELECT * FROM tactical_activity_slots")
    suspend fun getAllSync(): List<TacticalActivitySlot>

    @Query("SELECT * FROM tactical_activity_slots WHERE id IN (:ids) OR context_id IN (:targets)")
    suspend fun getByIdentities(ids: List<String>, targets: List<String>): List<TacticalActivitySlot>

    @Transaction
    suspend fun insertAll(slots: List<TacticalActivitySlot>) {
        writeActivitySlots(slots) { _, _ -> true }
    }

    @Query(
        "UPDATE tactical_activity_slots SET synced_at = :syncedAt " +
            "WHERE id = :slotId AND version = :expectedVersion",
    )
    suspend fun markSyncedIfVersionMatches(
        slotId: String,
        expectedVersion: Long,
        syncedAt: Long,
    ): Int

    @Query("DELETE FROM tactical_activity_slots")
    suspend fun deleteAll()

    @Query("SELECT * FROM tactical_activity_slots WHERE context_id = :contextId AND is_deleted = 0 LIMIT 1")
    suspend fun getActiveSlotForContext(contextId: String): TacticalActivitySlot?

    @Query("SELECT * FROM tactical_activity_slots WHERE context_id = :contextId LIMIT 1")
    suspend fun getSlotForContext(contextId: String): TacticalActivitySlot?

    @Query("SELECT COALESCE(MAX(slot_order), -1) FROM tactical_activity_slots WHERE is_deleted = 0")
    suspend fun getMaxSlotOrder(): Long

    @Transaction
    suspend fun insertSlot(slot: TacticalActivitySlot) = insertAll(listOf(slot))

    @Insert
    suspend fun insertNewSlots(slots: List<TacticalActivitySlot>)

    @Update
    suspend fun updateSlot(slot: TacticalActivitySlot)

    @Query(
        """
        UPDATE tactical_activity_slots
        SET is_deleted = 1, updated_at = :updatedAt, synced_at = NULL, version = version + 1
        WHERE context_id = :contextId AND is_deleted = 0
        """,
    )
    suspend fun softDeleteSlotByContextId(
        contextId: String,
        updatedAt: Long,
    )
}

/** Caller owns the transaction. REPLACE would evict the other slot on a context_id collision. */
internal suspend fun TacticalActivitySlotDao.writeActivitySlots(
    rows: List<TacticalActivitySlot>,
    accept: (TacticalActivitySlot, TacticalActivitySlot?) -> Boolean,
) {
    val ids = hashSetOf<String>()
    val targets = hashSetOf<String>()
    for (batch in rows.asSequence().chunked(64)) {
        val existing = getByIdentities(batch.map { it.id }, batch.map { it.contextId })
        val byId = existing.associateBy { it.id }
        val byTarget = existing.associateBy { it.contextId }
        val inserts = mutableListOf<TacticalActivitySlot>()
        for (row in batch) {
            require(ids.add(row.id) && targets.add(row.contextId)) { "Repeated activity slot identity" }
            val current = byId[row.id]
            require(current == byTarget[row.contextId]) { "Conflicting activity slot identity" }
            if (!accept(row, current)) continue
            if (current == null) inserts.add(row) else if (current != row) updateSlot(row)
        }
        if (inserts.isNotEmpty()) insertNewSlots(inserts)
    }
}
