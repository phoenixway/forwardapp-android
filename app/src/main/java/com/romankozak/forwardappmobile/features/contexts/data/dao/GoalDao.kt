package com.romankozak.forwardappmobile.features.contexts.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.romankozak.forwardappmobile.core.data.models.entities.GlobalGoalSearchResult
import com.romankozak.forwardappmobile.core.data.models.entities.Goal
import kotlinx.coroutines.flow.Flow

/**
 * Narrow read projection used only by legacy Orientation reconciliation.
 *
 * This is not a second Goal persistence model. It intentionally exposes only
 * the scalar fields required to reproduce Goal.toEffectiveOrientation().
 */
data class GoalOrientationBootstrapRow(
    val id: String,
    val text: String,
    val description: String?,
    val createdAt: Long,
    val updatedAt: Long?,
    val syncedAt: Long?,
    val isDeleted: Boolean,
    val version: Long,
    val valueImportance: Float,
    val valueImpact: Float,
    val effort: Float,
    val cost: Float,
    val risk: Float,
    val weightEffort: Float,
    val weightCost: Float,
    val weightRisk: Float,
    val scoringStatus: String,
    val goalStatus: String,
)

@Dao
interface GoalDao {
    @Query("SELECT id FROM goals WHERE id IN (:ids)")
    suspend fun findExistingIdsForMerge(ids: List<String>): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGoal(goal: Goal)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGoals(goals: List<Goal>)

    @Update
    suspend fun updateGoal(goal: Goal)

    @Update
    suspend fun updateGoals(goals: List<Goal>)

    @Query("DELETE FROM goals WHERE id = :id")
    suspend fun deleteGoalById(id: String)

    @Query("SELECT * FROM goals WHERE id = :id")
    suspend fun getGoalById(id: String): Goal?

    @Query(
        """
        UPDATE goals SET
            valueImportance = :importance,
            valueImpact = :impact,
            effort = :effort,
            cost = :cost,
            risk = :risk,
            weightEffort = :effortWeight,
            weightCost = :costWeight,
            weightRisk = :riskWeight,
            rawScore = :rawScore,
            displayScore = :displayScore,
            scoring_status = :scoringStatus
        WHERE id = :goalId
        """,
    )
    suspend fun projectCanonicalScoring(
        goalId: String,
        importance: Float,
        impact: Float,
        effort: Float,
        cost: Float,
        risk: Float,
        effortWeight: Float,
        costWeight: Float,
        riskWeight: Float,
        rawScore: Float,
        displayScore: Int,
        scoringStatus: String,
    )

    @Query("SELECT * FROM goals WHERE id IN (:ids)")
    fun getGoalsByIds(ids: List<String>): Flow<List<Goal>>

    @Query("SELECT * FROM goals WHERE id IN (:ids)")
    suspend fun getGoalsByIdsSuspend(ids: List<String>): List<Goal>

    @Query("SELECT * FROM goals")
    suspend fun getAll(): List<Goal>

    @Query("SELECT * FROM goals WHERE is_deleted = 0")
    suspend fun getAllVisible(): List<Goal>

    @Query("SELECT * FROM goals")
    fun getAllGoalsFlow(): Flow<List<Goal>>

    @Query("SELECT * FROM goals WHERE is_deleted = 0")
    fun getAllVisibleGoalsFlow(): Flow<List<Goal>>

    @Query("SELECT * FROM goals WHERE text LIKE '%' || :query || '%' AND is_deleted = 0")
    fun searchGoalsByText(query: String): Flow<List<Goal>>

    @Transaction
    @Query(
        """
        WITH goal_contexts(goalId, contextId) AS (
            SELECT mapping.sourceId, entry.workspaceId
            FROM workspace_backlog_entries entry
            JOIN legacy_subject_mappings mapping
              ON mapping.subjectId = entry.targetId
            WHERE entry.targetKind = 'ORIENTATION'
              AND entry.isDeleted = 0
              AND mapping.sourceType = 'GOAL'
              AND mapping.state = 'CUT_OVER'
              AND mapping.isDeleted = 0

            UNION

            SELECT bg.goal_id, bg.context_id
            FROM backlog_goal_association_links bg
        )
        SELECT DISTINCT
            g.*,
            gc.contextId as contextId
        FROM goals g
        JOIN goal_contexts gc ON gc.goalId = g.id
        WHERE (g.text LIKE :query OR g.description LIKE :query)
          AND g.is_deleted = 0
        """,
    )
    suspend fun searchGoalsGlobal(query: String): List<GlobalGoalSearchResult>

    @Query("SELECT COUNT(*) FROM goals WHERE is_deleted = 0")
    fun getAllGoalsCountFlow(): Flow<Int>

    @Query("UPDATE goals SET description = :markdown WHERE id = :goalId")
    suspend fun updateMarkdown(
        goalId: String,
        markdown: String,
    )

    @Query("DELETE FROM goals")
    suspend fun deleteAll()

    @Query("SELECT * FROM goals")
    suspend fun getAllRaw(): List<Goal>

    @Query(
        """
        SELECT
            id,
            text,
            description,
            createdAt,
            updatedAt,
            synced_at AS syncedAt,
            is_deleted AS isDeleted,
            version,
            valueImportance,
            valueImpact,
            effort,
            cost,
            risk,
            weightEffort,
            weightCost,
            weightRisk,
            scoring_status AS scoringStatus,
            goal_status AS goalStatus
        FROM goals
        """,
    )
    suspend fun getOrientationBootstrapRows(): List<GoalOrientationBootstrapRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(goals: List<Goal>)

    @Query(
        """
        SELECT g.*
        FROM goals g
        WHERE g.is_deleted = 0
          AND g.id IN (
                SELECT mapping.sourceId
                FROM workspace_backlog_entries entry
                JOIN legacy_subject_mappings mapping
                  ON mapping.subjectId = entry.targetId
                WHERE entry.workspaceId = :contextId
                  AND entry.targetKind = 'ORIENTATION'
                  AND entry.isDeleted = 0
                  AND mapping.sourceType = 'GOAL'
                  AND mapping.state = 'CUT_OVER'
                  AND mapping.isDeleted = 0
                UNION
                SELECT bg.goal_id
                FROM backlog_goal_association_links bg
                WHERE bg.context_id = :contextId
          )
        """,
    )
    fun getGoalsByContextIdFlow(contextId: String): Flow<List<Goal>>
}
