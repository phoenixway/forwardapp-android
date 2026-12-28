package com.romankozak.forwardappmobile.data.recurrence

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.CanonicalRecurringSeriesEntity
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toEntity
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.CanonicalRecurringSeriesSnapshot
import com.romankozak.forwardappmobile.shared.core.models.recurrence.RecurringSeriesKind
import com.romankozak.forwardappmobile.shared.core.models.recurrence.RecurringTaskRealizesDefaults

/** Preserves template intent when a legacy peer sends a newer edit to the same series. */
internal fun planCanonicalRecurringSeriesMerge(
    incoming: List<CanonicalRecurringSeriesSnapshot>,
    local: List<CanonicalRecurringSeriesEntity>,
    restoreExact: Boolean,
): List<CanonicalRecurringSeriesEntity> {
    val localById = local.associateBy { it.id }
    return incoming.mapNotNull { snapshot ->
        val previous = localById[snapshot.id]
        val freshness = when {
            previous == null -> 1
            snapshot.version != previous.version -> snapshot.version.compareTo(previous.version)
            snapshot.updatedAt != previous.updatedAt -> snapshot.updatedAt.compareTo(previous.updatedAt)
            else -> snapshot.isDeleted.compareTo(previous.isDeleted)
        }
        if (previous != null && snapshot.version < previous.version) return@mapNotNull null

        if (snapshot.kind != RecurringSeriesKind.TASK.name) {
            return@mapNotNull if (freshness > 0) snapshot.toEntity() else null
        }
        require(snapshot.template.isJsonObject) { "Invalid recurring task template for ${snapshot.id}" }
        val incomingTemplate = snapshot.template.asJsonObject
        val incomingIntent = incomingTemplate.readRealizesIntent()
        if (restoreExact || previous == null || previous.kind != snapshot.kind) {
            return@mapNotNull if (freshness > 0) snapshot.toEntity() else null
        }
        val localTemplate = JsonParser.parseString(previous.templateJson).asJsonObject
        val localIntent = localTemplate.readRealizesIntent()

        if (snapshot.version == previous.version && localIntent.isPresent && incomingIntent.isPresent) {
            require(localIntent.defaults == incomingIntent.defaults && localIntent.changes == incomingIntent.changes) {
                "Conflicting Realizes defaults at the same version for task series ${snapshot.id}"
            }
        }
        when {
            freshness < 0 -> null
            freshness > 0 && !incomingIntent.isPresent && localIntent.isPresent ->
                snapshot.copy(
                    template = incomingTemplate.deepCopy().apply(localIntent::writeInto),
                ).toEntity()
            freshness > 0 && localIntent.hasRelated && !incomingIntent.hasRelated ->
                snapshot.copy(template = incomingTemplate.deepCopy().apply {
                    incomingIntent.preserveRelatedFrom(localIntent, this)
                }).toEntity()
            freshness > 0 -> snapshot.toEntity()
            !localIntent.isPresent && incomingIntent.isPresent ->
                // A peer may already have received the same legacy revision without its intent.
                previous.copy(templateJson = localTemplate.apply(incomingIntent::writeInto).toString())
            else -> null
        }
    }
}

private class TaskRealizesIntent(
    private val defaultsJson: JsonElement?,
    private val changesJson: JsonElement?,
) {
    val defaults = defaultsJson?.decodeTaskRealizesDefaults()
    val changes = changesJson?.decodeTaskRealizesChanges().orEmpty()
    val isPresent = defaults != null || changes.isNotEmpty()
    val hasRelated = defaults?.relatedEntities != null || changes.values.any { it.relatedEntities != null }

    // Earlier writers knew themes and priorities but dropped the entity field on a template edit.
    fun preserveRelatedFrom(local: TaskRealizesIntent, template: JsonObject) {
        val empty = RecurringTaskRealizesDefaults()
        local.defaults?.relatedEntities?.let { targets ->
            template.add(TASK_REALIZES_DEFAULTS_KEY, (defaults ?: empty).copy(relatedEntities = targets).toJson())
        }
        var incoming = defaults ?: empty
        var targets = local.defaults?.relatedEntities
        val timeline = JsonObject()
        for (day in (changes.keys + local.changes.keys).sorted()) {
            changes[day]?.let { incoming = it }
            local.changes[day]?.let { targets = it.relatedEntities }
            if (day in changes || targets != null) timeline.add(day, incoming.copy(relatedEntities = targets).toJson())
        }
        if (timeline.size() > 0) template.add(TASK_REALIZES_CHANGES_KEY, timeline)
    }

    fun writeInto(template: JsonObject) {
        defaultsJson?.let { template.add(TASK_REALIZES_DEFAULTS_KEY, it) }
        changesJson?.let { template.add(TASK_REALIZES_CHANGES_KEY, it) }
    }
}

private fun JsonObject.readRealizesIntent(): TaskRealizesIntent =
    TaskRealizesIntent(get(TASK_REALIZES_DEFAULTS_KEY), get(TASK_REALIZES_CHANGES_KEY))
