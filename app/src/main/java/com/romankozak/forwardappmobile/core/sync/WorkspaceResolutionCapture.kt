package com.romankozak.forwardappmobile.core.sync

import androidx.sqlite.db.SupportSQLiteDatabase

internal fun SupportSQLiteDatabase.ensureWorkspaceResolutions() {
    execSQL("""CREATE TABLE IF NOT EXISTS workspace_resolutions(
        id TEXT PRIMARY KEY NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
        revision INTEGER NOT NULL, deleted INTEGER NOT NULL, proof TEXT NOT NULL)""")
}

// Only the proof matching the exported owner revision is visible to peers.
// A repeated proof must not make the two directions wake each other forever.
internal fun SupportSQLiteDatabase.installWorkspaceResolutionCapture() {
    check(inTransaction())
    ensureWorkspaceResolutions()
    fun active(row: String) = """w.id=$row.id AND w.provenance='STANDALONE'
        AND w.version=$row.revision AND w.isDeleted=$row.deleted"""
    fun proof(row: String) = "(SELECT $row.proof FROM workspaces w WHERE ${active(row)})"

    for (op in listOf("INSERT", "UPDATE", "DELETE")) {
        val before = if (op == "INSERT") "NULL" else proof("OLD")
        val after = if (op == "DELETE") "NULL" else proof("NEW")
        val moved = if (op == "UPDATE") "OLD.id IS NOT NEW.id" else "0"
        val id = if (op == "DELETE") "OLD.id" else "NEW.id"
        // Absence is not a remote revocation. Losing an active proof needs
        // deletion evidence, while stale rows never affect the transport.
        execSQL("""CREATE TRIGGER IF NOT EXISTS capture_resolution_$op AFTER $op ON workspace_resolutions
            WHEN EXISTS(SELECT 1 FROM capture_generation) AND
                ($before IS NOT $after OR ($moved AND $before IS NOT NULL)) BEGIN
                UPDATE capture_generation SET head=head+1,
                    floor=CASE WHEN length(CAST($id AS BLOB))>4096 THEN head+1 ELSE MAX(floor,head+1-256) END,
                    lastRemoval=CASE WHEN $before IS NOT NULL AND ($after IS NULL OR $moved)
                        THEN head+1 ELSE lastRemoval END;
                INSERT INTO workspace_dependency_changes(sequence,workspaceId)
                    SELECT head,$id FROM capture_generation WHERE head>floor;
            END""")
    }
}
