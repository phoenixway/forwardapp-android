package com.romankozak.forwardappmobile.features.contexts.data.dao

import com.romankozak.forwardappmobile.data.workspace.CONNECTIONS_OWNER_READ_SQL

import androidx.room.Dao
import androidx.room.Upsert
import androidx.room.Query
import androidx.room.Update
import com.romankozak.forwardappmobile.core.data.models.entities.MusicNoteEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MusicNoteDao {
    @Query("SELECT * FROM music_notes WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<String>): List<MusicNoteEntity>

    @Upsert
    suspend fun insert(musicNote: MusicNoteEntity)

    @Upsert
    suspend fun insertAll(items: List<MusicNoteEntity>)

    @Update
    suspend fun update(musicNote: MusicNoteEntity)

    @Query("SELECT * FROM music_notes WHERE id = :id")
    suspend fun getById(id: String): MusicNoteEntity?

    @Query(
        """
        SELECT mn.*
        FROM music_notes AS mn
        INNER JOIN attachments AS a
            ON a.entity_id = mn.id AND a.attachment_type = :attachmentType
        INNER JOIN workspace_connections AS link
            ON link.attachmentId = a.id AND link.isDeleted = 0
        INNER JOIN workspaces AS w
            ON w.id = link.workspaceId
        WHERE w.id = """ + CONNECTIONS_OWNER_READ_SQL + """
          AND w.isDeleted = 0
          AND a.isDeleted = 0
        ORDER BY mn.updatedAt DESC
        """,
    )
    fun getForContext(
        contextId: String,
        attachmentType: String,
    ): Flow<List<MusicNoteEntity>>

    @Query("SELECT * FROM music_notes")
    fun getAllAsFlow(): Flow<List<MusicNoteEntity>>

    @Query("SELECT * FROM music_notes")
    suspend fun getAll(): List<MusicNoteEntity>

    @Query("SELECT * FROM music_notes WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun findByName(name: String): MusicNoteEntity?

    @Query("DELETE FROM music_notes WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM music_notes")
    suspend fun deleteAll()
}
