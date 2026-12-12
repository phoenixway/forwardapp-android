package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.sync.WifiJournalWindow
import androidx.sqlite.db.SupportSQLiteDatabase
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSnapshot

internal data class PreferenceCaptureEntry(
    val sequence: Long,
    val removed: Boolean,
    val image: WorkspacePresentationPreferencesSnapshot,
)

internal class WorkspacePreferenceCapture(private val sql: SupportSQLiteDatabase) {
    private val fields = WorkspacePreferenceJournal.fields
    private val journal = WorkspacePreferenceJournal(sql)
    private val capture = WorkspacePreferenceCaptureStore(sql)

    fun install(generation: String, maxEntries: Int = 256, maxTextBytes: Int = 4096) =
        capture.install(generation, maxEntries, maxTextBytes)

    fun suspendForReplacement() = capture.suspendForReplacement()

    fun beginGeneration(value: String) = capture.beginGeneration(value)

    fun window(): WifiJournalWindow = journal.window()

    fun generation(): String = window().generation

    fun highWater(): Long = window().head

    /** Recheck the frozen window in the same Room transaction that reads the outgoing rows. */
    fun delta(history: WifiJournalWindow, after: Long): List<PreferenceCaptureEntry> {
        check(sql.inTransaction())
        require(history == window())
        require(after in history.floor..history.head && after >= history.lastUnprovenRemoval)
        return entries(history.head, after)
    }

    fun entries(through: Long = highWater(), after: Long = 0): List<PreferenceCaptureEntry> =
        sql.query("SELECT sequence, removed, ${fields.joinToString()} FROM preference_changes WHERE sequence > ? AND sequence <= ? ORDER BY sequence", arrayOf(after, through)).use { rows ->
            buildList {
                while (rows.moveToNext()) {
                    add(PreferenceCaptureEntry(rows.getLong(0), rows.getInt(1) != 0, rows.preferenceImage(offset = 2)))
                }
            }
        }
}
