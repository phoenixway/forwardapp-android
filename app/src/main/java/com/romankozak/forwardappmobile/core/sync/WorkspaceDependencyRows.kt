package com.romankozak.forwardappmobile.core.sync

import androidx.sqlite.db.SupportSQLiteDatabase
import com.google.gson.stream.JsonWriter
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceCapabilityInstanceEntity
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.HierarchyPlacementSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceInboxRecordSnapshot

/** One immutable list of replicated columns for capture, freeze and strict admission. */
internal enum class WorkspaceDependencyFamily(
    val wire: String, val table: String, val text: Set<String>, val numbers: Set<String>,
    val ownerColumn: String = "workspaceId",
) {
    CAPABILITIES("capabilities", "workspace_capability_instances",
        setOf("workspaceId", "capabilityType", "instanceKey", "state", "configuration"),
        setOf("capabilityOrder", "configurationVersion")),
    INBOX("inbox", "workspace_inbox_records", setOf("workspaceId", "capabilityInstanceId", "text"), setOf("recordOrder")),
    PLACEMENTS("placements", "hierarchy_placements",
        setOf("targetId", "targetType", "hierarchyId", "placementKind", "parentPlacementId"), setOf("siblingOrder"), "targetId");

    val fields = setOf("id", "isDeleted", "createdAt", "updatedAt", "version") + text + numbers
}

internal typealias DependencyRow = Map<String, Any?>

/** Keep only one bounded Workspace in memory, even when the baseline has many owners. */
internal class WorkspaceDependencyRows {
    private val rows = mutableMapOf<WorkspaceDependencyFamily, MutableList<DependencyRow>>()
    private var remaining = WORKSPACE_RECORD_CHARS
    private var count = 0

    fun add(family: WorkspaceDependencyFamily, row: DependencyRow) {
        remaining -= row.values.sumOf { (it as? String)?.length ?: 0 }
        require(remaining >= 0 && ++count <= 2048) { "Workspace dependencies exceed checkpoint budget" }
        rows.getOrPut(family) { mutableListOf() }.add(row)
    }

    fun write(json: JsonWriter) {
        for (family in WorkspaceDependencyFamily.entries) {
            json.name(family.wire).beginArray()
            for (row in rows[family].orEmpty()) {
                json.beginObject()
                for ((key, value) in row) {
                    if (value == null) continue
                    json.name(key)
                    when (value) {
                        is String -> json.value(value)
                        is Long -> json.value(value)
                        is Boolean -> json.value(value)
                        else -> error("Unsupported dependency field")
                    }
                }
                json.endObject()
            }
            json.endArray()
        }
    }

    fun snapshot(id: String): SnapshotBundle {
        fun family(type: WorkspaceDependencyFamily): List<DependencyRow> {
            val records = rows[type].orEmpty()
            val seen = hashSetOf<String>()
            for (row in records) {
                require(row[type.ownerColumn] == id && row.required<String>("id").isNotBlank() && seen.add(row.required("id"))) {
                    "Duplicate or misdirected Workspace dependency"
                }
                require(row.required<Long>("version") >= 0)
            }
            return records
        }
        val capabilities = family(WorkspaceDependencyFamily.CAPABILITIES).map { row ->
            val schema = row.required<Long>("configurationVersion")
            require(schema in 0..Int.MAX_VALUE.toLong())
            WorkspaceCapabilityInstanceEntity(row.required("id"), id, row.required("capabilityType"),
                row.required("instanceKey"), row.required("capabilityOrder"), row.required("state"), schema.toInt(),
                row.required("configuration"), row.required("createdAt"), row.required("updatedAt"), null,
                row.required("isDeleted"), row.required("version"))
        }
        val inbox = family(WorkspaceDependencyFamily.INBOX).map { row ->
            WorkspaceInboxRecordSnapshot(row.required("id"), id, row.required("capabilityInstanceId"),
                row.required("text"), row.required("recordOrder"), row.required("createdAt"), row.required("updatedAt"),
                row.required("version"), row.required("isDeleted"))
        }
        val placements = family(WorkspaceDependencyFamily.PLACEMENTS).map { row ->
            require(row["targetType"] == "WORKSPACE" && row["hierarchyId"] == "GENERAL" &&
                row["placementKind"] == "PRIMARY" && row["parentPlacementId"] == null) {
                "Workspace placement requires full hierarchy exchange"
            }
            HierarchyPlacementSnapshot(row.required("id"), "GENERAL", "WORKSPACE", id, null, "PRIMARY",
                row.required("siblingOrder"), row.required("createdAt"), row.required("updatedAt"), null,
                row.required("isDeleted"), row.required("version"))
        }
        return SnapshotBundle(workspaceCapabilityInstances = capabilities, workspaceInboxRecords = inbox, hierarchyPlacements = placements)
    }
}

internal fun SupportSQLiteDatabase.workspaceDependencyRows(id: String): WorkspaceDependencyRows {
    val result = WorkspaceDependencyRows()
    for (family in WorkspaceDependencyFamily.entries) {
        val fields = family.fields.toList()
        val predicate = if (family == WorkspaceDependencyFamily.PLACEMENTS) " AND targetType='WORKSPACE'" else ""
        query("""SELECT ${fields.joinToString()} FROM ${family.table}
            WHERE ${family.ownerColumn}=?$predicate ORDER BY id""", arrayOf(id)).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(family, buildMap {
                    fields.forEachIndexed { i, key ->
                        put(key, when {
                            cursor.isNull(i) -> null
                            key == "isDeleted" -> cursor.getInt(i) != 0
                            key == "id" || key in family.text -> cursor.getString(i)
                            else -> cursor.getLong(i)
                        })
                    }
                })
            }
        }
    }
    requireIndependentWorkspaceRoots(id)
    return result
}

/** A null placement parent also represents an occurrence inside a Big Picture container. */
internal fun SupportSQLiteDatabase.requireIndependentWorkspaceRoots(id: String) {
    val coupled = query("""SELECT 1 FROM hierarchy_placements p
        WHERE p.hierarchyId='GENERAL' AND p.targetType='WORKSPACE' AND p.targetId=?
        AND (EXISTS(SELECT 1 FROM big_picture_memberships m WHERE m.placementId=p.id)
          OR EXISTS(SELECT 1 FROM hierarchy_placement_linked_appearances l WHERE l.placementId=p.id)
          OR EXISTS(SELECT 1 FROM hierarchy_placement_group_scopes g WHERE g.placementId=p.id))
        LIMIT 1""", arrayOf(id)).use { it.moveToFirst() }
    require(!coupled) { "Workspace placement requires full hierarchy exchange" }
}
