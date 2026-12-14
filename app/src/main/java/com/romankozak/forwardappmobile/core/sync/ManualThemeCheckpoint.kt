package com.romankozak.forwardappmobile.core.sync

import com.google.gson.Gson
import com.google.gson.stream.JsonWriter
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalEntity
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayThemeCarryDecision
import com.romankozak.forwardappmobile.data.daythemes.decideCarry
import com.romankozak.forwardappmobile.data.orientation.CanonicalOrientationBootstrapper
import com.romankozak.forwardappmobile.data.orientation.CanonicalOrientationRows
import com.romankozak.forwardappmobile.data.orientation.insertCanonicalThemeRows
import com.romankozak.forwardappmobile.data.orientation.toCutOverCanonicalThemeRows
import com.romankozak.forwardappmobile.data.planning.day.MANUAL_THEME
import com.romankozak.forwardappmobile.data.planning.day.ManualThemeImage
import com.romankozak.forwardappmobile.data.planning.day.initialThemeCommitment
import com.romankozak.forwardappmobile.data.planning.day.manualThemeCaptureHead
import com.romankozak.forwardappmobile.data.planning.day.recordManualTheme
import com.romankozak.forwardappmobile.data.planning.toPlanningCommitmentEntity
import com.romankozak.forwardappmobile.data.planning.toPlanningScopeStrict
import com.romankozak.forwardappmobile.data.planning.toTransportSnapshot
import com.romankozak.forwardappmobile.data.recurrence.verifiedRecurrenceDay
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.shared.core.domain.planning.PlanningScopeKind
import com.romankozak.forwardappmobile.shared.core.domain.planning.PlanningScopeLifecycle
import com.romankozak.forwardappmobile.shared.core.models.day.canonicalDayThemeId

private val gson = Gson()

// The initial editor command determines all semantic rows, including the
// assessment revision ID. Never import an arbitrary subject or assessment.
private class ThemeCreation(val image: ManualThemeImage, val rows: CanonicalOrientationRows) {
    val member = image.daily.initialThemeCommitment(rows.subject.id, null)
    fun proof() = dayFingerprint(listOf(image, rows.subject.id, rows.mapping.migrationVersion,
        rows.revision.id, rows.revision.assessmentJson, member.toTransportSnapshot()))
}

private suspend fun AppDatabase.manualCreation(id: String, image: ManualThemeImage): ThemeCreation {
    val (definition, item) = image
    val plan = item.dayPlanId
    val target = verifiedRecurrenceDay(plan) ?: throw WorkspaceFullRequired("Missing keyed theme Day")
    val scope = planningDao().getScope(plan)?.toPlanningScopeStrict()
    requireWorkspaceCoverage(scope != null && !scope.isDeleted && scope.kind == PlanningScopeKind.DAY &&
        scope.lifecycle in setOf(PlanningScopeLifecycle.DRAFT, PlanningScopeLifecycle.ACTIVE) &&
        dayPlanDao().getPlanById(plan)?.isDeleted == false) { "Unavailable Day for new theme" }
    val initial = DayThemeCarryDecision(definition.carryForward, plan, target.start, item.budgetPercent, item.order)
    requireWorkspaceCoverage(definition.id == id && item.themeId == id && id.isNotBlank() &&
        item.id == canonicalDayThemeId(plan, id) && item.id.toByteArray().size <= 4096 &&
        definition.version == 1L && item.version == 1L && !definition.isDeleted && !definition.archived &&
        definition.syncedAt == null && item.syncedAt == null && !item.isDeleted && item.isActive &&
        item.budgetPercent in 0..100 && item.createdAt > 0 && item.updatedAt == item.createdAt &&
        definition.createdAt == item.createdAt && definition.updatedAt == item.createdAt &&
        definition.title.isNotBlank() && definition.title == definition.title.trim() &&
        definition.description == definition.description.trim() && definition.iconKey.isNotBlank() &&
        definition.title.toByteArray().size + definition.description.toByteArray().size <= DAY_TEXT_BYTES &&
        definition.iconKey.toByteArray().size <= DAY_TEXT_BYTES && definition.carryRule == null.decideCarry(initial)) {
        "Invalid manual Day theme creation"
    }
    return ThemeCreation(image, definition.toCanonicalEntity().toCutOverCanonicalThemeRows(
        gson, CanonicalOrientationBootstrapper.CURRENT_BOOTSTRAP_VERSION))
}

