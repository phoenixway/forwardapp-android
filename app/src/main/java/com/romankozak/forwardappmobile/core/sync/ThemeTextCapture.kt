package com.romankozak.forwardappmobile.core.sync

import androidx.sqlite.db.SupportSQLiteDatabase

internal const val THEME_TEXT = "theme_text"
internal const val THEME_PROJECTION = "theme_projection"

private const val ADVANCE = "UPDATE capture_generation SET head=head+1,floor=MAX(floor,head+1-256);"

internal fun SupportSQLiteDatabase.installThemeIdentityBarriers() {
    // A text receipt cannot attest semantic lifecycle or identity changes.
    val barrier = "$ADVANCE INSERT INTO day_checkpoint_changes(sequence) SELECT head FROM capture_generation;"
    execSQL("""CREATE TRIGGER IF NOT EXISTS capture_theme_lifecycle AFTER UPDATE ON orientations
        WHEN EXISTS(SELECT 1 FROM capture_generation)
          AND (NEW.kind<>OLD.kind OR NEW.lifecycle IS NOT OLD.lifecycle OR
               NEW.lifecycleOrigin<>OLD.lifecycleOrigin OR NEW.subjectId<>OLD.subjectId)
          AND EXISTS(SELECT 1 FROM legacy_subject_mappings WHERE subjectId=OLD.subjectId AND sourceType='THEME_DEFINITION')
        BEGIN $barrier END""")
    execSQL("""CREATE TRIGGER IF NOT EXISTS capture_theme_mapping AFTER UPDATE ON legacy_subject_mappings
        WHEN EXISTS(SELECT 1 FROM capture_generation) AND
          (OLD.sourceType='THEME_DEFINITION' OR NEW.sourceType='THEME_DEFINITION')
          AND (NEW.id<>OLD.id OR NEW.sourceId<>OLD.sourceId OR NEW.subjectId<>OLD.subjectId OR
               NEW.sourceType<>OLD.sourceType OR NEW.state<>OLD.state OR NEW.isDeleted<>OLD.isDeleted OR
               NEW.migrationVersion<>OLD.migrationVersion OR NEW.version<>OLD.version OR
               NEW.createdAt<>OLD.createdAt OR NEW.updatedAt<>OLD.updatedAt)
        BEGIN $barrier END""")
}

// The editor can write the projected text before or after the canonical subject.
// Mark it separately and validate the final pair at the transaction boundary.
internal fun SupportSQLiteDatabase.installThemeTextCapture() {
    installThemeIdentityBarriers()
    execSQL("""CREATE TRIGGER capture_theme_projection AFTER UPDATE ON theme_definitions
        WHEN EXISTS(SELECT 1 FROM capture_generation) AND
             (NEW.title IS NOT OLD.title OR NEW.description IS NOT OLD.description) BEGIN
            $ADVANCE
            INSERT INTO day_checkpoint_changes(sequence,family,rowId)
                SELECT head,'$THEME_PROJECTION',NEW.id FROM capture_generation
                WHERE length(CAST(NEW.id AS BLOB))<=4096;
            INSERT INTO day_checkpoint_changes(sequence) SELECT head FROM capture_generation
                WHERE NOT EXISTS(SELECT 1 FROM day_checkpoint_changes WHERE sequence=head);
        END""")
    fun bytes(alias: String) = "length(CAST($alias.title AS BLOB))+coalesce(length(CAST($alias.description AS BLOB)),0)"
    execSQL("""CREATE TRIGGER capture_theme_text AFTER UPDATE ON managed_subjects
        WHEN EXISTS(SELECT 1 FROM capture_generation) AND
          (NEW.title IS NOT OLD.title OR NEW.description IS NOT OLD.description OR
           NEW.version<>OLD.version OR NEW.updatedAt<>OLD.updatedAt OR NEW.isDeleted<>OLD.isDeleted OR
           NEW.subjectType<>OLD.subjectType OR NEW.id<>OLD.id OR NEW.createdAt<>OLD.createdAt)
          AND EXISTS(SELECT 1 FROM legacy_subject_mappings WHERE subjectId=OLD.id AND sourceType='THEME_DEFINITION')
        BEGIN
            $ADVANCE
            INSERT INTO day_checkpoint_changes(sequence,family,rowId,themeSubjectId,title,notes,version,updatedAt)
                SELECT head,'$THEME_TEXT',m.sourceId,OLD.id,OLD.title,OLD.description,OLD.version,OLD.updatedAt
                FROM capture_generation JOIN legacy_subject_mappings m ON m.subjectId=OLD.id
                WHERE m.sourceType='THEME_DEFINITION' AND m.state='CUT_OVER' AND m.isDeleted=0
                AND length(CAST(m.sourceId AS BLOB))<=4096 AND length(CAST(OLD.id AS BLOB))<=4096
                AND NEW.id=OLD.id AND NEW.createdAt=OLD.createdAt AND NEW.isDeleted=0 AND OLD.isDeleted=0
                AND OLD.subjectType='ORIENTATION' AND NEW.subjectType=OLD.subjectType
                AND ${bytes("OLD")}<=$DAY_TEXT_BYTES AND ${bytes("NEW")}<=$DAY_TEXT_BYTES
                AND (NEW.version>OLD.version OR (NEW.version=OLD.version AND NEW.updatedAt>OLD.updatedAt
                    AND NEW.title=OLD.title AND NEW.description IS OLD.description));
            INSERT INTO day_checkpoint_changes(sequence) SELECT head FROM capture_generation
                WHERE NOT EXISTS(SELECT 1 FROM day_checkpoint_changes WHERE sequence=head);
        END""")
}

internal fun SupportSQLiteDatabase.requirePairedThemeProjections(after: Long) {
    val missing = query("""SELECT 1 FROM day_checkpoint_changes p
        WHERE p.sequence>?1 AND p.family='$THEME_PROJECTION' AND NOT EXISTS(
            SELECT 1 FROM day_checkpoint_changes c
            JOIN managed_subjects s ON s.id=c.themeSubjectId
            JOIN theme_definitions d ON d.id=c.rowId
            WHERE c.sequence>?1 AND c.family='$THEME_TEXT' AND c.rowId=p.rowId
              AND d.title=s.title AND d.description=coalesce(s.description,'')
        ) LIMIT 1""", arrayOf<Any?>(after)).use { it.moveToFirst() }
    requireWorkspaceCoverage(!missing) { "Unpaired Day theme text projection" }
}
