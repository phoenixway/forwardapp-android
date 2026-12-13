package com.romankozak.forwardappmobile.core.sync

import com.google.gson.stream.JsonWriter
import com.romankozak.forwardappmobile.core.data.models.entities.planning.PlanningReferenceEntity
import com.romankozak.forwardappmobile.core.data.models.entities.planning.PlanningReferenceTarget
import com.romankozak.forwardappmobile.core.data.models.entities.planning.PlanningReferenceTargetKind
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toSnapshot
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningReferenceRepository
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningReferenceSyncStore
import com.romankozak.forwardappmobile.data.planning.planningReferenceId
import com.romankozak.forwardappmobile.data.recurrence.isInitialKeyedRecurrenceSource
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.shared.core.models.recurrence.*

internal const val DAY_SOURCE = "planning_references"

internal data class DaySourceOwner(val kind: String, val id: String) {
    init { require(kind == "DAY_TASK" || kind == "DAY_FOCUS") }
}

internal fun RecurringSeries.creationTarget(): PlanningReferenceTarget? {
    fun orientation(id: String?) = id?.let { PlanningReferenceTarget(PlanningReferenceTargetKind.ORIENTATION, it) }
    return when (this) {
        is RecurringFocusSeries -> orientation(template.sourceOrientationId)
        is RecurringResponsibilitySeries -> orientation(template.sourceOrientationId)
        is RecurringTaskSeries -> template.planningSource?.let {
            PlanningReferenceTarget(PlanningReferenceTargetKind.valueOf(it.kind.name), it.id)
        }
    }
}

internal fun AppDatabase.requireAvailableSource(series: RecurringSeries) {
    val target = series.creationTarget() ?: return
    try {
        CanonicalPlanningReferenceRepository(this).requireTarget(target, live = true)
    } catch (_: IllegalArgumentException) {
        throw WorkspaceFullRequired("Unavailable recurrence source")
    }
}

private fun PlanningReferenceEntity.requireSourceIdentity() {
    val supported = when (ownerKind) {
        "DAY_TASK" -> targetKind in setOf("ORIENTATION", "ASPECT", "WORKSPACE")
        "DAY_FOCUS" -> targetKind == "ORIENTATION"
        else -> false
    }
    requireWorkspaceCoverage(supported && role == "SOURCE" && syncedAt == null &&
        id == planningReferenceId(ownerKind, ownerId, targetKind, targetId, role)) {
        "Unsupported recurrence reference"
    }
}

private fun PlanningReferenceEntity.matches(target: PlanningReferenceTarget?) =
    target?.id == targetId && target?.kind?.name == targetKind

// A SOURCE tombstone is an explicit decision. Never fill it in from the template.
internal suspend fun AppDatabase.requireDaySource(
    owner: DaySourceOwner, incoming: PlanningReferenceEntity? = null,
): String? {
    val (kind, id) = owner
    val task = if (kind == "DAY_TASK") {
        dayTaskDao().getTaskById(id) ?: throw WorkspaceFullRequired("Missing task owner")
    } else null
    val priority = if (task == null) {
        dayFocusItemDao().getByIdForCanonicalRecurrenceSync(id) ?: throw WorkspaceFullRequired("Missing priority owner")
    } else null
    val deleted = task?.isDeleted ?: requireNotNull(priority).isDeleted
    val series = (task?.recurrenceSeriesId ?: priority?.recurrenceSeriesId)?.let {
        canonicalRecurringSeriesDao().getById(it)?.copy(syncedAt = null)?.toSnapshot()
            ?: throw WorkspaceFullRequired("Missing source series")
    }
    val master = series?.checkpointSeries()
    val expected = master?.creationTarget()
    val sql = openHelper.writableDatabase
    val bytes = sql.dayTextByteExpression(DAY_SOURCE)
    sql.query("""SELECT count(*),coalesce(sum($bytes),0) FROM planning_references
        WHERE ownerKind=? AND ownerId=?""", arrayOf(kind, id)).use {
        it.moveToFirst()
        requireWorkspaceCoverage(it.getInt(0) <= 64 && it.getLong(1) <= 131072) { "Large Day reference set" }
    }
    if (incoming != null) {
        incoming.requireSourceIdentity()
        if (task != null) taskProof(task.toCanonicalDaySnapshot())
        requireWorkspaceCoverage((incoming.matches(expected) || (master == null && deleted)) &&
            (incoming.isDeleted || !deleted)) { "Reference outside series" }
    } else {
        val sources = planningReferenceDao().getForOwner(kind, id).filter { it.role == "SOURCE" }
        if (deleted || expected == null) {
            requireWorkspaceCoverage(sources.none { !it.isDeleted }) { "Unexpected live source" }
        } else {
            requireAvailableSource(requireNotNull(master))
            requireWorkspaceCoverage(sources.size == 1 && sources.single().matches(expected)) {
                "Missing or ambiguous recurrence source"
            }
            sources.single().copy(syncedAt = null).requireSourceIdentity()
        }
        if (task != null) {
            requireWorkspaceCoverage(master != null || (deleted && sources.isNotEmpty())) {
                "Unrelated one-off task change"
            }
            requireTaskParticipation(task, expected, sources.any { !it.isDeleted })
        }
    }
    return series?.let(::dayFingerprint)
}

internal suspend fun AppDatabase.writeDaySource(id: String, after: Long, json: JsonWriter) {
    val image = planningReferenceDao().get(id)?.copy(syncedAt = null)
        ?: throw WorkspaceFullRequired("Missing Planning source")
    val owner = DaySourceOwner(image.ownerKind, image.ownerId)
    val series = requireDaySource(owner, image)
    requireDaySource(owner)
    json.beginObject().name("family").value(DAY_SOURCE).name("id").value(id)
    writeDayPredecessors(json, after, DAY_SOURCE, id) { old ->
        if (old.isNull(2)) null else dayFingerprint(image.copy(
            version = old.getLong(2), updatedAt = old.getLong(3), isDeleted = old.getInt(15) != 0,
        ))
    }
    json.writeRecurrenceImage(image, series)
}

internal suspend fun AppDatabase.applyDaySource(row: Map<String, Any?>, id: String): DaySourceOwner {
    val next = row.recurrenceImage(PlanningReferenceEntity::class.java)
    require(next.id == id)
    val owner = DaySourceOwner(next.ownerKind, next.ownerId)
    requireWorkspaceCoverage(requireDaySource(owner, next) == row["series"]) { "Different source series" }
    val current = planningReferenceDao().get(id)?.copy(syncedAt = null)
    if (current != next) {
        val previous = row.required<Set<*>>("previous")
        val independent = current != null && current == next.copy(updatedAt = current.updatedAt) &&
            isInitialKeyedRecurrenceSource(next)
        requireWorkspaceCoverage(independent || (current?.let(::dayFingerprint) in previous &&
            (current == null || (next.version > current.version && current.createdAt == next.createdAt)))) {
            "Different recurrence source predecessor"
        }
        CanonicalPlanningReferenceSyncStore(this).mergeForOwner(next)
    }
    return owner
}