// The sender can already have later revisions, which travel through the
// ordinary text, definition and daily families. The initial assessment,
// mapping and Orientation must still be exactly reproducible.
private suspend fun AppDatabase.checkCreation(creation: ThemeCreation, allowEdits: Boolean) {
    val (definition, item) = creation.image
    val rows = creation.rows
    val dao = orientationDao()
    val key = rows.subject.id
    val subject = dao.getManagedSubject(key)?.copy(syncedAt = null)
    val mapping = dao.getLegacyMapping(rows.mapping.sourceType, definition.id)?.copy(syncedAt = null)
    val assessment = dao.getAssessmentsFor(listOf(key)).singleOrNull()?.copy(syncedAt = null)
    val revision = dao.getAssessmentRevisionsByIds(listOf(rows.revision.id)).singleOrNull()?.copy(syncedAt = null)
    val extra = openHelper.writableDatabase.query("""SELECT 1 FROM orientation_assessment_revisions
        WHERE orientationId=?1 AND id<>?2 UNION ALL SELECT 1 FROM orientation_scoring_overrides
        WHERE orientationId=?1 UNION ALL SELECT 1 FROM managed_subject_conversions WHERE subjectId=?1 LIMIT 1""",
        arrayOf(key, rows.revision.id)).use { it.moveToFirst() }
    requireWorkspaceCoverage(!extra && mapping == rows.mapping && dao.getOrientation(key) == rows.orientation &&
        assessment == rows.assessment && revision == rows.revision && subject != null && !subject.isDeleted &&
        subject.createdAt == rows.subject.createdAt && (subject == rows.subject || allowEdits && subject.version > 1)) {
        "Different initial Theme Orientation or assessment"
    }
    val current = checkpointDefinition(definition.id)
    val pair = themeState(item.id, allowRetired = allowEdits)
    requireWorkspaceCoverage(current.createdAt == definition.createdAt && pair.theme.createdAt == item.createdAt &&
        pair.member.createdAt == creation.member.createdAt && pair.member.provenance == creation.member.provenance &&
        (current.copy(title = definition.title, description = definition.description) == definition ||
            allowEdits && current.version > 1) &&
        (pair.theme == item || allowEdits && pair.theme.version > 1) &&
        (pair.member == creation.member || allowEdits && pair.member.version > 1)) {
        "Different initial Day theme or participation"
    }
}

internal suspend fun AppDatabase.writeManualTheme(id: String, after: Long, json: JsonWriter) {
    val image = openHelper.writableDatabase.query("""SELECT max(manualThemeImage),count(*),count(DISTINCT themeCandidate)
        FROM day_checkpoint_changes WHERE sequence>? AND family=? AND rowId=?""",
        arrayOf<Any?>(after, MANUAL_THEME, id)).use { rows ->
        requireWorkspaceCoverage(rows.moveToFirst() && !rows.isNull(0) && rows.getInt(1) == 8 && rows.getInt(2) == 8) {
            "Incomplete Day theme creation evidence"
        }
        gson.fromJson(rows.getString(0), ManualThemeImage::class.java)
    }
    val creation = manualCreation(id, image)
    checkCreation(creation, allowEdits = true)
    json.beginObject().name("family").value(MANUAL_THEME).name("id").value(id)
        .name("previous").beginArray().nullValue().endArray()
    json.writeCheckpointImage(image, creation.proof(), "result")
}

internal suspend fun AppDatabase.applyManualTheme(row: Map<String, Any?>, id: String): String {
    require(row.required<Set<*>>("previous") == setOf(null))
    val image = row.checkpointImage(ManualThemeImage::class.java, "result")
    val creation = manualCreation(id, image)
    require(creation.proof() == row.required<String>("result")) { "Different Day theme creation proof" }
    val (definition, item) = image
    val rows = creation.rows
    val themes = canonicalDayThemeDao()
    if (themes.getThemeDefinitionById(id) != null) {
        checkCreation(creation, allowEdits = false)
        return item.dayPlanId
    }
    val sql = openHelper.writableDatabase
    val collision = sql.query("""SELECT 1 FROM managed_subjects WHERE id=?1
        UNION ALL SELECT 1 FROM legacy_subject_mappings WHERE id=?1 OR subjectId=?1 OR
            (sourceType='THEME_DEFINITION' AND sourceId=?2)
        UNION ALL SELECT 1 FROM orientation_assessment_revisions WHERE id=?3
        UNION ALL SELECT 1 FROM day_themes WHERE id=?4 OR themeId=?2
        UNION ALL SELECT 1 FROM planning_commitments WHERE id=?5 OR orientationId=?1 LIMIT 1""",
        arrayOf(rows.subject.id, id, rows.revision.id, item.id, creation.member.id.value)).use { it.moveToFirst() }
    requireWorkspaceCoverage(!collision) { "Existing identity for new Day theme" }
    val head = requireNotNull(manualThemeCaptureHead())
    themes.upsertThemeDefinitions(listOf(definition.toCanonicalEntity()))
    orientationDao().insertCanonicalThemeRows(rows)
    planningDao().upsertCommitment(creation.member.toPlanningCommitmentEntity())
    themes.insertDayTheme(item.toCanonicalEntity())
    recordManualTheme(head, definition, item)
    checkCreation(creation, allowEdits = false)
    return item.dayPlanId
}
