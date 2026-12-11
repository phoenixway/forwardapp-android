package com.romankozak.forwardappmobile.data.workspace

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.withTransaction
import com.google.gson.Gson
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspacePresentationPreferencesEntity
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSnapshot
import com.romankozak.forwardappmobile.core.sync.toTransportSnapshot
import com.romankozak.forwardappmobile.database.AppDatabase
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Device-local alternatives. They do not participate in preference capture or snapshot export. */
@Entity(
    tableName = "workspace_preference_conflicts",
    primaryKeys = ["workspaceId", "candidateJson"],
    foreignKeys = [ForeignKey(entity = WorkspacePresentationPreferencesEntity::class,
        parentColumns = ["workspaceId"], childColumns = ["workspaceId"], onDelete = ForeignKey.CASCADE)],
)
data class WorkspacePreferenceCandidate(
    val workspaceId: String, val candidateJson: String, val version: Long, val updatedAt: Long,
)

data class WorkspacePreferenceConflictRow(
    @Embedded val local: WorkspacePresentationPreferencesEntity,
    val workspaceName: String?,
    val candidateJson: String,
)

data class WorkspacePreferenceConflict(
    val workspaceId: String,
    val workspaceName: String?,
    val local: WorkspacePresentationPreferencesSnapshot,
    val alternatives: List<WorkspacePresentationPreferencesSnapshot>,
)

@Dao
interface WorkspacePreferenceConflictDao {
    @Query("""SELECT EXISTS(SELECT 1 FROM workspace_preference_conflicts c
              JOIN workspaces w ON w.id = c.workspaceId WHERE w.isDeleted = 0)""")
    fun hasPending(): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun remember(candidate: WorkspacePreferenceCandidate)

    @Query("""SELECT p.*, w.nameOverride AS workspaceName, c.candidateJson
              FROM workspace_preference_conflicts c
              JOIN workspace_presentation_preferences p ON p.workspaceId = c.workspaceId
                   AND p.version = c.version AND p.updatedAt = c.updatedAt
              JOIN workspaces w ON w.id = p.workspaceId AND w.isDeleted = 0
              ORDER BY p.workspaceId, c.candidateJson""")
    fun observeRows(): Flow<List<WorkspacePreferenceConflictRow>>

    @Query("SELECT candidateJson FROM workspace_preference_conflicts WHERE workspaceId=:id AND version=:version AND updatedAt=:stamp ORDER BY candidateJson")
    suspend fun candidates(id: String, version: Long, stamp: Long): List<String>

}

class WorkspacePreferenceConflicts @Inject constructor(private val db: AppDatabase) {
    private val dao get() = db.workspacePreferenceConflictDao()

    fun hasPending(): Flow<Boolean> = dao.hasPending()

    fun observe(): Flow<List<WorkspacePreferenceConflict>> = dao.observeRows().map { rows ->
        rows.groupBy { it.local.workspaceId }.map { (id, entries) ->
            val first = entries.first()
            WorkspacePreferenceConflict(id, first.workspaceName, first.local.toTransportSnapshot(),
                entries.map { decode(it.candidateJson) }.distinct())
        }
    }

    suspend fun resolve(conflict: WorkspacePreferenceConflict, chosen: WorkspacePresentationPreferencesSnapshot): Boolean =
        db.withTransaction {
            val prefs = db.workspacePresentationPreferencesDao()
            val local = prefs.getForLiveWorkspace(conflict.workspaceId) ?: return@withTransaction false
            if (local.toTransportSnapshot() != conflict.local) return@withTransaction false
            val alternatives = dao.candidates(local.workspaceId, local.version, local.updatedAt).map(::decode).toSet()
            if (alternatives.isEmpty() || alternatives != conflict.alternatives.toSet()) return@withTransaction false
            if (chosen != conflict.local && chosen !in alternatives) return@withTransaction false
            check(local.version < Long.MAX_VALUE) { "Preference revision limit reached" }
            prefs.upsert(local.copy(defaultViewModeName = chosen.defaultViewModeName,
                isAttachmentsExpanded = chosen.isAttachmentsExpanded, showCheckboxes = chosen.showCheckboxes,
                createdAt = chosen.createdAt, updatedAt = maxOf(System.currentTimeMillis(), local.updatedAt),
                version = local.version + 1, syncedAt = null))
            true
        }

    companion object {
        private val gson = Gson()
        internal fun candidate(image: WorkspacePresentationPreferencesSnapshot) =
            WorkspacePreferenceCandidate(image.workspaceId, gson.toJson(image), image.version, image.updatedAt)

        private fun decode(json: String): WorkspacePresentationPreferencesSnapshot =
            gson.fromJson(json, WorkspacePresentationPreferencesSnapshot::class.java)
    }
}
