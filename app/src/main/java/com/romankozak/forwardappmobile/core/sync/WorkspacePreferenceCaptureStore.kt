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
        installTriggers("preference_capture", "workspace_presentation_preferences", "preference_changes",
            WorkspacePreferenceJournal.fields, listOf("workspaceId", "defaultViewModeName"), maxEntries, maxTextBytes)
        beginGeneration(generation)
    }

    /** Extend a 210 journal at one atomic boundary. Earlier sequences covered preferences only. */
    fun addOwnerCoverage() {
        check(sql.inTransaction())
        sql.execSQL("""CREATE TABLE workspace_changes (
            sequence INTEGER PRIMARY KEY, removed INTEGER NOT NULL, id TEXT NOT NULL,
            nameOverride TEXT, descriptionOverride TEXT, roleCode TEXT, createdAt INTEGER NOT NULL,
            updatedAt INTEGER NOT NULL, isDeleted INTEGER NOT NULL, version INTEGER NOT NULL,
            provenance TEXT NOT NULL, sourceContextId TEXT
        )""")
        sql.execSQL("DELETE FROM preference_changes")
        sql.execSQL("UPDATE capture_generation SET value = ?, floor = head", arrayOf(UUID.randomUUID().toString()))
        sql.execSQL("""CREATE TRIGGER prune_workspace_capture AFTER UPDATE OF floor ON capture_generation
            WHEN NEW.floor > OLD.floor BEGIN
                DELETE FROM workspace_changes WHERE sequence <= NEW.floor;
                DELETE FROM preference_changes WHERE sequence <= NEW.floor;
            END""")
        for (operation in listOf("INSERT", "UPDATE", "DELETE")) {
            sql.execSQL("DROP TRIGGER preference_capture_$operation")
        }
        installTriggers("preference_capture", "workspace_presentation_preferences", "preference_changes",
            WorkspacePreferenceJournal.fields, listOf("workspaceId", "defaultViewModeName"), 256, 4096)
        val textFields = listOf("id", "nameOverride", "descriptionOverride", "roleCode", "provenance", "sourceContextId")
        val fields = textFields + listOf("createdAt", "updatedAt", "isDeleted", "version")
        installTriggers("workspace_capture", "workspaces", "workspace_changes", fields, textFields, 256, 4096)
    }

    private fun installTriggers(
        prefix: String, source: String, history: String, fields: List<String>, textFields: List<String>,
        maxEntries: Int, maxTextBytes: Int,
    ) {
        val columns = fields.joinToString()
        val changed = fields.joinToString(" OR ") { "NEW.$it IS NOT OLD.$it" }
        for (operation in listOf("INSERT", "UPDATE", "DELETE")) {
            val row = if (operation == "DELETE") "OLD" else "NEW"
            val values = fields.joinToString { "$row.$it" }
            val bytes = textFields.joinToString(" + ") { "COALESCE(length(CAST($row.$it AS BLOB)), 0)" }
            val guard = if (operation == "UPDATE") " AND ($changed)" else ""
            val removed = if (operation == "DELETE") 1 else 0
            val key = fields.first()
            val removal = when (operation) {
                "DELETE" -> ", lastRemoval = head + 1"
                "UPDATE" -> ", lastRemoval = CASE WHEN OLD.$key IS NOT NEW.$key THEN head + 1 ELSE lastRemoval END"
                else -> ""
            }
            sql.execSQL(
                """CREATE TRIGGER ${prefix}_$operation AFTER $operation ON $source
                    WHEN EXISTS (SELECT 1 FROM capture_generation)$guard
                    BEGIN
                        UPDATE capture_generation SET head = head + 1,
                            floor = CASE WHEN ($bytes) > $maxTextBytes THEN head + 1
                                         ELSE MAX(floor, head + 1 - $maxEntries) END $removal;
                        DELETE FROM $history WHERE sequence <= (SELECT floor FROM capture_generation);
                        INSERT INTO $history (sequence, removed, $columns)
                            SELECT head, $removed, $values FROM capture_generation WHERE head > floor;
                    END""",
            )
        }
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
