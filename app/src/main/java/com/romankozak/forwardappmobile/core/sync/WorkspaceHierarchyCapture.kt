package com.romankozak.forwardappmobile.core.sync

import androidx.sqlite.db.SupportSQLiteDatabase
import com.google.gson.stream.JsonWriter

internal val containerFields = setOf("id", "hierarchyId", "title", "anchorPlacementId", "parentContainerId",
    "siblingOrder", "createdAt", "updatedAt", "isDeleted", "version")

/** Container identity is independent of any one occurrence. Membership follows its exact placement. */
internal fun SupportSQLiteDatabase.installWorkspaceHierarchyCapture() {
    execSQL("CREATE TABLE workspace_container_changes(sequence INTEGER PRIMARY KEY, containerId TEXT NOT NULL)")
    execSQL("""CREATE TRIGGER prune_workspace_container_capture AFTER UPDATE OF floor ON capture_generation
        WHEN NEW.floor > OLD.floor BEGIN
            DELETE FROM workspace_container_changes WHERE sequence <= NEW.floor;
        END""")
    captureHierarchyTable("big_picture_containers", containerFields, container = true)
    for (family in listOf(WorkspaceDependencyFamily.LINKED, WorkspaceDependencyFamily.MEMBERSHIPS)) {
        captureHierarchyTable(family.table, family.fields - "workspaceId", container = false)
    }
}

private fun SupportSQLiteDatabase.captureHierarchyTable(table: String, fields: Set<String>, container: Boolean) {
    val changed = fields.joinToString(" OR ") { "NEW.$it IS NOT OLD.$it" }
    val journal = if (container) "workspace_container_changes" else "workspace_dependency_changes"
    val id = if (container) "id" else "placementId"
    for (operation in listOf("INSERT", "UPDATE", "DELETE")) {
        val row = if (operation == "DELETE") "OLD" else "NEW"
        val key = if (container) "$row.id" else
            "(SELECT targetId FROM hierarchy_placements WHERE id=$row.placementId AND targetType='WORKSPACE')"
        val guard = if (operation == "UPDATE") " AND ($changed)" else ""
        val removal = when (operation) {
            "DELETE" -> ", lastRemoval=head+1"
            "UPDATE" -> ", lastRemoval=CASE WHEN OLD.$id IS NOT NEW.$id THEN head+1 ELSE lastRemoval END"
            else -> ""
        }
        val oldKey = if (!container && operation == "UPDATE")
            " OR EXISTS(SELECT 1 FROM hierarchy_placements WHERE id=OLD.placementId AND targetType='WORKSPACE')" else ""
        execSQL("""CREATE TRIGGER capture_h1_${table}_$operation AFTER $operation ON $table
            WHEN EXISTS(SELECT 1 FROM capture_generation)$guard AND ($key IS NOT NULL$oldKey) BEGIN
                UPDATE capture_generation SET head=head+1,
                    floor=CASE WHEN $key IS NULL OR length(CAST($key AS BLOB))>4096 THEN head+1
                               ELSE MAX(floor,head+1-256) END $removal;
                INSERT INTO $journal SELECT head,$key FROM capture_generation WHERE head>floor;
            END""")
    }
}

internal fun SupportSQLiteDatabase.writeContainerChanges(json: JsonWriter, args: Array<Any?>) {
    val filter = if (args.isEmpty()) "" else
        "WHERE id IN (SELECT containerId FROM workspace_container_changes WHERE sequence > ?1 AND sequence <= ?2)"
    json.name("containers").beginArray()
    query("SELECT ${containerFields.joinToString()} FROM big_picture_containers $filter ORDER BY id", args).use { rows ->
        requireWorkspaceCoverage(rows.count <= 2048) { "Container checkpoint exceeds row budget" }
        while (rows.moveToNext()) {
            json.beginObject()
            containerFields.forEachIndexed { index, field ->
                if (!rows.isNull(index)) {
                    json.name(field)
                    when (field) {
                        "isDeleted" -> json.value(rows.getInt(index) != 0)
                        "siblingOrder", "createdAt", "updatedAt", "version" -> json.value(rows.getLong(index))
                        else -> json.value(rows.getString(index))
                    }
                }
            }
            json.endObject()
        }
    }
    json.endArray()
}

/** Match WorkspaceLifecycleBranch.blocked, including typed children outside the Workspace packet. */
internal const val BLOCKING_PLACEMENTS = """SELECT p.targetId FROM hierarchy_placements p
    WHERE p.targetType='WORKSPACE' AND (
        EXISTS(SELECT 1 FROM hierarchy_placements c WHERE c.parentPlacementId=p.id AND c.isDeleted=0
            AND (c.targetType!='WORKSPACE' OR c.targetId!=p.targetId))
        OR EXISTS(SELECT 1 FROM big_picture_containers b WHERE b.anchorPlacementId=p.id AND b.isDeleted=0))"""

internal fun SupportSQLiteDatabase.workspaceDeletionBlocked(id: String): Boolean =
    query("$BLOCKING_PLACEMENTS AND p.targetId=? LIMIT 1", arrayOf(id)).use { it.moveToFirst() }
