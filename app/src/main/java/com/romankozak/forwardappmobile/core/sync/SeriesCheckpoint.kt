package com.romankozak.forwardappmobile.core.sync

import com.google.gson.GsonBuilder
import com.google.gson.Strictness
import com.google.gson.stream.JsonWriter
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toEntity
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.CanonicalRecurringSeriesSnapshot
import com.romankozak.forwardappmobile.data.recurrence.planCanonicalRecurringSeriesMerge
import com.romankozak.forwardappmobile.data.recurrence.toCanonicalSeries
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.shared.core.domain.recurrence.previousLocalDayKey
import com.romankozak.forwardappmobile.shared.core.domain.recurrence.requireLocalDayKey
import com.romankozak.forwardappmobile.shared.core.models.recurrence.*

internal const val SERIES = "canonical_recurring_series"
internal val recurrenceFields = setOf("family", "id", "previous", "image", "series")
private val gson = GsonBuilder().setStrictness(Strictness.STRICT).create()
private const val MAX_IMAGE_BYTES = 32768

internal fun JsonWriter.writeRecurrenceImage(image: Any, seriesHash: String?) {
    val wire = gson.toJson(image)
    requireWorkspaceCoverage(wire.toByteArray().size <= MAX_IMAGE_BYTES) { "Large recurrence image" }
    name("image").value(wire).name("series").value(seriesHash).endObject()
}

internal fun <T> Map<String, Any?>.recurrenceImage(type: Class<T>): T {
    require(keys == recurrenceFields)
    val wire = required<String>("image")
    require(wire.toByteArray().size <= MAX_IMAGE_BYTES)
    val decoded = gson.fromJson(wire, type)
    require(gson.toJson(decoded) == wire) { "Non-canonical recurrence image" }
    return decoded
}

internal fun CanonicalRecurringSeriesSnapshot.checkpointSeries(): RecurringSeries {
    require(syncedAt == null && id.isNotBlank() && version > 0 && rule.interval > 0)
    requireLocalDayKey(startDayKey)
    endDayKey?.let { require(requireLocalDayKey(it) >= startDayKey || it == previousLocalDayKey(startDayKey)) }
    val series = toEntity().toCanonicalSeries()
    fun RecurringFocusTemplate.supported() = relatedLinks.isEmpty() && sourceOrientationId?.isBlank() != true
    val simple = when (series) {
        is RecurringTaskSeries -> with(series.template) {
            planningSource == null && goalId == null && projectId == null &&
                linkedProjectIds.isEmpty() && linkedAttachmentIds.isEmpty()
        }
        is RecurringFocusSeries -> series.template.supported()
        is RecurringResponsibilitySeries -> series.template.supported()
    }
    requireWorkspaceCoverage(simple) { "Recurrence has external dependencies" }
    return series
}

internal suspend fun AppDatabase.writeSeriesChange(id: String, after: Long, json: JsonWriter) {
    val entity = canonicalRecurringSeriesDao().getById(id)?.copy(syncedAt = null)
        ?: throw WorkspaceFullRequired("Missing recurrence series")
    val image = entity.toSnapshot()
    requireAvailableSource(image.checkpointSeries())
    json.beginObject().name("family").value(SERIES).name("id").value(id)
    writeDayPredecessors(json, after, SERIES, id) { old ->
        if (old.isNull(2)) null else dayFingerprint(entity.copy(
            endDayKey = old.getString(14), isDeleted = old.getInt(15) != 0,
            templateJson = old.getString(4), version = old.getLong(2), updatedAt = old.getLong(3),
        ).toSnapshot())
    }
    json.writeRecurrenceImage(image, null)
}

internal suspend fun AppDatabase.applySeriesChange(
    row: Map<String, Any?>, id: String, plans: MutableSet<String>,
) {
    val next = row.recurrenceImage(CanonicalRecurringSeriesSnapshot::class.java)
    require(next.id == id && row["series"] == null)
    val master = next.checkpointSeries()
    requireAvailableSource(master)
    val dao = canonicalRecurringSeriesDao()
    val local = dao.getById(id)?.copy(syncedAt = null)
    val previous = row.required<Set<*>>("previous")
    val current = local?.toSnapshot()
    if (current != null && dayFingerprint(current) == dayFingerprint(next)) return
    requireWorkspaceCoverage(current?.let(::dayFingerprint) in previous) { "Series predecessor differs" }
    if (current != null) {
        val oldEnd = current.endDayKey
        val newEnd = next.endDayKey
        val original = next.copy(template = current.template, updatedAt = current.updatedAt,
            endDayKey = oldEnd, isDeleted = current.isDeleted, version = current.version)
        requireWorkspaceCoverage(!current.isDeleted && next.version > current.version && original == current &&
            (oldEnd == null || (newEnd != null && newEnd <= oldEnd)) &&
            current.checkpointSeries().priorityOrientation() == master.priorityOrientation()) {
            "Series identity or lifecycle differs"
        }
    }
    val winner = planCanonicalRecurringSeriesMerge(listOf(next), listOfNotNull(local), restoreExact = false).singleOrNull()
    requireWorkspaceCoverage(winner?.toSnapshot() == next) { "Series intent requires full merge" }
    dao.insert(requireNotNull(winner))
    // Existing receiver-only occurrences can be affected by a dated defaults edit.
    openHelper.writableDatabase.query("""SELECT DISTINCT dayPlanId FROM day_tasks
        WHERE recurrenceSeriesId=? AND isDeleted=0 LIMIT 65""", arrayOf(id)).use { rows ->
        while (rows.moveToNext()) {
            plans.add(rows.getString(0))
            requireWorkspaceCoverage(plans.size <= 64) { "Large series realization closure" }
        }
    }
}
