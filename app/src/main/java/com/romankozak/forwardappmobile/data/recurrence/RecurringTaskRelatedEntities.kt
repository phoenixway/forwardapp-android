package com.romankozak.forwardappmobile.data.recurrence

import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayTask
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.TaskRealizesOverride
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.TaskRealizesTargetOverrides
import com.romankozak.forwardappmobile.core.data.models.entities.planning.*
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningReferenceRepository
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.shared.core.domain.recurrence.changeRealizesFrom
import com.romankozak.forwardappmobile.shared.core.domain.recurrence.realizesOn
import com.romankozak.forwardappmobile.shared.core.models.recurrence.RecurringTaskRelatedEntity
import com.romankozak.forwardappmobile.shared.core.models.recurrence.RecurringTaskSeries
import com.romankozak.forwardappmobile.shared.core.models.recurrence.RecurringTaskSourceKind

/** Called inside the reference command transaction, including create-and-attach. */
internal suspend fun AppDatabase.editTaskRelated(
    references: CanonicalPlanningReferenceRepository,
    taskId: String,
    target: PlanningReferenceTarget,
    forward: Boolean,
    selected: Boolean,
) {
    val task = requireNotNull(dayTaskDao().getTaskById(taskId)?.takeUnless { it.isDeleted })
    val now = System.currentTimeMillis()
    val seriesId = task.recurrenceSeriesId
    val owner = PlanningReferenceOwner(PlanningReferenceOwnerKind.DAY_TASK, taskId)
    if (!selected) {
        val row = planningReferenceDao().getForOwner(owner.kind.name, taskId).single {
            !it.isDeleted && it.role == PlanningReferenceRole.RELATED.name &&
                it.targetKind == target.kind.name && it.targetId == target.id
        }
        references.remove(row.id, row.version, now)
    }
    if (seriesId == null) {
        require(!forward)
        if (selected) references.attach(owner, target, now = now)
        return
    }

    val dao = canonicalRecurringSeriesDao()
    val series = requireNotNull(dao.getById(seriesId)?.toCanonicalSeries() as? RecurringTaskSeries)
    require(!series.isDeleted)
    val day = requireNotNull(task.recurrenceOccurrenceDayKey)
    val entity = RecurringTaskRelatedEntity(RecurringTaskSourceKind.valueOf(target.kind.name), target.id)
    val template = if (forward) series.template.changeRealizesFrom(day) { defaults ->
        val targets = defaults.relatedEntities.orEmpty()
        defaults.copy(relatedEntities = if (selected) targets + entity else targets - entity)
    } else series.template
    val seriesChanged = template != series.template
    if (seriesChanged) {
        dao.update(series.copy(template = template, updatedAt = now, syncedAt = null, version = series.version + 1).toAndroidEntity())
    }

    val inherited = entity in template.realizesOn(day)?.relatedEntities.orEmpty()
    if (selected && !inherited) references.attach(owner, target, now = now)
    val occurrences = if (forward) dao.getTaskOccurrencesForSeries(seriesId) else listOf(task)
    for (occurrence in occurrences) {
        val date = occurrence.recurrenceOccurrenceDayKey ?: continue
        if (occurrence.isDeleted || date < day) continue
        val current = occurrence.realizesOverride ?: TaskRealizesOverride()
        val previous = current.related
        val intent = if (occurrence.id == taskId) {
            val excluded = if (!selected && inherited) previous.excluded + entity.key else previous.excluded - entity.key
            previous.copy(excluded = excluded)
        } else previous
        val updated = reconcileTaskRelated(references, occurrence, template.realizesOn(date)?.relatedEntities.orEmpty(), intent, now)
        // A reference-only edit must not make clean occurrences look like custom content on the next Save.
        val advance = seriesChanged && occurrence.recurrenceSourceSeriesVersion == series.version
        if (updated != previous || advance) {
            dayTaskDao().update(occurrence.copy(
                realizesOverride = if (updated != previous) current.copy(related = updated) else occurrence.realizesOverride,
                recurrenceSourceSeriesVersion = if (advance) series.version + 1 else occurrence.recurrenceSourceSeriesVersion,
                updatedAt = now, syncedAt = null, version = occurrence.version + 1,
            ))
        }
    }
}

/** Only inherited RELATED edges follow removals. Existing local edges and SOURCE keep their own lifecycle. */
internal suspend fun AppDatabase.reconcileTaskRelated(
    references: CanonicalPlanningReferenceRepository,
    task: DayTask,
    defaults: Set<RecurringTaskRelatedEntity>,
    overrides: TaskRealizesTargetOverrides,
    now: Long,
): TaskRealizesTargetOverrides {
    if (defaults.isEmpty() && overrides.inheritedLinks.isEmpty()) return overrides
    val owner = PlanningReferenceOwner(PlanningReferenceOwnerKind.DAY_TASK, task.id)
    val live = planningReferenceDao().getForOwner(owner.kind.name, owner.id)
        .filter { !it.isDeleted && it.role == PlanningReferenceRole.RELATED.name }
        .associateBy { "${it.targetKind}:${it.targetId}" }
    val desired = defaults.filterNot { it.key in overrides.excluded }.associateBy { it.key }
    for (key in overrides.inheritedLinks.keys - desired.keys) {
        live[key]?.let { references.remove(it.id, it.version, now) }
    }
    val inherited = mutableMapOf<String, String>()
    for ((key, entity) in desired) {
        val row = live[key]
        if (row != null) {
            if (key in overrides.inheritedLinks) inherited[key] = row.id
            continue
        }
        val target = PlanningReferenceTarget(PlanningReferenceTargetKind.valueOf(entity.kind.name), entity.id)
        if (references.targetExists(target, live = true)) {
            inherited[key] = references.attach(owner, target, now = now, initialCreatedAt = task.createdAt.coerceAtLeast(0))
        }
    }
    return overrides.copy(inheritedLinks = inherited)
}

/** Independently prepared days can differ in the time a derived reference was written. */
internal suspend fun AppDatabase.isInheritedTaskRelated(row: PlanningReferenceEntity): Boolean {
    if (row.isDeleted || row.role != PlanningReferenceRole.RELATED.name ||
        row.ownerKind != PlanningReferenceOwnerKind.DAY_TASK.name) return false
    val task = dayTaskDao().getTaskById(row.ownerId) ?: return false
    return !task.isDeleted && task.recurrenceSeriesId != null &&
        task.realizesOverride?.related?.inheritedLinks?.get("${row.targetKind}:${row.targetId}") == row.id
}
