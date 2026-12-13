package com.romankozak.forwardappmobile.core.sync

import android.database.Cursor
import com.google.gson.stream.JsonWriter
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toEntity
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.toEntity
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayFocusItemSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayTaskSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.RecurrenceOriginSnapshot
import com.romankozak.forwardappmobile.data.recurrence.CanonicalRecurrenceSnapshotMapper
import com.romankozak.forwardappmobile.data.recurrence.capturePriorityCreation
import com.romankozak.forwardappmobile.data.recurrence.captureTaskCreation
import com.romankozak.forwardappmobile.data.recurrence.recordTaskCarry
import com.romankozak.forwardappmobile.data.recurrence.recordTaskDetachment
import com.romankozak.forwardappmobile.data.recurrence.verifiedRecurrenceDay
import com.romankozak.forwardappmobile.shared.core.domain.recurrence.recurrenceOccurrenceId
import com.romankozak.forwardappmobile.shared.core.domain.recurrence.recurrenceRuleMatchesDay
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.shared.core.domain.recurrence.recurringSeriesMatchesDay
import com.romankozak.forwardappmobile.shared.core.models.recurrence.RecurringSeriesKind

// Independent keyed materializations can have different wall clocks on their first revision.
private fun DayTaskSnapshot.proof() = dayFingerprint(if (recurrence != null && version == 1L) copy(updatedAt = createdAt) else this)
private fun DayFocusItemSnapshot.proof() =
    dayFingerprint(if (recurrence != null && version == 1L) copy(updatedAt = createdAt) else this)

private suspend fun AppDatabase.originProof(
    id: String, plan: String, deleted: Boolean, origin: RecurrenceOriginSnapshot?, kind: RecurringSeriesKind,
): String {
    val key = requireNotNull(origin)
    val series = canonicalRecurringSeriesDao().getById(key.seriesId)?.copy(syncedAt = null)?.toSnapshot()
        ?: throw WorkspaceFullRequired("Missing recurrence master")
    // Authored conversions and split replacements use their actual creation time.
    // The canonical tuple and verified Day still have to agree on both peers.
    val master = series.checkpointSeries()
    val scheduled = if (deleted) recurrenceRuleMatchesDay(master.rule, master.startDayKey, key.occurrenceDayKey)
        else !series.isDeleted && recurringSeriesMatchesDay(master, key.occurrenceDayKey)
    requireWorkspaceCoverage(scheduled && series.kind == kind.name &&
        key.sourceSeriesVersion in 1..series.version && dayPlanDao().getPlanById(plan)?.isDeleted == false &&
        id == recurrenceOccurrenceId(kind, key.seriesId, key.occurrenceDayKey) &&
        verifiedRecurrenceDay(plan)?.date?.toString() == key.occurrenceDayKey) { "Unverified occurrence owner" }
    val ids = listOf(key.seriesId)
    val dates = listOf(key.occurrenceDayKey)
    val existing = if (kind == RecurringSeriesKind.TASK) dayTaskDao().findRecurrenceMergeIdentities(ids, dates)
        else dayFocusItemDao().findRecurrenceMergeIdentities(ids, dates)
    requireWorkspaceCoverage(existing.all { it.id == id && it.dayPlanId == plan }) { "Ambiguous occurrence identity" }
    return dayFingerprint(series)
}

internal suspend fun AppDatabase.taskProof(task: DayTaskSnapshot): String? {
    requireWorkspaceCoverage(task.version >= 0 && (task.recurrence == null || task.version > 0) && task.projectId == null &&
        task.goalId == null && task.activityRecordId == null && task.entityId == null &&
        task.linkedProjectIds.isNullOrEmpty() && task.linkedAttachmentIds.isNullOrEmpty() &&
        task.recurringTaskId == null && task.nextOccurrenceTime == null) { "Task has external dependencies" }
    if (task.recurrence == null) {
        requireWorkspaceCoverage(task.realizesOverride == null && verifiedRecurrenceDay(task.dayPlanId) != null &&
            dayPlanDao().getPlanById(task.dayPlanId)?.isDeleted == false) { "Unsupported one-off task" }
        if (!task.isDeleted) checkPriorityLinks(task.dayPlanId,
            DayTaskLinks(requireNotNull(task.realizedDayFocusItemIds), null), false)
        return dayFingerprint(listOf(task.id, task.dayPlanId, task.createdAt.toString()))
    }
    if (!task.isDeleted) {
        checkPriorityLinks(task.dayPlanId, DayTaskLinks(requireNotNull(task.realizedDayFocusItemIds), task.realizesOverride), true)
    }
    return originProof(task.id, task.dayPlanId, task.isDeleted, task.recurrence, RecurringSeriesKind.TASK)
}

