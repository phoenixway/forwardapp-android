package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.database.AppDatabase
import java.io.File

/** Called inside the same Room transaction as the committed receipt. */
internal suspend fun AppDatabase.applyWorkspaceOwnerBody(file: File) {
    val sql = openHelper.writableDatabase
    check(sql.inTransaction())
    WorkspaceOwnerJournal(sql).window()
    // The connection-local table bounds JVM memory and enforces evidence within this exact body.
    sql.execSQL("CREATE TEMP TABLE incoming_workspace_owners(id TEXT PRIMARY KEY NOT NULL, used INTEGER NOT NULL DEFAULT 0)")
    try {
        readWorkspaceOwnerBody(file, acceptOwner = { candidate ->
            sql.execSQL("INSERT INTO temp.incoming_workspace_owners(id) VALUES (?)", arrayOf(candidate.id))
            val current = workspaceDao().getById(candidate.id)
            if (current != null) {
                require(current.provenance == "STANDALONE" && current.sourceContextId == null) { "Workspace provenance conflict" }
                require(current.isDeleted == candidate.isDeleted) { "Workspace lifecycle requires resolution and dependency evidence" }
                if (current.version == candidate.version && current.updatedAt == candidate.updatedAt) {
                    require(current.copy(syncedAt = null) == candidate) { "Divergent Workspace revision" }
                }
            }
            if (current == null || candidate.version > current.version ||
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
