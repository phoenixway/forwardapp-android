package com.romankozak.forwardappmobile.core.sync

import androidx.sqlite.db.SupportSQLiteDatabase
import com.google.gson.stream.JsonWriter
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceCapabilityInstanceEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceBindingEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceTagRefEntity
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceDirectionEntrySnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.*
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceInboxRecordSnapshot

/** One immutable list of replicated columns for capture, freeze and strict admission. */
internal enum class WorkspaceDependencyFamily(
    val wire: String, val table: String, val text: Set<String>, val numbers: Set<String>,
    val ownerColumn: String = "workspaceId", val key: String = "id",
    val flags: Set<String> = emptySet(),
) {
    CAPABILITIES("capabilities", "workspace_capability_instances",
        setOf("workspaceId", "capabilityType", "instanceKey", "state", "configuration"),
        setOf("capabilityOrder", "configurationVersion")),
    INBOX("inbox", "workspace_inbox_records", setOf("workspaceId", "capabilityInstanceId", "text"), setOf("recordOrder")),
    TAGS("tags", "workspace_tag_refs", setOf("workspaceId", "normalizedTag"), emptySet(), key = "normalizedTag"),
    BINDINGS("bindings", "workspace_bindings", setOf("workspaceId", "subjectId", "bindingType"),
        setOf("bindingOrder"), flags = setOf("isPrimary")),
    DIRECTIONS("directions", "workspace_direction_entries",
        setOf("workspaceId", "capabilityInstanceId", "orientationId", "targetWorkspaceId", "labelOverride", "provenance"),
        setOf("entryOrder")),
    INBOUND("inboundDirections", "workspace_direction_entries", DIRECTIONS.text, DIRECTIONS.numbers, "targetWorkspaceId"),
    LINKED("linkedAppearances", "hierarchy_placement_linked_appearances",
        setOf("workspaceId", "placementId", "hierarchyId"), emptySet(), key = "placementId"),
    MEMBERSHIPS("memberships", "big_picture_memberships",
        setOf("workspaceId", "placementId", "hierarchyId", "containerId"), emptySet(), key = "placementId"),
    SUBJECTS("subjects", "managed_subjects", setOf("workspaceId", "subjectType", "title", "description",
        "kind", "lifecycle", "lifecycleOrigin", "parentAspectId"), setOf("aspectOrder"), flags = setOf("archived")),
    PLACEMENTS("placements", "hierarchy_placements",
        setOf("targetId", "targetType", "hierarchyId", "placementKind", "parentPlacementId"), setOf("siblingOrder"), "targetId");

    val fields = setOf(key, "isDeleted", "createdAt", "updatedAt", "version") + text + numbers + flags
}

internal typealias DependencyRow = Map<String, Any?>

/** Keep only one bounded Workspace in memory, even when the baseline has many owners. */
internal class WorkspaceDependencyRows(private val local: Boolean = false) {
    private val rows = mutableMapOf<WorkspaceDependencyFamily, MutableList<DependencyRow>>()
    private var remaining = WORKSPACE_RECORD_CHARS
    private var count = 0

