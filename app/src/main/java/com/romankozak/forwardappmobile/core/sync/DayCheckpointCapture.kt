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
    if (!hasCaptureTable("workspace_changes")) return
    if (hasCaptureTable("day_checkpoint_changes")) {
        val upgraded = query("PRAGMA table_info(day_checkpoint_changes)").use { rows ->
            generateSequence { if (rows.moveToNext()) rows.getString(1) else null }.any { it == "payload" }
        }
        if (upgraded) return
        // Coverage 9 has no evidence for the previous links. Coverage 10 negotiates
        // a new full image. Preserve the shared sequence and any frozen transfers.
        for (table in dayCheckpointTables) for (op in listOf("INSERT", "UPDATE", "DELETE")) {
            execSQL("DROP TRIGGER capture_day_checkpoint_${table}_$op")
        }
        execSQL("DROP TRIGGER prune_day_checkpoint")
        execSQL("DROP TRIGGER reset_day_checkpoint")
        execSQL("DROP TABLE day_checkpoint_changes")
    }
    execSQL("""CREATE TABLE day_checkpoint_changes(
        sequence INTEGER PRIMARY KEY, family TEXT, rowId TEXT,
        title TEXT, notes TEXT, version INTEGER, updatedAt INTEGER, payload TEXT, intent TEXT)""")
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
            val task = table == "day_tasks"
            val document = table == "day_theme_assignment_documents"
            val eligible = when {
                document && op == "INSERT" -> "NEW.isDeleted=0"
                document && op == "UPDATE" -> """NEW.dayPlanId=OLD.dayPlanId AND NEW.createdAt=OLD.createdAt
                    AND OLD.isDeleted=0 AND NEW.isDeleted=0 AND NEW.version>OLD.version
                    AND length(CAST(OLD.assignmentsJson AS BLOB))<=$DAY_TEXT_BYTES"""
                op == "UPDATE" && (task || table == "day_focus_items") -> {
                    val immutable = fields - setOf("title", "notes", "version", "updatedAt",
                        "realizedDayFocusItemIds", "realizesOverride")
                    val links = if (task) """AND length(CAST(OLD.realizedDayFocusItemIds AS BLOB)) +
                        coalesce(length(CAST(OLD.realizesOverride AS BLOB)),0)<=$DAY_TEXT_BYTES"""
                        else "AND NEW.recurrenceSeriesId IS NULL"
                    """NOT (${changed(immutable)}) AND NEW.isDeleted=0 AND OLD.version>=0 AND NEW.version>OLD.version
                        AND NEW.updatedAt IS NOT NULL AND length(CAST(OLD.title AS BLOB))+
                        coalesce(length(CAST(OLD.notes AS BLOB)),0)<=$DAY_TEXT_BYTES $links"""
                }
                else -> null
            }
            val entry = if (eligible == null) "" else {
                val prior = when {
                    op == "INSERT" -> "NULL,NULL,NULL,NULL,NULL,NULL"
                    document -> "NULL,NULL,OLD.version,OLD.updatedAt,OLD.assignmentsJson,NULL"
                    task -> "OLD.title,OLD.notes,OLD.version,OLD.updatedAt,OLD.realizedDayFocusItemIds,OLD.realizesOverride"
                    else -> "OLD.title,OLD.notes,OLD.version,OLD.updatedAt,NULL,NULL"
                }
                """INSERT INTO day_checkpoint_changes
                    SELECT head,'$table',NEW.$key,$prior FROM capture_generation
                    WHERE length(CAST(NEW.$key AS BLOB))<=4096 AND ($eligible);"""
            }
            execSQL("""CREATE TRIGGER capture_day_checkpoint_${table}_$op AFTER $op ON $table
                WHEN EXISTS(SELECT 1 FROM capture_generation)$guard BEGIN
                    UPDATE capture_generation SET head=head+1,floor=MAX(floor,head+1-256)$removal;
                    $entry
                    INSERT INTO day_checkpoint_changes(sequence) SELECT head FROM capture_generation
                    WHERE NOT EXISTS(SELECT 1 FROM day_checkpoint_changes WHERE sequence=head);
                END""")
        }
    }
}
