package com.romankozak.forwardappmobile.core.sync

import com.google.gson.stream.JsonWriter
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayThemeAssignmentDocumentEntity
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalEntity
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.requireValidCanonicalDayThemePayload
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayThemeAssignmentDocumentSnapshot
import com.romankozak.forwardappmobile.database.AppDatabase

internal const val ASSIGNMENTS = "day_theme_assignment_documents"
internal val assignmentFields = setOf("family", "id", "previous", "result", "assignments", "createdAt", "updatedAt", "version")

internal fun DayThemeAssignmentDocumentSnapshot.memberships() =
    assignments.associate { it.entityId to it.dayThemeIds.toSet() }

private fun DayThemeAssignmentDocumentEntity.digest() = dayFingerprint(toCanonicalSnapshot().copy(syncedAt = null))

/** Documents own the entire set, including removals. Absence and an explicit empty document differ. */
private suspend fun AppDatabase.checkAssignments(
    current: DayThemeAssignmentDocumentEntity, previous: DayThemeAssignmentDocumentEntity?,
) {
    val dao = canonicalDayThemeDao()
    val plan = current.dayPlanId
    openHelper.writableDatabase.requireBoundedRealization(plan)
    val ownerPlan = dayPlanDao().getPlanById(plan)
    requireWorkspaceCoverage(ownerPlan?.isDeleted == false &&
        !current.isDeleted && current.assignmentsJson.toByteArray().size <= DAY_TEXT_BYTES) {
        "Assignment document needs full merge"
    }
    val snapshot = current.toCanonicalSnapshot()
    val ids = snapshot.assignments.flatMap { it.dayThemeIds }.distinct()
    requireWorkspaceCoverage(ids.size <= 64 && snapshot.assignments.size <= 128) { "Large assignment closure" }
    val themes = ids.map { id ->
        val theme = dao.getDayThemeById(id)
        requireWorkspaceCoverage(theme != null && !theme.isDeleted && theme.dayPlanId == plan) { "Missing Day theme" }
        requireNotNull(theme).toCanonicalSnapshot()
    }
    val definitions = themes.map { theme ->
        val definition = dao.getThemeDefinitionById(theme.themeId)
        requireWorkspaceCoverage(definition != null && !definition.isDeleted) { "Missing Theme definition" }
        requireNotNull(definition).toCanonicalSnapshot()
    }
    requireValidCanonicalDayThemePayload(SnapshotBundle(dayPlans = listOf(requireNotNull(ownerPlan).toSnapshot()), themeDefinitions = definitions,
        dayThemes = themes, dayThemeAssignmentDocuments = listOf(snapshot)))
    val before = previous?.toCanonicalSnapshot()?.memberships().orEmpty()
    val after = snapshot.memberships()
    for (id in before.keys + after.keys) {
        if (before[id] == after[id]) continue
        // A replacement transaction can remove a membership from a just-retired task.
        // A new or changed membership still requires a live owner.
        val taskFilter = if (id in after) "AND isDeleted=0" else ""
        val owner = openHelper.writableDatabase.query("""SELECT id FROM day_tasks WHERE id=?1 AND dayPlanId=?2 $taskFilter
            UNION ALL SELECT id FROM day_focus_items WHERE id=?1 AND dayPlanId=?2 AND isDeleted=0""",
            arrayOf(id, plan)).use { it.count == 1 }
        requireWorkspaceCoverage(owner) { "Assignment owner requires full merge" }
    }
}

internal suspend fun AppDatabase.writeAssignments(
    after: Long, plan: String, priorJson: String?, version: Long?, time: Long?, json: JsonWriter,
) {
    val current = canonicalDayThemeDao().getAssignmentDocumentByDayPlanId(plan)
    requireWorkspaceCoverage(current != null && current.version > (version ?: -1L)) { "Missing assignment revision" }
    requireNotNull(current)
    val prior = version?.let { current.copy(assignmentsJson = requireNotNull(priorJson), version = it,
        updatedAt = requireNotNull(time), syncedAt = null) }
    checkAssignments(current, prior)
    json.beginObject().name("family").value(ASSIGNMENTS).name("id").value(plan)
    writeDayPredecessors(json, after, ASSIGNMENTS, plan) { row ->
        if (row.isNull(2)) null else current.copy(assignmentsJson = row.getString(4), version = row.getLong(2),
            updatedAt = row.getLong(3), syncedAt = null).digest()
    }
    json.name("result").value(current.digest())
        .name("assignments").value(current.toCanonicalSnapshot().toCanonicalEntity().assignmentsJson)
        .name("createdAt").value(current.createdAt).name("updatedAt").value(current.updatedAt)
        .name("version").value(current.version).endObject()
}

internal suspend fun AppDatabase.applyAssignments(row: Map<String, Any?>, plan: String) {
    require(row.keys == assignmentFields)
    val previous = row.required<Set<*>>("previous")
    val next = DayThemeAssignmentDocumentEntity(plan, row.required("assignments"), row.required("createdAt"),
        row.required("updatedAt"), null, row.required("version"), false)
    require(next.version >= 0 && next.assignmentsJson.toByteArray().size <= DAY_TEXT_BYTES)
    require(next.toCanonicalSnapshot().toCanonicalEntity() == next && next.digest() == row.required<String>("result"))
    val dao = canonicalDayThemeDao()
    val local = dao.getAssignmentDocumentByDayPlanId(plan)
    if (local?.digest() == next.digest()) return
    requireWorkspaceCoverage(local?.digest() in previous && (local == null ||
        (!local.isDeleted && local.createdAt == next.createdAt && next.version > local.version))) {
        "Assignment predecessor differs"
    }
    checkAssignments(next, local)
    dao.upsertAssignmentDocuments(listOf(next))
}
