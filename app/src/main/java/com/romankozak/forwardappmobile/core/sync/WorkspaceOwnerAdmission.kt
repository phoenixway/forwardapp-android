package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.database.AppDatabase
import java.io.File
import androidx.sqlite.db.SupportSQLiteDatabase
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.toWorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.sync.toWorkspaceSnapshot

/** Called inside the same Room transaction as the committed receipt. */
internal suspend fun AppDatabase.applyWorkspaceOwnerBody(file: File) {
    val sql = openHelper.writableDatabase
    check(sql.inTransaction())
    WorkspaceOwnerJournal(sql).window()
    // The connection-local table bounds JVM memory and enforces evidence within this exact body.
    sql.execSQL("CREATE TEMP TABLE incoming_workspace_owners(id TEXT PRIMARY KEY NOT NULL, used INTEGER NOT NULL DEFAULT 0)")
    try {
        readWorkspaceOwnerBody(file, acceptOwner = { candidate, ownerOnly, proof ->
            sql.execSQL("INSERT INTO temp.incoming_workspace_owners(id) VALUES (?)", arrayOf(candidate.id))
            val current = workspaceDao().getById(candidate.id)
            if (current != null) {
                require(current.provenance == "STANDALONE" && current.sourceContextId == null) { "Workspace provenance conflict" }
                if (current.isDeleted != candidate.isDeleted) {
                    require(ownerOnly && !sql.hasWorkspaceDependencies(candidate.id)) {
                        "Workspace lifecycle requires full dependency exchange"
                    }
                }
                if (current.isDeleted == candidate.isDeleted && current.version == candidate.version && current.updatedAt == candidate.updatedAt) {
                    require(current.copy(syncedAt = null) == candidate) { "Divergent Workspace revision" }
                }
            }
            if ((current != null && current.isDeleted != candidate.isDeleted) || (ownerOnly && proof != null)) {
                val snapshot = candidate.toWorkspaceSnapshot().copy(lifecycleResolution = proof)
                mergeWithWorkspaceReview(SnapshotBundle(workspaces = listOf(snapshot)), { SnapshotBundle() }) { plan ->
                    val winner = requireNotNull(plan.workspaces).single().toWorkspaceEntity()
                    if (current == null || winner.version > current.version ||
                        (winner.version == current.version && winner.updatedAt > current.updatedAt)) {
                        workspaceDao().upsert(listOf(winner))
                    }
                }
            } else if (current == null || candidate.version > current.version ||
                (candidate.version == current.version && candidate.updatedAt > current.updatedAt)) {
                workspaceDao().upsert(listOf(candidate))
            }
        }, acceptPreference = { preference ->
            sql.compileStatement("UPDATE temp.incoming_workspace_owners SET used=1 WHERE id=? AND used=0").use { statement ->
                statement.bindString(1, preference.workspaceId)
                require(statement.executeUpdateDelete() == 1) { "Missing owner evidence or duplicate preference" }
            }
            mergeWorkspacePresentationPreferences(listOf(preference))
        })
    } finally {
        sql.execSQL("DROP TABLE temp.incoming_workspace_owners")
    }
}

/** Even a retired dependency needs the full branch when deciding whether to restore its owner. */
internal fun SupportSQLiteDatabase.hasWorkspaceDependencies(id: String): Boolean =
    query("""SELECT EXISTS(
        SELECT 1 FROM hierarchy_placements WHERE targetType='WORKSPACE' AND targetId=?1
        UNION ALL SELECT 1 FROM workspace_bindings WHERE workspaceId=?1
        UNION ALL SELECT 1 FROM workspace_capability_instances WHERE workspaceId=?1
        UNION ALL SELECT 1 FROM workspace_tag_refs WHERE workspaceId=?1
        UNION ALL SELECT 1 FROM workspace_inbox_records WHERE workspaceId=?1
        UNION ALL SELECT 1 FROM workspace_backlog_entries WHERE workspaceId=?1
        UNION ALL SELECT 1 FROM workspace_connections WHERE workspaceId=?1
        UNION ALL SELECT 1 FROM context_execution_logs WHERE workspaceId=?1
        UNION ALL SELECT 1 FROM workspace_direction_entries WHERE workspaceId=?1 OR targetWorkspaceId=?1
        UNION ALL SELECT 1 FROM workspace_problems WHERE workspaceId=?1
    )""", arrayOf(id)).use { rows -> rows.moveToFirst() && rows.getInt(0) != 0 } || hasPlanningOwnerReference(id)