private suspend fun AppDatabase.priorityProof(item: DayFocusItemSnapshot): String? {
    requireWorkspaceCoverage(item.version > 0 && item.syncedAt == null &&
        item.relatedLinks.isEmpty() && item.recurringKey == null && !item.isEveryday && item.type in setOf("FOCUS", "RESPONSIBILITY")) {
        "Priority needs full merge"
    }
    if (item.recurrence == null) {
        requireWorkspaceCoverage(item.budgetPercent?.let { it in 0..100 } != false) { "Invalid priority budget" }
        requireWorkspaceCoverage(verifiedRecurrenceDay(item.dayPlanId) != null &&
            dayPlanDao().getPlanById(item.dayPlanId)?.isDeleted == false) { "Missing standalone priority Day" }
        return null
    }
    return originProof(item.id, item.dayPlanId, item.isDeleted, item.recurrence, RecurringSeriesKind.valueOf(item.type))
}

private fun Cursor.priorTask(next: DayTaskSnapshot): String? {
    if (isNull(2)) return null
    val links = DayTaskLinks.prior(getString(4), getString(5))
    return next.copy(isDeleted = getInt(15) != 0, title = getString(0), notes = getString(1), version = getLong(2),
        updatedAt = if (isNull(3)) next.createdAt else getLong(3),
        realizedDayFocusItemIds = links.ids, realizesOverride = links.overrides,
        recurrence = next.recurrence?.copy(sourceSeriesVersion = getLong(6)),
        description = getString(7), taskType = getString(8), priority = getString(9),
        estimatedDurationMinutes = if (isNull(10)) null else getLong(10), executionStrictness = getString(11),
        points = getInt(12), order = getLong(16),
        status = getString(19), completed = getInt(22) != 0,
        completedAt = if (isNull(23)) null else getLong(23),
        scheduledTime = if (isNull(17)) null else getLong(17),
        dueTime = if (isNull(18)) null else getLong(18)).proof()
}

private fun Cursor.priorFocus(next: DayFocusItemSnapshot): String? {
    if (isNull(2)) return null
    return next.copy(isDeleted = getInt(15) != 0, title = getString(0), notes = getString(1), version = getLong(2),
        updatedAt = if (isNull(3)) next.createdAt else getLong(3),
        recurrence = next.recurrence?.copy(sourceSeriesVersion = getLong(6)),
        order = getLong(16), type = getString(24),
        budgetPercent = if (isNull(13)) null else getInt(13)).proof()
}

internal suspend fun AppDatabase.writeOccurrence(
    family: String, id: String, after: Long, json: JsonWriter, detachedFrom: String?, detachedTo: String?,
    carrySource: String?, authored: Boolean, inserted: Boolean, completion: Boolean,
    linkedTasks: () -> List<String>,
) {
    json.beginObject().name("family").value(family).name("id").value(id)
    if (family == "day_tasks") {
        val task = requireNotNull(dayTaskDao().getTaskById(id)).toCanonicalDaySnapshot()
        if (completion) requireProgressInSuffix(task.dayPlanId, after)
        if (detachedTo != null) json.name("detachedTo").value(detachedTo)
        if (authored) {
            require(inserted && detachedFrom == null && detachedTo == null && carrySource == null)
            task.requireAuthoredTask()
        } else if (carrySource != null) {
            require(detachedFrom == null && detachedTo == null)
            requireTaskCarry(carrySource, task)
            json.name("carrySource").value(carrySource)
        } else if (detachedFrom != null) {
            requireDetachment(detachedFrom, task)
            json.name("detachedFrom").value(detachedFrom)
        } else {
            requireWorkspaceCoverage(task.recurrence != null || !inserted) { "Unmarked standalone insert" }
        }
        val series = taskProof(task)
        requireDayReferences(DayReferenceOwner("DAY_TASK", id))
        if (authored) json.name("creation").value(taskCreationResult(task))
        if (carrySource != null) json.name("result").value(taskWithCompositionResult(id))
        if (detachedFrom != null) json.name("result").value(detachmentResult(task.dayPlanId, detachedFrom, id))
        writeDayPredecessors(json, after, family, id) { it.priorTask(task) }
        json.writeCheckpointImage(task, series)
    } else {
        check(family == "day_focus_items")
        val focus = requireNotNull(dayFocusItemDao().getByIdForCanonicalRecurrenceSync(id))
            .copy(syncedAt = null).toCanonicalDaySnapshot()
        val series = priorityProof(focus)
        requireDayReferences(DayReferenceOwner("DAY_FOCUS", id))
        if (focus.recurrence == null && inserted) {
            requireWorkspaceCoverage(authored) { "Unmarked priority insert" }
            json.name("creation").value(priorityCreationResult(focus, linkedTasks()))
        }
        writeDayPredecessors(json, after, family, id) { it.priorFocus(focus) }
        json.writeCheckpointImage(focus, series)
    }
}

