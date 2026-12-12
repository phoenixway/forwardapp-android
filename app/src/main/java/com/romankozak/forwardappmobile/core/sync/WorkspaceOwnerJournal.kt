package com.romankozak.forwardappmobile.core.sync

import androidx.sqlite.db.SupportSQLiteDatabase
import com.google.gson.Gson
import com.romankozak.forwardappmobile.core.context.ContextId
import com.romankozak.forwardappmobile.core.context.SystemContexts
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.sync.toWorkspaceSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSnapshot
import com.romankozak.forwardappmobile.sync.WifiJournalWindow
import java.io.Writer

private class RecordBudgetWriter(private val output: Writer) : Writer() {
    private var count = 0
    fun nextRecord() { count = 0 }
    override fun write(buffer: CharArray, offset: Int, length: Int) {
        count += length
        requireWorkspaceCoverage(count <= WORKSPACE_RECORD_CHARS) { "Workspace record exceeds write budget" }
        output.write(buffer, offset, length)
    }
    override fun flush() = output.flush()
    override fun close() = output.close()
}

/** Sender-only body for the standalone owner and preference scope. */
internal class WorkspaceOwnerJournal(private val sql: SupportSQLiteDatabase) {
    fun window(): WifiJournalWindow {
        check(sql.hasCaptureTable("workspace_changes") && sql.hasCaptureTable("workspace_dependency_changes") &&
            sql.hasCaptureTable("workspace_subject_changes") && sql.hasCaptureTable("workspace_container_changes")) {
            "Owner capture is missing"
        }
        return WorkspacePreferenceJournal(sql).window()
    }

    suspend fun writeImages(
        history: WifiJournalWindow, after: Long?, writer: Writer,
        checkpoint: com.romankozak.forwardappmobile.database.AppDatabase? = null,
    ) {
        val fullOnIncomplete = checkpoint != null
        check(sql.inTransaction())
        require(history == window())
        require((after ?: 0L) >= history.lastUnprovenRemoval)
        require(after == null || after in history.floor until history.head)

        val range = "sequence > ?1 AND sequence <= ?2"
        val args: Array<Any?> = if (after == null) emptyArray() else arrayOf(after, history.head)
        if (after != null) {
            // The journal has after-images. An owner outside this scope could have left it.
            requireWorkspaceCoverage(!sql.query("SELECT 1 FROM workspace_changes WHERE $range AND provenance != 'STANDALONE' LIMIT 1", args)
                .use { it.moveToFirst() }) { "Changed Workspace requires provenance-aware exchange" }
        }
        val changedPrefs = "SELECT workspaceId FROM preference_changes WHERE $range"
        val changedDependencies = "SELECT workspaceId FROM workspace_dependency_changes WHERE $range"
        val changedSubjects = "SELECT subjectId FROM workspace_subject_changes WHERE $range"
        val ownerFilter = if (after == null) "" else """
            AND id IN (SELECT id FROM workspace_changes WHERE $range UNION $changedPrefs UNION $changedDependencies
                UNION SELECT workspaceId FROM workspace_bindings WHERE subjectId IN ($changedSubjects)
                UNION SELECT workspaceId FROM workspace_direction_entries WHERE orientationId IN ($changedSubjects))"""
        // In recoverable mode a changed dependency of a non-standalone owner cannot be
        // filtered away and acknowledged as an empty delta.
        val scope = if (fullOnIncomplete) "1=1" else "provenance = 'STANDALONE'"
        if (fullOnIncomplete) sql.requireRepresentableAnchors(ownerFilter, args)
        val resolutions = readWorkspaceResolutions(sql)
        val presentationBudget = WorkspacePresentationBudget()
        val budget = RecordBudgetWriter(writer)
        val json = gson.newJsonWriter(budget)
        json.beginObject()
        json.name("workspaces").beginArray()
        sql.query("""SELECT id, nameOverride, descriptionOverride, roleCode, createdAt, updatedAt,
            isDeleted, version, provenance, sourceContextId FROM workspaces
            WHERE $scope $ownerFilter ORDER BY id""", args).use { rows ->
            while (rows.moveToNext()) {
                requireWorkspaceCoverage(rows.getString(8) == "STANDALONE") { "External Workspace dependency" }
                val id = rows.getString(0)
                require(id.isNotBlank() && !SystemContexts.isSystem(ContextId(id)) && rows.isNull(9)) {
                    "Invalid standalone Workspace identity"
                }
                val owner = WorkspaceEntity(id, rows.getString(1), rows.getString(2), rows.getString(3),
                    rows.getLong(4), rows.getLong(5), null, rows.getInt(6) != 0, rows.getLong(7),
                    rows.getString(8), null)
                budget.nextRecord()
                val dependencies = sql.workspaceDependencyRows(id)
                val branch = dependencies.snapshot(id)
                branch.validateWorkspaceDependencies(owner)
                presentationBudget.include(branch)
                val complete = !sql.hasExternalWorkspaceDependencies(id)
                if (fullOnIncomplete) requireWorkspaceCoverage(complete) { "Incomplete Workspace branch" }
                val snapshot = owner.toWorkspaceSnapshot().copy(lifecycleResolution = resolutions[id]?.takeIf { complete })
                json.beginObject()
                for ((key, value) in ownerAdapter.toJsonTree(snapshot).asJsonObject.entrySet()) {
                    if (!value.isJsonNull) gson.toJson(value, json.name(key))
                }
                json.name("lifecycleComplete").value(complete)
                json.name("lifecycleBlocked").value(sql.workspaceDeletionBlocked(id))
                dependencies.write(json)
                json.endObject()
            }
        }
        budget.nextRecord()
        json.endArray()
        json.name("workspacePresentationPreferences").beginArray()
        val prefFilter = if (after == null) "" else " AND p.workspaceId IN ($changedPrefs)"
        val fields = WorkspacePreferenceJournal.fields.joinToString { "p.$it" }
        sql.query("""SELECT $fields, w.provenance FROM workspace_presentation_preferences p
            LEFT JOIN workspaces w ON w.id = p.workspaceId
            WHERE (w.provenance = 'STANDALONE' OR w.id IS NULL) $prefFilter ORDER BY p.workspaceId""", args).use { rows ->
            while (rows.moveToNext()) {
                check(!rows.isNull(WorkspacePreferenceJournal.fields.size)) { "Preference has no Workspace owner" }
                budget.nextRecord()
                preferenceAdapter.write(json, rows.preferenceImage())
            }
        }
        budget.nextRecord()
        json.endArray()
        budget.nextRecord()
        sql.writeContainerChanges(json, args)
        checkpoint?.writeDayTextChanges(requireNotNull(after), json, budget::nextRecord)
        json.endObject()
        json.flush()
    }

    companion object {
        const val COVERAGE = 7
        private val gson = Gson()
        private val ownerAdapter = gson.getAdapter(WorkspaceSnapshot::class.java)
        private val preferenceAdapter = gson.getAdapter(WorkspacePresentationPreferencesSnapshot::class.java)
    }
}
