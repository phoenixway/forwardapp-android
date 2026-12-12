package com.romankozak.forwardappmobile.core.sync

import androidx.sqlite.db.SupportSQLiteDatabase
import java.util.UUID

/** Local-only history. A physical delete records its before-image without authorizing remote removal. */
internal class WorkspacePreferenceCaptureStore(private val sql: SupportSQLiteDatabase) {
    fun install(generation: String = UUID.randomUUID().toString(), maxEntries: Int = 256, maxTextBytes: Int = 4096) {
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
        val changed = WorkspacePreferenceJournal.fields.joinToString(" OR ") { "NEW.$it IS NOT OLD.$it" }
        trigger("UPDATE", "NEW", maxEntries, maxTextBytes, " AND ($changed)")
        trigger("DELETE", "OLD", maxEntries, maxTextBytes)
        beginGeneration(generation)
    }

    private fun trigger(operation: String, row: String, maxEntries: Int, maxTextBytes: Int, guard: String = "") {
        val fields = WorkspacePreferenceJournal.fields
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

    fun suspendForReplacementIfInstalled(): Boolean {
        val installed = sql.query(
            "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'capture_generation'",
        ).use { it.moveToFirst() }
        if (installed) suspendForReplacement()
        return installed
    }

    fun beginGeneration(value: String = UUID.randomUUID().toString()) {
        check(sql.inTransaction())
        sql.execSQL("INSERT INTO capture_generation(singleton,value) VALUES (1, ?)", arrayOf(value))
    }
}