    fun add(family: WorkspaceDependencyFamily, row: DependencyRow) {
        remaining -= row.values.sumOf { (it as? String)?.length ?: 0 }
        count++
        if (local) requireWorkspaceCoverage(remaining >= 0 && count <= 2048) { "Workspace dependencies exceed checkpoint budget" }
        require(remaining >= 0 && count <= 2048) { "Workspace dependencies exceed checkpoint budget" }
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
                require(row[type.ownerColumn] == id && row.required<String>(type.key).isNotBlank() && seen.add(row.required(type.key))) {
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
        val tags = family(WorkspaceDependencyFamily.TAGS).map { row ->
            WorkspaceTagRefEntity(id, row.required("normalizedTag"), row.required("createdAt"), row.required("updatedAt"),
                null, row.required("isDeleted"), row.required("version"))
        }
        val bindings = family(WorkspaceDependencyFamily.BINDINGS).map { row ->
            WorkspaceBindingEntity(row.required("id"), id, row.required("subjectId"), row.required("bindingType"),
                row.required("isPrimary"), row.required("bindingOrder"), row.required("createdAt"), row.required("updatedAt"),
                null, row.required("isDeleted"), row.required("version"))
        }
        val inbound = family(WorkspaceDependencyFamily.INBOUND)
        require(inbound.all { it["workspaceId"] != id && it["orientationId"] == null })
        val directions = (family(WorkspaceDependencyFamily.DIRECTIONS) + inbound).map { row ->
            WorkspaceDirectionEntrySnapshot(row.required("id"), row.required("workspaceId"), row.required("capabilityInstanceId"),
                row["orientationId"] as String?, row["targetWorkspaceId"] as String?, row["labelOverride"] as String?,
                row.required("entryOrder"), row.required("provenance"), row.required("createdAt"), row.required("updatedAt"),
                row.required("version"), row.required("isDeleted"))
        }
        require(directions.distinctBy { it.id }.size == directions.size)
        val placements = family(WorkspaceDependencyFamily.PLACEMENTS).map { row ->
            require(row["targetType"] == "WORKSPACE" && row["hierarchyId"] == "GENERAL" &&
                row["placementKind"] in setOf("PRIMARY", "LINK")) {
                "Workspace placement requires full hierarchy exchange"
            }
            HierarchyPlacementSnapshot(row.required("id"), "GENERAL", "WORKSPACE", id, row["parentPlacementId"] as String?, row.required("placementKind"),
                row.required("siblingOrder"), row.required("createdAt"), row.required("updatedAt"), null,
                row.required("isDeleted"), row.required("version"))
        }
        val linked = family(WorkspaceDependencyFamily.LINKED).map { row ->
            HierarchyPlacementLinkedAppearanceSnapshot(row.required("placementId"), row.required("hierarchyId"),
                row.required("createdAt"), row.required("updatedAt"), null, row.required("isDeleted"), row.required("version"))
        }
        val memberships = family(WorkspaceDependencyFamily.MEMBERSHIPS).map { row ->
            BigPictureMembershipSnapshot(row.required("placementId"), row.required("hierarchyId"), row.required("containerId"),
                row.required("createdAt"), row.required("updatedAt"), null, row.required("isDeleted"), row.required("version"))
        }
        return SnapshotBundle(hierarchyPlacementLinkedAppearances = linked,
            bigPicturePresentation = BigPicturePresentationSnapshot(memberships = memberships),
            workspaceCapabilityInstances = capabilities, workspaceInboxRecords = inbox,
            hierarchyPlacements = placements, workspaceTagRefs = tags, workspaceBindings = bindings,
            workspaceDirectionEntries = directions).withWorkspaceSubjects(family(WorkspaceDependencyFamily.SUBJECTS))
    }
}

internal fun SupportSQLiteDatabase.workspaceDependencyRows(id: String): WorkspaceDependencyRows {
    requireRepresentableSubjects(id)
    val result = WorkspaceDependencyRows(local = true)
    for (family in WorkspaceDependencyFamily.entries) {
        val fields = family.fields.toList()
        val predicate = when (family) {
            WorkspaceDependencyFamily.PLACEMENTS -> " AND targetType='WORKSPACE'"
            WorkspaceDependencyFamily.INBOUND -> " AND workspaceId != ?1"
            else -> ""
        }
        val source = when (family) {
            WorkspaceDependencyFamily.SUBJECTS -> WORKSPACE_SUBJECT_SOURCE
            WorkspaceDependencyFamily.LINKED, WorkspaceDependencyFamily.MEMBERSHIPS ->
                """(SELECT m.*, p.targetId AS workspaceId FROM ${family.table} m
                    JOIN hierarchy_placements p ON p.id=m.placementId WHERE p.targetType='WORKSPACE')"""
            else -> family.table
        }
        query("""SELECT ${fields.joinToString()} FROM $source
            WHERE ${family.ownerColumn}=?1$predicate ORDER BY ${family.key}""", arrayOf(id)).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(family, buildMap {
                    fields.forEachIndexed { i, key ->
                        put(key, when {
                            cursor.isNull(i) -> null
                            key == "isDeleted" || key in family.flags -> cursor.getInt(i) != 0
                            key == "id" || key in family.text -> cursor.getString(i)
                            else -> cursor.getLong(i)
                        })
                    }
                })
            }
        }
    }
    requireUnscopedWorkspacePlacements(id)
    return result
}

/** Group provenance has its own coverage contract. */
internal fun SupportSQLiteDatabase.requireUnscopedWorkspacePlacements(id: String) {
    val coupled = query("""SELECT 1 FROM hierarchy_placements p
        WHERE p.hierarchyId='GENERAL' AND p.targetType='WORKSPACE' AND p.targetId=?
        AND EXISTS(SELECT 1 FROM hierarchy_placement_group_scopes g WHERE g.placementId=p.id)
        LIMIT 1""", arrayOf(id)).use { it.moveToFirst() }
    requireWorkspaceCoverage(!coupled) { "Workspace placement requires full hierarchy exchange" }
}
