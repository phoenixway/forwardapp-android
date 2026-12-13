package com.romankozak.forwardappmobile.data.planning

import androidx.room.*
import com.romankozak.forwardappmobile.core.data.models.entities.planning.PlanningCommitmentRelationEntity
import kotlinx.coroutines.flow.Flow

private const val LIVE_ENDPOINTS = """SELECT c.id FROM planning_commitments c
    JOIN planning_scopes s ON s.id=c.scopeId
    JOIN managed_subjects m ON m.id=c.orientationId
    JOIN orientations o ON o.subjectId=m.id
    WHERE c.isDeleted=0 AND s.isDeleted=0 AND m.isDeleted=0 AND m.subjectType='ORIENTATION'"""

@Dao
interface PlanningCommitmentRelationDao {
    @Query(LIVE_ENDPOINTS)
    suspend fun liveEndpoints(): List<String>
    @Query(LIVE_ENDPOINTS + " AND c.id IN (:ids)")
    suspend fun liveEndpointsFor(ids: List<String>): List<String>
    @Query("SELECT * FROM planning_commitment_relations WHERE isDeleted=0")
    suspend fun liveRelations(): List<PlanningCommitmentRelationEntity>

    @Query("SELECT * FROM planning_commitment_relations ORDER BY relationOrder,id")
    suspend fun getAll(): List<PlanningCommitmentRelationEntity>
    @Query("SELECT * FROM planning_commitment_relations ORDER BY relationOrder,id")
    fun observeAll(): Flow<List<PlanningCommitmentRelationEntity>>
    @Query("SELECT * FROM planning_commitment_relations WHERE targetCommitmentId=:id AND isDeleted=0 ORDER BY relationOrder,id")
    fun observeIncoming(id: String): Flow<List<PlanningCommitmentRelationEntity>>
    @Query("SELECT * FROM planning_commitment_relations WHERE sourceCommitmentId=:id AND isDeleted=0 ORDER BY relationOrder,id")
    fun observeOutgoing(id: String): Flow<List<PlanningCommitmentRelationEntity>>
    @Query("SELECT * FROM planning_commitment_relations WHERE sourceCommitmentId=:id ORDER BY id")
    suspend fun outgoingHistory(id: String): List<PlanningCommitmentRelationEntity>
    @Query("SELECT * FROM planning_commitment_relations WHERE id=:id")
    suspend fun get(id: String): PlanningCommitmentRelationEntity?
    @Query("SELECT * FROM planning_commitment_relations WHERE syncedAt IS NULL ORDER BY id")
    suspend fun getUnsynced(): List<PlanningCommitmentRelationEntity>
    @Query("SELECT * FROM planning_commitment_relations WHERE COALESCE(updatedAt,createdAt)>:timestamp ORDER BY id")
    suspend fun changedSince(timestamp: Long): List<PlanningCommitmentRelationEntity>
    @Query("UPDATE planning_commitment_relations SET syncedAt=:at WHERE id=:id AND version=:version")
    suspend fun acknowledge(id: String, version: Long, at: Long)
    @Upsert suspend fun upsert(rows: List<PlanningCommitmentRelationEntity>)
    @Query("DELETE FROM planning_commitment_relations") suspend fun clear()
}
