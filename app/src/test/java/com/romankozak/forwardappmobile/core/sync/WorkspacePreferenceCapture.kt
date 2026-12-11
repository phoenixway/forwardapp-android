package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.sync.WifiJournalWindow
import androidx.sqlite.db.SupportSQLiteDatabase
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSnapshot

/** Disposable Room experiment. A delete carries its before-image for local accounting. */
internal class WorkspacePreferenceCapture(private val sql: SupportSQLiteDatabase) {
    data class Entry(val sequence: Long, val removed: Boolean, val image: WorkspacePresentationPreferencesSnapshot)

    private val fields = listOf(
        "workspaceId", "defaultViewModeName", "isAttachmentsExpanded", "showCheckboxes",
        "createdAt", "updatedAt", "version",
    )

    fun install(generation: String, maxEntries: Int = 256, maxTextBytes: Int = 4096) {
        check(sql.inTransaction())
        require(maxEntries > 0 && maxTextBytes > 0)
        sql.execSQL(
            """CREATE TABLE capture_generation (
                singleton INTEGER PRIMARY KEY CHECK(singleton = 1), value TEXT NOT NULL,
                head INTEGER NOT NULL DEFAULT 0, floor INTEGER NOT NULL DEFAULT 0, lastRemoval INTEGER NOT NULL DEFAULT 0
            )""",
        )
        sql.execSQL(
            """CREATE TABLE preference_changes (
                sequence INTEGER PRIMARY KEY, removed INTEGER NOT NULL,
                workspaceId TEXT NOT NULL, defaultViewModeName TEXT, isAttachmentsExpanded INTEGER NOT NULL,
                showCheckboxes INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, version INTEGER NOT NULL
            )""",
        )
        trigger("INSERT", "NEW", maxEntries, maxTextBytes)
        val changed = fields.joinToString(" OR ") { "NEW.$it IS NOT OLD.$it" }
        trigger("UPDATE", "NEW", maxEntries, maxTextBytes, " AND ($changed)")
        trigger("DELETE", "OLD", maxEntries, maxTextBytes)
        beginGeneration(generation)
    }

    private fun trigger(operation: String, row: String, maxEntries: Int, maxTextBytes: Int, guard: String = "") {
        val columns = fields.joinToString()
        val values = fields.joinToString { "$row.$it" }
        val removed = if (operation == "DELETE") 1 else 0
        val bytes = "length(CAST($row.workspaceId AS BLOB)) + COALESCE(length(CAST($row.defaultViewModeName AS BLOB)), 0)"
        val removal = if (operation == "DELETE") ", lastRemoval = head + 1" else ""
        sql.execSQL(
            """CREATE TRIGGER preference_capture_$operation AFTER $operation ON workspace_presentation_preferences
                WHEN EXISTS (SELECT 1 FROM capture_generation)$guard
                BEGIN
                    UPDATE capture_generation SET head = head + 1,
                        floor = CASE WHEN ($bytes) > $maxTextBytes THEN head + 1
                                     ELSE MAX(floor, head + 1 - $maxEntries) END $removal;
                    DELETE FROM preference_changes WHERE sequence <= (SELECT floor FROM capture_generation);
                    INSERT INTO preference_changes (sequence, removed, $columns)
                        SELECT head, $removed, $values FROM capture_generation WHERE head > floor;
                END""",
        )
    }

    fun suspendForReplacement() {
        check(sql.inTransaction())
        sql.execSQL("DELETE FROM capture_generation")
    }

    fun beginGeneration(value: String) {
        check(sql.inTransaction())
        sql.execSQL("INSERT INTO capture_generation(singleton,value) VALUES (1, ?)", arrayOf(value))
    }

    fun window(): WifiJournalWindow =
        sql.query("SELECT value, floor, head, lastRemoval FROM capture_generation").use {
            check(it.moveToFirst())
            WifiJournalWindow(it.getString(0), it.getLong(1), it.getLong(2), it.getLong(3))
        }

    fun generation(): String = window().generation

    fun highWater(): Long = window().head

    /** Recheck the frozen window in the same Room transaction that reads the outgoing rows. */
    fun delta(history: WifiJournalWindow, after: Long): List<Entry> {
        check(sql.inTransaction())
        require(history == window())
        require(after in history.floor..history.head && after >= history.lastUnprovenRemoval)
        return entries(history.head, after)
    }

    fun entries(through: Long = highWater(), after: Long = 0): List<Entry> =
        sql.query("SELECT sequence, removed, ${fields.joinToString()} FROM preference_changes WHERE sequence > ? AND sequence <= ? ORDER BY sequence", arrayOf(after, through)).use { rows ->
            buildList {
                while (rows.moveToNext()) {
                    val image = WorkspacePresentationPreferencesSnapshot(
                        workspaceId = rows.getString(2),
                        defaultViewModeName = if (rows.isNull(3)) null else rows.getString(3),
                        isAttachmentsExpanded = rows.getInt(4) != 0,
                        showCheckboxes = rows.getInt(5) != 0,
                        createdAt = rows.getLong(6),
                        updatedAt = rows.getLong(7),
                        version = rows.getLong(8),
                    )
                    add(Entry(rows.getLong(0), rows.getInt(1) != 0, image))
                }
            }
        }
}
