package com.romankozak.forwardappmobile.core.sync

import androidx.sqlite.db.SupportSQLiteDatabase

// Workspace capture already owns writes through existing bindings and directions.
// Keep a bounded key for earlier writes so the final transaction state can prove
// that a subsequently added binding covers the same endpoint.
internal fun SupportSQLiteDatabase.installSemanticIdentityCapture() {
    check(inTransaction())
    execSQL("CREATE TABLE IF NOT EXISTS capture_aspect_conversion(subjectId TEXT PRIMARY KEY NOT NULL)")
    // Replace the old unconditional Aspect deletion fence and the Theme-only
    // mapping barrier on both existing and fresh checkpoint stores.
    execSQL("DROP TRIGGER IF EXISTS capture_endpoint_aspects_DELETE")
    execSQL("DROP TRIGGER IF EXISTS capture_theme_mapping")
    for ((table, key) in mapOf(
        "managed_subjects" to "id", "orientations" to "subjectId",
        "aspects" to "subjectId", "legacy_subject_mappings" to "id",
    )) {
        val mapping = table == "legacy_subject_mappings"
        val columns = query("PRAGMA table_info($table)").use { fields ->
            buildList { while (fields.moveToNext()) add(fields.getString(1)) }
        } - "syncedAt"
        check(key in columns)
        val changed = columns.joinToString(" OR ") { "NEW.`$it` IS NOT OLD.`$it`" }
        for (op in listOf("INSERT", "UPDATE", "DELETE")) {
            val id = if (op == "DELETE") "OLD.$key" else "NEW.$key"
            val guard = buildString {
                if (op == "UPDATE") append(" AND ($changed)")
                if (!mapping && !(table == "aspects" && op == "DELETE")) {
                    val match = if (op == "UPDATE") "IN (OLD.$key,NEW.$key)" else "=$id"
                    append(" AND NOT EXISTS(SELECT 1 FROM workspace_bindings WHERE subjectId $match)")
                    append(" AND NOT EXISTS(SELECT 1 FROM workspace_direction_entries WHERE orientationId $match)")
                }
                if (op == "UPDATE" && table in setOf("managed_subjects", "orientations")) {
                    // Existing Theme text and lifecycle triggers own these updates.
                    append(""" AND (OLD.$key IS NOT NEW.$key OR NOT EXISTS(
                        SELECT 1 FROM legacy_subject_mappings WHERE subjectId=OLD.$key AND sourceType='THEME_DEFINITION'))""")
                }
            }
            val fence = when {
                op == "UPDATE" -> "OLD.$key IS NOT NEW.$key"
                op != "DELETE" -> "0"
                table == "aspects" -> "NOT EXISTS(SELECT 1 FROM capture_aspect_conversion WHERE subjectId=OLD.subjectId)"
                else -> "1"
            }
            val candidate = when {
                op == "DELETE" || (mapping && op != "INSERT") -> ""
                mapping -> """INSERT INTO day_checkpoint_changes(sequence,themeCandidate,themeSubjectId,rowId)
                    SELECT head,'$table',NEW.subjectId,NEW.sourceId FROM capture_generation
                    WHERE NEW.sourceType='THEME_DEFINITION' AND NEW.state='CUT_OVER' AND NEW.isDeleted=0
                    AND length(CAST(NEW.subjectId AS BLOB))<=4096 AND length(CAST(NEW.sourceId AS BLOB))<=4096;"""
                else -> """INSERT INTO day_checkpoint_changes(sequence,themeCandidate,themeSubjectId,intent)
                    SELECT head,'$table',$id,'$op' FROM capture_generation WHERE length(CAST($id AS BLOB))<=4096;"""
            }
            execSQL("""CREATE TRIGGER IF NOT EXISTS capture_identity_${table}_$op AFTER $op ON $table
                WHEN EXISTS(SELECT 1 FROM capture_generation)$guard BEGIN
                    UPDATE capture_generation SET head=head+1,floor=MAX(floor,head+1-256),
                        lastRemoval=CASE WHEN $fence THEN head+1 ELSE lastRemoval END;
                    $candidate
                    INSERT INTO day_checkpoint_changes(sequence) SELECT head FROM capture_generation
                    WHERE NOT EXISTS(SELECT 1 FROM day_checkpoint_changes WHERE sequence=head);
                END""")
        }
    }
}

// A key written before its binding can use the Workspace branch only if
// the same pending suffix also selects that owner. NULL candidates stay full.
internal fun SupportSQLiteDatabase.requireCoveredCheckpointChanges(after: Long) {
    val uncovered = query("""SELECT 1 FROM day_checkpoint_changes c
        WHERE c.sequence>?1 AND c.family IS NULL AND NOT (
            coalesce(c.themeCandidate,'') IN ('managed_subjects','orientations','aspects') AND EXISTS(
                SELECT 1 FROM workspace_dependency_changes d JOIN workspaces w ON w.id=d.workspaceId
                WHERE d.sequence>?1 AND w.provenance='STANDALONE' AND (
                    EXISTS(SELECT 1 FROM workspace_bindings b
                           WHERE b.workspaceId=w.id AND b.subjectId=c.themeSubjectId)
                    OR EXISTS(SELECT 1 FROM workspace_direction_entries e
                              WHERE e.workspaceId=w.id AND e.orientationId=c.themeSubjectId)
                )
            )
        ) LIMIT 1""", arrayOf<Any?>(after)).use { it.moveToFirst() }
    requireWorkspaceCoverage(!uncovered) { "Uncovered change requires a full Room image" }
}
