package com.romankozak.forwardappmobile.features.contexts.data.dao

import com.romankozak.forwardappmobile.data.workspace.CONNECTIONS_OWNER_READ_SQL

import androidx.room.Dao
import androidx.room.Upsert
import androidx.room.Query
import androidx.room.Update
import com.romankozak.forwardappmobile.core.data.models.entities.NoteDocumentEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteDocumentDao {
    @Query("SELECT * FROM note_documents WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<String>): List<NoteDocumentEntity>

    @Upsert
    suspend fun insertDocument(document: NoteDocumentEntity)

    @Query("""UPDATE note_documents SET lastCursorPosition = :cursor
        WHERE id = :id AND version = :version AND updatedAt = :updatedAt AND isDeleted = 0""")
    suspend fun updateLocalCursor(id: String, version: Long, updatedAt: Long, cursor: Int)

    @Update
    suspend fun updateDocument(document: NoteDocumentEntity)

    @Query("SELECT * FROM note_documents WHERE id = :documentId")
    suspend fun getDocumentById(documentId: String): NoteDocumentEntity?

    @Query("SELECT * FROM note_documents WHERE id = :documentId")
    fun getDocumentByIdFlow(documentId: String): Flow<NoteDocumentEntity?>

    @Query(
        """
        SELECT nd.*
        FROM note_documents AS nd
        INNER JOIN attachments AS a
            ON a.entity_id = nd.id AND a.attachment_type = 'NOTE_DOCUMENT'
        INNER JOIN workspace_connections AS link
            ON link.attachmentId = a.id AND link.isDeleted = 0
        INNER JOIN workspaces AS w
            ON w.id = link.workspaceId
        WHERE w.id = """ + CONNECTIONS_OWNER_READ_SQL + """
          AND w.isDeleted = 0
          AND a.isDeleted = 0
        ORDER BY nd.updatedAt DESC
        """,
    )
    fun getDocumentsForContext(contextId: String): Flow<List<NoteDocumentEntity>>

    @Query("DELETE FROM note_documents WHERE id = :documentId")
    suspend fun deleteDocumentById(documentId: String)

    @Upsert
    suspend fun insertAllDocuments(items: List<NoteDocumentEntity>)

    @Query("DELETE FROM note_documents")
    suspend fun deleteAllDocuments()

    @Query("SELECT * FROM note_documents")
    suspend fun getAllDocuments(): List<NoteDocumentEntity>

    @Query("SELECT * FROM note_documents")
    fun getAllDocumentsAsFlow(): Flow<List<NoteDocumentEntity>>

    @Query("SELECT * FROM note_documents WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun findByName(name: String): NoteDocumentEntity?

    @Query("SELECT * FROM note_documents")
    suspend fun getAllDocumentsRaw(): List<NoteDocumentEntity>
}
