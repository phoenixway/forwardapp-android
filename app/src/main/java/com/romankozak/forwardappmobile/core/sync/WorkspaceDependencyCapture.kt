package com.romankozak.forwardappmobile.core.sync

import androidx.sqlite.db.SupportSQLiteDatabase

/** Only installed for the explicit checkpoint route. Earlier epochs must rebaseline. */
internal fun SupportSQLiteDatabase.installWorkspaceDependencyCapture() {
    check(inTransaction())
    if (!hasCaptureTable("workspace_changes") || hasCaptureTable("workspace_container_changes")) return
    if (hasCaptureTable("workspace_subject_changes")) return installWorkspaceHierarchyCapture()
    val upgrading = hasCaptureTable("workspace_dependency_changes")
    execSQL("""CREATE TABLE IF NOT EXISTS workspace_dependency_changes(
        sequence INTEGER PRIMARY KEY, workspaceId TEXT NOT NULL)""")
    execSQL("""CREATE TRIGGER IF NOT EXISTS prune_workspace_dependency_capture AFTER UPDATE OF floor ON capture_generation
        WHEN NEW.floor > OLD.floor BEGIN
            DELETE FROM workspace_dependency_changes WHERE sequence <= NEW.floor;
        END""")
    for (family in WorkspaceDependencyFamily.entries) {
        if (family in setOf(WorkspaceDependencyFamily.SUBJECTS, WorkspaceDependencyFamily.INBOUND,
                WorkspaceDependencyFamily.LINKED, WorkspaceDependencyFamily.MEMBERSHIPS)) continue
        if (upgrading && family in setOf(WorkspaceDependencyFamily.CAPABILITIES, WorkspaceDependencyFamily.INBOX,
                WorkspaceDependencyFamily.PLACEMENTS)) continue
        val changed = family.fields.joinToString(" OR ") { "NEW.$it IS NOT OLD.$it" }
        val key = family.ownerColumn
        val placement = family == WorkspaceDependencyFamily.PLACEMENTS
        for (operation in listOf("INSERT", "UPDATE", "DELETE")) {
            val row = if (operation == "DELETE") "OLD" else "NEW"
            val filter = when {
                !placement -> ""
                operation == "UPDATE" -> " AND (NEW.targetType='WORKSPACE' OR OLD.targetType='WORKSPACE')"
                else -> " AND $row.targetType='WORKSPACE'"
            }
            val guard = if (operation == "UPDATE") " AND ($changed)" else ""
            val identity = "OLD.${family.key} IS NOT NEW.${family.key} OR OLD.$key IS NOT NEW.$key" +
                if (placement) " OR OLD.targetType IS NOT NEW.targetType" else ""
            val removal = when (operation) {
                "DELETE" -> ", lastRemoval=head+1"
                "UPDATE" -> ", lastRemoval=CASE WHEN $identity THEN head+1 ELSE lastRemoval END"
                else -> ""
            }
            // The bounded journal needs only the owner key. Freeze re-reads its branch in this generation.
            execSQL("""CREATE TRIGGER capture_${family.table}_$operation AFTER $operation ON ${family.table}
                WHEN EXISTS (SELECT 1 FROM capture_generation)$filter$guard BEGIN
                    UPDATE capture_generation SET head=head+1,
                        floor=CASE WHEN length(CAST($row.$key AS BLOB))>4096 THEN head+1
                                   ELSE MAX(floor,head+1-256) END $removal;
                    INSERT INTO workspace_dependency_changes(sequence,workspaceId)
                        SELECT head,$row.$key FROM capture_generation WHERE head>floor;
                END""")
        }
    }
    installWorkspaceSubjectCapture()
    installWorkspaceHierarchyCapture()
}

internal fun SupportSQLiteDatabase.hasCaptureTable(name: String) =
    query("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?", arrayOf(name)).use { it.moveToFirst() }
