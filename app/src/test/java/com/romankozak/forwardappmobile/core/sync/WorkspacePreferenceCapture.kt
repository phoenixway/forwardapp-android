package com.romankozak.forwardappmobile.core.sync

import androidx.sqlite.db.SupportSQLiteDatabase
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSnapshot

/** Disposable Room experiment. A delete carries its before-image for local accounting. */
internal class WorkspacePreferenceCapture(private val sql: SupportSQLiteDatabase) {
    data class Entry(val sequence: Long, val removed: Boolean, val image: WorkspacePresentationPreferencesSnapshot)

    private val fields = listOf(
        "workspaceId", "defaultViewModeName", "isAttachmentsExpanded", "showCheckboxes",
        "createdAt", "updatedAt", "version",
    )

    fun install(generation: String) {
        check(sql.inTransaction())
        sql.execSQL("CREATE TABLE capture_generation (singleton INTEGER PRIMARY KEY CHECK(singleton = 1), value TEXT NOT NULL)")
        sql.execSQL(
            """CREATE TABLE preference_changes (
                sequence INTEGER PRIMARY KEY AUTOINCREMENT, removed INTEGER NOT NULL,
                workspaceId TEXT NOT NULL, defaultViewModeName TEXT, isAttachmentsExpanded INTEGER NOT NULL,
                showCheckboxes INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, version INTEGER NOT NULL
            )""",
        )
        trigger("INSERT", "NEW")
        val changed = fields.joinToString(" OR ") { "NEW.$it IS NOT OLD.$it" }
        trigger("UPDATE", "NEW", " AND ($changed)")
        trigger("DELETE", "OLD")
        beginGeneration(generation)
    }

    private fun trigger(operation: String, row: String, guard: String = "") {
        val columns = fields.joinToString()
        val values = fields.joinToString { "$row.$it" }
        val removed = if (operation == "DELETE") 1 else 0
        sql.execSQL(
            """CREATE TRIGGER preference_capture_$operation AFTER $operation ON workspace_presentation_preferences
                WHEN EXISTS (SELECT 1 FROM capture_generation)$guard
                BEGIN
                    INSERT INTO preference_changes (removed, $columns) VALUES ($removed, $values);
                END""",
        )
    }

    fun suspendForReplacement() {
        check(sql.inTransaction())
        sql.execSQL("DELETE FROM capture_generation")
    }

    fun beginGeneration(value: String) {
        check(sql.inTransaction())
        sql.execSQL("INSERT INTO capture_generation VALUES (1, ?)", arrayOf(value))
    }

    fun generation(): String = sql.query("SELECT value FROM capture_generation").use {
        check(it.moveToFirst())
        it.getString(0)
    }

    fun highWater(): Long = sql.query("SELECT COALESCE(MAX(sequence), 0) FROM preference_changes").use {
        check(it.moveToFirst())
        it.getLong(0)
    }

    fun entries(through: Long = highWater()): List<Entry> =
        sql.query("SELECT sequence, removed, ${fields.joinToString()} FROM preference_changes WHERE sequence <= ? ORDER BY sequence", arrayOf(through)).use { rows ->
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
