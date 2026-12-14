package com.romankozak.forwardappmobile.data.planning.day

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayThemeSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.ThemeDefinitionSnapshot
import com.romankozak.forwardappmobile.database.AppDatabase

internal const val MANUAL_THEME = "manual_theme"

internal data class ManualThemeImage(
    @SerializedName("definition") val definition: ThemeDefinitionSnapshot,
    @SerializedName("daily") val daily: DayThemeSnapshot,
)

// Only the editor or verified relay may claim these inserts. The initial
// command survives subsequent text, switch and daily edits in the same suffix.
internal fun AppDatabase.manualThemeCaptureHead(): Long? {
    val sql = openHelper.writableDatabase
    check(sql.inTransaction())
    val installed = sql.query("PRAGMA table_info(day_checkpoint_changes)").use { rows ->
        generateSequence { if (rows.moveToNext()) rows.getString(1) else null }.any { it == "manualThemeImage" }
    }
    if (!installed) return null
    return sql.query("SELECT head FROM capture_generation").use { if (it.moveToFirst()) it.getLong(0) else null }
}

internal fun AppDatabase.recordManualTheme(
    after: Long, definition: ThemeDefinitionSnapshot, daily: DayThemeSnapshot,
) {
    val sql = openHelper.writableDatabase
    check(sql.inTransaction())
    if (definition.version != 1L || daily.version != 1L || daily.themeId != definition.id ||
        definition.title.length + definition.description.length + definition.iconKey.length > 32768) return
    val image = Gson().toJson(ManualThemeImage(definition, daily))
    if (image.toByteArray().size > 32768) return
    sql.execSQL("""UPDATE day_checkpoint_changes SET family=?,rowId=?,
        manualThemeImage=CASE WHEN themeCandidate='theme_definitions' THEN ? END
        WHERE sequence>? AND family IS NULL AND
        ((themeCandidate='theme_definitions' AND rowId=?) OR
         (themeCandidate='day_themes' AND rowId=?) OR
         (themeCandidate='planning_commitments' AND rowId=?) OR
         (themeCandidate IN ('orientation_assessments','orientation_assessment_revisions',
             'managed_subjects','orientations','legacy_subject_mappings') AND EXISTS(
            SELECT 1 FROM legacy_subject_mappings m
            JOIN orientation_assessments a ON a.orientationId=m.subjectId
            WHERE m.sourceType='THEME_DEFINITION' AND m.sourceId=? AND m.state='CUT_OVER' AND m.isDeleted=0
            AND m.subjectId=day_checkpoint_changes.themeSubjectId AND CASE day_checkpoint_changes.themeCandidate
                WHEN 'managed_subjects' THEN day_checkpoint_changes.intent='INSERT'
                WHEN 'orientations' THEN day_checkpoint_changes.intent='INSERT'
                WHEN 'legacy_subject_mappings' THEN m.sourceId=day_checkpoint_changes.rowId
                ELSE a.revisionId=day_checkpoint_changes.rowId END)))""",
        arrayOf<Any?>(MANUAL_THEME, definition.id, image, after, definition.id, daily.id,
            canonicalDayThemeCommitmentId(daily.id).value, definition.id))
}
