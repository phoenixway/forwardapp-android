package com.romankozak.forwardappmobile.core.sync

import com.google.gson.stream.JsonWriter
import com.romankozak.forwardappmobile.core.data.models.entities.planning.PlanningReferenceEntity
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toSnapshot
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningReferenceRepository
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningReferenceSyncStore
import com.romankozak.forwardappmobile.data.planning.planningReferenceId
import com.romankozak.forwardappmobile.data.recurrence.FocusRecurrenceSourceBridge
import com.romankozak.forwardappmobile.data.recurrence.isInitialKeyedRecurrenceSource
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.shared.core.models.recurrence.*

internal const val FOCUS_SOURCE = "planning_references"

internal fun RecurringSeries.priorityOrientation(): String? = when (this) {
    is RecurringFocusSeries -> template.sourceOrientationId
    is RecurringResponsibilitySeries -> template.sourceOrientationId
    is RecurringTaskSeries -> null
}

internal fun AppDatabase.requireAvailableSource(series: RecurringSeries) {
    val target = series.priorityOrientation() ?: return
    requireWorkspaceCoverage(FocusRecurrenceSourceBridge(this, CanonicalPlanningReferenceRepository(this)).available(target)) {
        "Unavailable priority Orientation"
    }
}

private fun PlanningReferenceEntity.requireSourceIdentity() {
    requireWorkspaceCoverage(ownerKind == "DAY_FOCUS" && targetKind == "ORIENTATION" && role == "SOURCE" &&
        syncedAt == null && id == planningReferenceId(ownerKind, ownerId, targetKind, targetId, role)) {
        "Unsupported priority reference"
    }
}

// Check the bounded owner, never the whole Planning catalog. A removed SOURCE is
// evidence of an explicit decision and must not be filled in from the template.
internal suspend fun AppDatabase.requirePrioritySource(id: String, incoming: PlanningReferenceEntity? = null): String? {
    val item = dayFocusItemDao().getByIdForCanonicalRecurrenceSync(id)
        ?: throw WorkspaceFullRequired("Missing priority owner")
    val series = item.recurrenceSeriesId?.let {
        canonicalRecurringSeriesDao().getById(it)?.copy(syncedAt = null)?.toSnapshot()
            ?: throw WorkspaceFullRequired("Missing priority series")
    }
    val master = series?.checkpointSeries()
    val expected = master?.priorityOrientation()
    val sql = openHelper.writableDatabase
    val bytes = sql.dayTextByteExpression(FOCUS_SOURCE)
    sql.query("""SELECT count(*),coalesce(sum($bytes),0) FROM planning_references
        WHERE ownerKind='DAY_FOCUS' AND ownerId=?""", arrayOf(id)).use {
        it.moveToFirst()
        requireWorkspaceCoverage(it.getInt(0) <= 64 && it.getLong(1) <= 131072) { "Large priority reference set" }
    }
    if (incoming != null) {
        incoming.requireSourceIdentity()
        requireWorkspaceCoverage((expected == incoming.targetId || (master == null && item.isDeleted)) &&
            (incoming.isDeleted || !item.isDeleted)) { "Priority reference outside series" }
    } else {
        val sources = planningReferenceDao().getForOwner("DAY_FOCUS", id).filter { it.role == "SOURCE" }
        if (item.isDeleted || expected == null) {
            requireWorkspaceCoverage(sources.none { !it.isDeleted }) { "Unretired priority source" }
        } else {
            requireAvailableSource(requireNotNull(master))
            requireWorkspaceCoverage(sources.size == 1 && sources.single().targetId == expected) {
                "Missing or ambiguous priority source"
            }
            sources.single().copy(syncedAt = null).requireSourceIdentity()
        }
    }
    return series?.let(::dayFingerprint)
}

internal suspend fun AppDatabase.writeFocusSource(id: String, after: Long, json: JsonWriter) {
    val image = planningReferenceDao().get(id)?.copy(syncedAt = null)
        ?: throw WorkspaceFullRequired("Missing Planning source")
    val series = requirePrioritySource(image.ownerId, image)
    requirePrioritySource(image.ownerId)
    json.beginObject().name("family").value(FOCUS_SOURCE).name("id").value(id)
    writeDayPredecessors(json, after, FOCUS_SOURCE, id) { old ->
        if (old.isNull(2)) null else dayFingerprint(image.copy(
            version = old.getLong(2), updatedAt = old.getLong(3), isDeleted = old.getInt(15) != 0,
        ))
    }
    json.writeRecurrenceImage(image, series)
}

internal suspend fun AppDatabase.applyFocusSource(row: Map<String, Any?>, id: String): String {
    val next = row.recurrenceImage(PlanningReferenceEntity::class.java)
    require(next.id == id)
    requireWorkspaceCoverage(requirePrioritySource(next.ownerId, next) == row["series"]) { "Different source series" }
    val current = planningReferenceDao().get(id)?.copy(syncedAt = null)
    if (current != next) {
        val previous = row.required<Set<*>>("previous")
        val independent = current != null && current == next.copy(updatedAt = current.updatedAt) &&
            isInitialKeyedRecurrenceSource(next)
        requireWorkspaceCoverage(independent || (current?.let(::dayFingerprint) in previous &&
            (current == null || (next.version > current.version && current.createdAt == next.createdAt)))) {
            "Different priority source predecessor"
        }
        CanonicalPlanningReferenceSyncStore(this).mergeForOwner(next)
    }
    return next.ownerId
}
