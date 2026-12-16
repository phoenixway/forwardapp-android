package com.romankozak.forwardappmobile.features.mainscreen.arc

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import com.romankozak.forwardappmobile.core.data.models.entities.ArcQuestEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ArcQuestDao {
    @Query(
        """
        SELECT * FROM arc_quests
        WHERE arc_key = :arcKey AND is_deleted = 0
        ORDER BY quest_order ASC, createdAt ASC
        """,
    )
    fun observeArcQuests(arcKey: String): Flow<List<ArcQuestEntity>>

    @Query("SELECT * FROM arc_quests ORDER BY arc_key ASC, quest_order ASC, id ASC")
    fun observeAllRows(): Flow<List<ArcQuestEntity>>

    @Query(
        """
        SELECT DISTINCT arc_key FROM arc_quests
        WHERE is_deleted = 0
        ORDER BY arc_key ASC
        """,
    )
    fun observeNonEmptyArcKeys(): Flow<List<String>>

    @Query("SELECT * FROM arc_quests")
    suspend fun getAllSync(): List<ArcQuestEntity>

    @Query("""
        SELECT MIN(COALESCE(c.commitmentOrder, q.quest_order)) FROM arc_quests q
        LEFT JOIN planning_commitments c ON c.scopeId=:scopeId AND c.role='FOCUS'
            AND c.provenanceSourceType='ARC_QUEST' AND c.provenanceSourceId=q.id
        WHERE q.arc_key=:arcKey AND ((c.id IS NOT NULL AND c.isDeleted=0) OR (c.id IS NULL AND q.is_deleted=0))
    """)
    suspend fun minimumCanonicalOrder(scopeId: String, arcKey: String): Long?

    @Upsert
    suspend fun insertAll(quests: List<ArcQuestEntity>)

    @Query("DELETE FROM arc_quests")
    suspend fun deleteAll()

    @Query("SELECT * FROM arc_quests WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<String>): List<ArcQuestEntity>

    @Query("SELECT * FROM arc_quests WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ArcQuestEntity?

    @Upsert
    suspend fun insert(quest: ArcQuestEntity)

    @Update
    suspend fun update(quest: ArcQuestEntity)

    /**
     * Canonical QUEST -> legacy ArcQuest compatibility projection.
     * Intentionally does not advance ArcQuest extension version metadata.
     */
    @Query(
        """
        UPDATE arc_quests
        SET title = :title,
            description = :description,
            is_deleted = :isDeleted
        WHERE id = :questId
        """,
    )
    suspend fun projectCommonFields(
        questId: String,
        title: String,
        description: String?,
        isDeleted: Boolean,
    )

    /** Canonical Planning/Orientation -> legacy compatibility projection. */
    @Query(
        """
        UPDATE arc_quests
        SET title = :title,
            description = :description,
            status = :status,
            quest_order = :order,
            is_deleted = :isDeleted
        WHERE id = :questId
        """,
    )
    suspend fun projectCanonicalFields(
        questId: String,
        title: String,
        description: String?,
        status: String,
        order: Long,
        isDeleted: Boolean,
    )

    @Query("SELECT COALESCE(MIN(quest_order), 0) FROM arc_quests WHERE arc_key = :arcKey AND is_deleted = 0")
    suspend fun getMinOrder(arcKey: String): Long

    @Query(
        """
        UPDATE arc_quests
        SET quest_order = :order, updatedAt = :updatedAt, synced_at = NULL, version = version + 1
        WHERE id = :questId
        """,
    )
    suspend fun updateOrder(
        questId: String,
        order: Long,
        updatedAt: Long,
    )

    @Transaction
    suspend fun updateOrders(
        questIds: List<String>,
        updatedAt: Long,
    ) {
        questIds.forEachIndexed { index, questId ->
            updateOrder(questId = questId, order = index.toLong(), updatedAt = updatedAt)
        }
    }
}
