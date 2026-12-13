package com.romankozak.forwardappmobile.core.sync

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.romankozak.forwardappmobile.core.context.ContextId
import com.romankozak.forwardappmobile.core.context.SystemContexts
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import java.io.File
import java.io.InputStreamReader
import java.io.Reader

internal const val WORKSPACE_RECORD_CHARS = 1024 * 1024

/** Limits even an individual malformed JSON token before Gson can allocate the entire spool. */
private class RowReader(private val source: Reader) : Reader() {
    private var remaining = WORKSPACE_RECORD_CHARS + 2048
    // Gson reads ahead into a 1024-character buffer. Allow framing and the next refill.
    fun nextRow() { remaining = WORKSPACE_RECORD_CHARS + 2048 }

    override fun read(buffer: CharArray, offset: Int, length: Int): Int {
        require(remaining > 0) { "Workspace record exceeds read budget" }
        val count = source.read(buffer, offset, minOf(length, remaining))
        if (count > 0) remaining -= count
        return count
    }

    override fun close() = source.close()
}

private val strings = setOf("commitmentStatus", "endpoints", "creation", "carrySource", "detachedTo", "detachedFrom", "image", "date", "zone", "priorities", "series", "intent", "assignments", "previous", "result", "family", "notes", "hierarchyId", "title", "anchorPlacementId", "parentContainerId", "lifecycleResolution", "id", "nameOverride", "descriptionOverride", "roleCode", "provenance",
    "sourceContextId", "parentWorkspaceId", "workspaceId", "defaultViewModeName")
private val numbers = setOf("commitmentOrder", "siblingOrder", "createdAt", "updatedAt", "version", "workspaceOrder", "syncedAt")
private val ownerFields = setOf("lifecycleBlocked", "lifecycleResolution", "lifecycleComplete", "id", "nameOverride", "descriptionOverride", "roleCode", "createdAt", "updatedAt",
    "version", "provenance", "isDeleted", "workspaceOrder", "sourceContextId", "parentWorkspaceId", "syncedAt")
private val preferenceFields = WorkspacePreferenceJournal.fields.toSet()

private fun JsonReader.row(
    allowed: Set<String>, dependencies: WorkspaceDependencyRows? = null, family: WorkspaceDependencyFamily? = null,
): Map<String, Any?> {
    beginObject()
    val values = mutableMapOf<String, Any?>()
    val arrays = if (dependencies == null) null else WorkspaceDependencyFamily.entries.associateBy { it.wire }.toMutableMap()
    while (hasNext()) {
        val name = nextName()
        val child = arrays?.remove(name)
        if (child != null) {
            beginArray()
            while (hasNext()) requireNotNull(dependencies).add(child, row(child.fields, family = child))
            endArray()
            continue
        }
        require(name in allowed && name !in values) { "Unexpected or duplicate Workspace field" }
        val token = peek()
        val text = name in strings || family?.text?.contains(name) == true
        val number = name in numbers || family?.numbers?.contains(name) == true
        values[name] = when {
            name == "previous" || name == "planningPrevious" -> readDayPredecessors()
            token == JsonToken.NULL -> { nextNull(); null }
            text && token == JsonToken.STRING -> nextString()
            number && token == JsonToken.NUMBER -> nextString().toLong()
            !number && !text && token == JsonToken.BOOLEAN -> nextBoolean()
            else -> throw IllegalArgumentException("Invalid Workspace field type")
        }
    }
    endObject()
    require(arrays.isNullOrEmpty()) { "Incomplete Workspace dependency arrays" }
    return values
}

internal inline fun <reified T> Map<String, Any?>.required(name: String): T =
    requireNotNull(get(name) as? T) { "Missing required field $name" }

internal suspend fun readWorkspaceOwnerBody(
    file: File,
    acceptContainer: (DependencyRow) -> Unit,
    acceptDay: DayEditAdmission?,
    acceptOwner: suspend (WorkspaceEntity, Boolean, Boolean, String?, SnapshotBundle) -> Unit,
    acceptPreference: suspend (WorkspacePresentationPreferencesSnapshot) -> Unit,
) {
    RowReader(InputStreamReader(file.inputStream(), Charsets.UTF_8.newDecoder())).use { source ->
        val json = JsonReader(source).apply { strictness = Strictness.STRICT }
        json.beginObject()
        require(json.nextName() == "workspaces")
        json.beginArray()
        while (json.hasNext()) {
            source.nextRow()
            val dependencies = WorkspaceDependencyRows()
            val row = json.row(ownerFields, dependencies)
            val id = row.required<String>("id")
            require(id.isNotBlank() && !SystemContexts.isSystem(ContextId(id)))
            require(row["provenance"] == "STANDALONE" && row["sourceContextId"] == null)
            require(row["parentWorkspaceId"] == null && row.required<Long>("workspaceOrder") == 0L && row["syncedAt"] == null)
            acceptOwner(WorkspaceEntity(id, row["nameOverride"] as String?, row["descriptionOverride"] as String?,
                row["roleCode"] as String?, row.required("createdAt"), row.required("updatedAt"), null,
                row.required("isDeleted"), row.required("version"), "STANDALONE", null),
                row.required("lifecycleComplete"), row.required("lifecycleBlocked"), row["lifecycleResolution"] as String?, dependencies.snapshot(id))
        }
        json.endArray()
        require(json.nextName() == "workspacePresentationPreferences")
        json.beginArray()
        while (json.hasNext()) {
            source.nextRow()
            val row = json.row(preferenceFields)
            acceptPreference(WorkspacePresentationPreferencesSnapshot(row.required("workspaceId"),
                row["defaultViewModeName"] as String?, row.required("isAttachmentsExpanded"), row.required("showCheckboxes"),
                row.required("createdAt"), row.required("updatedAt"), row.required("version")))
        }
        json.endArray()
        source.nextRow()
        require(json.nextName() == "containers")
        json.beginArray()
        while (json.hasNext()) acceptContainer(json.row(containerFields))
        json.endArray()
        if (acceptDay != null) {
            require(json.nextName() == "dayEdits")
            json.beginArray()
            while (json.hasNext()) {
                source.nextRow()
                acceptDay.accept(json.row(dayTextFields + assignmentFields + initialDayFields + checkpointFields + "commitmentOrder" + "commitmentStatus" + "planningPrevious" + "detachedFrom" + "detachedTo" + "carrySource" + "creation"))
            }
            json.endArray()
        }
        json.endObject()
        require(json.peek() == JsonToken.END_DOCUMENT)
    }
}