internal suspend fun AppDatabase.applyOccurrence(
    row: Map<String, Any?>, family: String, id: String, detachments: DetachmentAdmission, inserts: StandaloneTaskAdmission,
    priorities: StandalonePriorityAdmission, progress: ProgressAdmission,
): String {
    val previous = row.required<Set<*>>("previous")
    val series = row["series"]
    if (family == "day_tasks") {
        val from = if ("detachedFrom" in row) row.required<String>("detachedFrom") else null
        val to = if ("detachedTo" in row) row.required<String>("detachedTo") else null
        val creation = if ("creation" in row) row.required<String>("creation") else null
        val source = if ("carrySource" in row) row.required<String>("carrySource") else null
        val result = if (from != null || source != null) row.required<String>("result") else null
        val image = when {
            creation != null -> row - "creation"
            source != null -> row - "carrySource" - "result"
            from != null -> row - "detachedFrom" - "result"
            else -> row
        }
        val next = (image - "detachedTo").checkpointImage(DayTaskSnapshot::class.java)
        require(next.id == id)
        requireWorkspaceCoverage(taskProof(next) == series) { "Different task series" }
        val dao = dayTaskDao()
        val local = dao.getTaskById(id)
        val current = local?.toCanonicalDaySnapshot()
        if (current != null || creation != null) progress.checkTaskChange(current, next)
        when {
            source != null || creation != null -> {
                require(from == null && to == null && null in previous)
                if (source != null) requireTaskCarry(source, next) else next.requireAuthoredTask()
                require(current == null || current == next || current.proof() in previous) {
                    if (source != null) "Conflicting task carry" else "Conflicting task creation"
                }
                inserts.expect(next, creation ?: requireNotNull(result), source != null)
            }
            from == null && to == null && next.recurrence == null && !next.isDeleted ->
                next.requireStandaloneRevision(current, previous)
            else -> detachments.checkTask(this, next, current, previous, from, to, result)
        }
        if (current?.proof() == next.proof()) return next.dayPlanId
        if (to != null || from != null) require(current?.proof() in previous) { "Conflicting task detachment" }
        requireWorkspaceCoverage(current?.proof() in previous && (current == null ||
            (current.createdAt == next.createdAt && current.version < next.version && current.dayPlanId == next.dayPlanId &&
                current.recurrence?.seriesId == next.recurrence?.seriesId && !current.isDeleted))) {
            "Occurrence predecessor differs"
        }
        val entity = CanonicalRecurrenceSnapshotMapper.dayTaskEntity(next, next.toEntity())
        val merged = mergeDayTaskRealizations(local, next, entity)
        requireWorkspaceCoverage(merged.toCanonicalDaySnapshot() == next) { "Task needs canonical merge" }
        if (creation != null && local == null) {
            captureTaskCreation { dao.insert(merged); merged }
        } else {
            dao.insert(merged)
        }
        if (source != null && local == null) recordTaskCarry(source, id)
        if (from != null) recordTaskDetachment(from, id)
        check(dao.getTaskById(id)?.toCanonicalDaySnapshot() == next)
        return next.dayPlanId
    }
    require(family == "day_focus_items")
    val creation = if ("creation" in row) row.required<String>("creation") else null
    val next = (row - "creation").checkpointImage(DayFocusItemSnapshot::class.java)
    require(next.id == id)
    requireWorkspaceCoverage(priorityProof(next) == series) { "Different priority series" }
    val dao = dayFocusItemDao()
    val current = dao.getByIdForCanonicalRecurrenceSync(id)?.copy(syncedAt = null)?.toCanonicalDaySnapshot()
    if (creation != null) {
        require(next.recurrence == null && null in previous)
        priorities.expect(next, creation)
    } else if (next.recurrence == null) {
        require(null !in previous && current != null) { "Unproven standalone priority" }
    }
    if (current?.proof() == next.proof()) return next.dayPlanId
    if (next.recurrence == null && current != null) {
        require(current.proof() in previous) { "Conflicting priority revision" }
        current.requireStandalonePriorityEdit(next)
    }
    requireWorkspaceCoverage(current?.proof() in previous && (current == null ||
        (current.createdAt == next.createdAt && current.version < next.version && current.dayPlanId == next.dayPlanId &&
            (next.recurrence == null || current.type == next.type) && current.recurrence?.seriesId == next.recurrence?.seriesId && !current.isDeleted))) {
        "Priority occurrence predecessor differs"
    }
    val entity = CanonicalRecurrenceSnapshotMapper.dayFocusItemEntity(next, next.toEntity())
    require(entity.toCanonicalDaySnapshot() == next)
    if (creation != null && current == null) {
        capturePriorityCreation { dao.insert(entity); entity }
    } else {
        dao.insert(entity)
    }
    check(dao.getByIdForCanonicalRecurrenceSync(id)?.toCanonicalDaySnapshot() == next)
    return next.dayPlanId
}
