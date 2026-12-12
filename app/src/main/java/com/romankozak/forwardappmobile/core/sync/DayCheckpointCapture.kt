package com.romankozak.forwardappmobile.core.sync

import androidx.sqlite.db.SupportSQLiteDatabase

// Only the explicitly negotiated prototype installs these triggers. Capture is local
// transport state, never a new owner of Day, Planning, recurrence or Realizes data.
private val dayCheckpointTables = listOf(
    "day_plans", "day_tasks", "day_focus_items", "daily_metrics",
    "theme_definitions", "day_themes", "day_theme_assignment_documents", "canonical_recurring_series",
    "planning_scopes", "planning_commitments", "planning_references", "planning_commitment_relations",
    "day_planning_scope_extensions", "tactical_planning_scope_extensions", "strategic_planning_scope_extensions",
)

internal const val DAY_TEXT_BYTES = 8192

internal fun SupportSQLiteDatabase.installDayCheckpointCapture() {
    check(inTransaction())
    if (!hasCaptureTable("workspace_changes") || hasCaptureTable("day_checkpoint_changes")) return
    execSQL("""CREATE TABLE day_checkpoint_changes(
        sequence INTEGER PRIMARY KEY, family TEXT, rowId TEXT,
        title TEXT, notes TEXT, version INTEGER, updatedAt INTEGER)""")
    execSQL("""CREATE TRIGGER prune_day_checkpoint AFTER UPDATE OF floor ON capture_generation
        WHEN NEW.floor > OLD.floor BEGIN
            DELETE FROM day_checkpoint_changes WHERE sequence <= NEW.floor;
        END""")
    execSQL("""CREATE TRIGGER reset_day_checkpoint AFTER DELETE ON capture_generation BEGIN
        DELETE FROM day_checkpoint_changes;
    END""")
    for (table in dayCheckpointTables) {
        val fields = query("PRAGMA table_info($table)").use { rows ->
            buildList { while (rows.moveToNext()) add(rows.getString(1)) }
        } - "syncedAt"
        val key = when (table) {
            "day_theme_assignment_documents" -> "dayPlanId"
            "day_planning_scope_extensions", "tactical_planning_scope_extensions",
            "strategic_planning_scope_extensions" -> "scopeId"
            else -> "id"
        }
        check(key in fields)
        fun changed(columns: List<String>) = columns.joinToString(" OR ") { "NEW.`$it` IS NOT OLD.`$it`" }
        for (op in listOf("INSERT", "UPDATE", "DELETE")) {
            val guard = if (op == "UPDATE") " AND (${changed(fields)})" else ""
            val removal = when (op) {
                "DELETE" -> ",lastRemoval=head+1"
                "UPDATE" -> ",lastRemoval=CASE WHEN OLD.$key IS NOT NEW.$key THEN head+1 ELSE lastRemoval END"
                else -> ""
            }
            val textEdit = op == "UPDATE" && (table == "day_tasks" || table == "day_focus_items")
            val entry = if (textEdit) {
                val unchanged = fields - setOf("title", "notes", "version", "updatedAt")
                val eligible = """NOT (${changed(unchanged)}) AND NEW.isDeleted=0
                    AND NEW.recurrenceSeriesId IS NULL AND OLD.version>=0 AND NEW.version>OLD.version
                    AND NEW.updatedAt IS NOT NULL AND length(CAST(OLD.id AS BLOB))<=4096
                    AND length(CAST(OLD.title AS BLOB))+coalesce(length(CAST(OLD.notes AS BLOB)),0)<=$DAY_TEXT_BYTES"""
                // A NULL family is a barrier. Never keep unbounded prior text or silently drop a change.
                """INSERT INTO day_checkpoint_changes
                    SELECT head,'$table',OLD.id,OLD.title,OLD.notes,OLD.version,OLD.updatedAt
                    FROM capture_generation WHERE $eligible;
                    INSERT INTO day_checkpoint_changes(sequence) SELECT head FROM capture_generation
                    WHERE NOT EXISTS(SELECT 1 FROM day_checkpoint_changes WHERE sequence=head);"""
            } else "INSERT INTO day_checkpoint_changes(sequence) SELECT head FROM capture_generation;"
            execSQL("""CREATE TRIGGER capture_day_checkpoint_${table}_$op AFTER $op ON $table
                WHEN EXISTS(SELECT 1 FROM capture_generation)$guard BEGIN
                    UPDATE capture_generation SET head=head+1,floor=MAX(floor,head+1-256)$removal;
                    $entry
                END""")
        }
    }
}
