package com.romankozak.forwardappmobile.core.sync

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.romankozak.forwardappmobile.core.context.ContextId
import com.romankozak.forwardappmobile.core.context.SystemContexts
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSnapshot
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

private val strings = setOf("lifecycleResolution", "id", "nameOverride", "descriptionOverride", "roleCode", "provenance",
    "sourceContextId", "parentWorkspaceId", "workspaceId", "defaultViewModeName")
private val numbers = setOf("createdAt", "updatedAt", "version", "workspaceOrder", "syncedAt")
private val ownerFields = setOf("lifecycleResolution", "ownerOnly", "id", "nameOverride", "descriptionOverride", "roleCode", "createdAt", "updatedAt",
    "version", "provenance", "isDeleted", "workspaceOrder", "sourceContextId", "parentWorkspaceId", "syncedAt")
private val preferenceFields = WorkspacePreferenceJournal.fields.toSet()

private fun JsonReader.row(allowed: Set<String>): Map<String, Any?> {
    beginObject()
    val values = mutableMapOf<String, Any?>()
    while (hasNext()) {
        val name = nextName()
        require(name in allowed && name !in values) { "Unexpected or duplicate Workspace field" }
        val token = peek()
        values[name] = when {
            token == JsonToken.NULL -> { nextNull(); null }
            name in strings && token == JsonToken.STRING -> nextString()
            name in numbers && token == JsonToken.NUMBER -> nextString().toLong()
            name !in numbers && name !in strings && token == JsonToken.BOOLEAN -> nextBoolean()
            else -> throw IllegalArgumentException("Invalid Workspace field type")
        }
    }
    endObject()
    return values
}

private inline fun <reified T> Map<String, Any?>.required(name: String): T =
    requireNotNull(get(name) as? T) { "Missing required field $name" }

internal suspend fun readWorkspaceOwnerBody(
    file: File,
    acceptOwner: suspend (WorkspaceEntity, Boolean, String?) -> Unit,
    acceptPreference: suspend (WorkspacePresentationPreferencesSnapshot) -> Unit,
) {
    RowReader(InputStreamReader(file.inputStream(), Charsets.UTF_8.newDecoder())).use { source ->
        val json = JsonReader(source).apply { strictness = Strictness.STRICT }
        json.beginObject()
        require(json.nextName() == "workspaces")
        json.beginArray()
        while (json.hasNext()) {
            source.nextRow()
            val row = json.row(ownerFields)
            val id = row.required<String>("id")
            require(id.isNotBlank() && !SystemContexts.isSystem(ContextId(id)))
            require(row["provenance"] == "STANDALONE" && row["sourceContextId"] == null)
            require(row["parentWorkspaceId"] == null && row.required<Long>("workspaceOrder") == 0L && row["syncedAt"] == null)
            acceptOwner(WorkspaceEntity(id, row["nameOverride"] as String?, row["descriptionOverride"] as String?,
                row["roleCode"] as String?, row.required("createdAt"), row.required("updatedAt"), null,
                row.required("isDeleted"), row.required("version"), "STANDALONE", null),
                row.required("ownerOnly"), row["lifecycleResolution"] as String?)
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
        json.endObject()
        require(json.peek() == JsonToken.END_DOCUMENT)
    }
}
