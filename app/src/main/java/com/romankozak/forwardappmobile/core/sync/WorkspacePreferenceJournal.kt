package com.romankozak.forwardappmobile.core.sync

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import com.google.gson.Gson
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSnapshot
import com.romankozak.forwardappmobile.sync.WifiJournalWindow
import java.io.Writer

/** Reader for the explicitly installed preference capture journal. */
internal class WorkspacePreferenceJournal(private val sql: SupportSQLiteDatabase) {
    fun window(): WifiJournalWindow =
        sql.query("SELECT value, floor, head, lastRemoval FROM capture_generation WHERE singleton = 1").use { row ->
            check(row.moveToFirst()) { "Missing preference capture generation" }
            WifiJournalWindow(row.getString(0), row.getLong(1), row.getLong(2), row.getLong(3))
        }

    fun preferenceOnlyWindow(): WifiJournalWindow {
        val expanded = sql.query("SELECT 1 FROM sqlite_master WHERE type='table' AND name='workspace_changes'")
            .use { it.moveToFirst() }
        check(!expanded) { "Workspace journal requires owner-aware delivery coverage" }
        return window()
    }

    /** Emit at the same committed cut used to choose the manifest's sequence range. */
    fun writeImages(history: WifiJournalWindow, after: Long?, writer: Writer) {
        check(sql.inTransaction())
        require(history == preferenceOnlyWindow()) { "Preference journal changed before freeze" }
        require((after ?: 0L) >= history.lastUnprovenRemoval) { "Preference removal requires deletion evidence" }
        val rows = if (after == null) {
            sql.query("SELECT $columns FROM workspace_presentation_preferences ORDER BY workspaceId")
        } else {
            require(after in history.floor until history.head) { "Incomplete or empty preference journal range" }
            sql.query(
                """SELECT $columns FROM preference_changes
                   WHERE sequence IN (
                       SELECT MAX(sequence) FROM preference_changes
                       WHERE sequence > ? AND sequence <= ? GROUP BY workspaceId
                   ) ORDER BY workspaceId""",
                arrayOf(after, history.head),
            )
        }
        rows.use {
            val json = gson.newJsonWriter(writer)
            json.beginArray()
            while (it.moveToNext()) {
                adapter.write(json, it.preferenceImage())
            }
            json.endArray()
            json.flush()
        }
    }

    companion object {
        val fields = listOf(
            "workspaceId", "defaultViewModeName", "isAttachmentsExpanded", "showCheckboxes",
            "createdAt", "updatedAt", "version",
        )
        private val columns = fields.joinToString()
        private val gson = Gson()
        private val adapter = gson.getAdapter(WorkspacePresentationPreferencesSnapshot::class.java)
    }
}

/** Read columns selected in WorkspacePreferenceJournal.fields order. */
internal fun Cursor.preferenceImage(offset: Int = 0) = WorkspacePresentationPreferencesSnapshot(
    workspaceId = getString(offset),
    defaultViewModeName = if (isNull(offset + 1)) null else getString(offset + 1),
    isAttachmentsExpanded = getInt(offset + 2) != 0,
    showCheckboxes = getInt(offset + 3) != 0,
    createdAt = getLong(offset + 4),
    updatedAt = getLong(offset + 5),
    version = getLong(offset + 6),
)
