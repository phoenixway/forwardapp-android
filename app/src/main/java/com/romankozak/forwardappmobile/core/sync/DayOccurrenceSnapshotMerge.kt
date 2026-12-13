package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toEntity
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayFocusItemSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayTaskSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.toEntity
import com.romankozak.forwardappmobile.data.dao.DayFocusItemDao
import com.romankozak.forwardappmobile.data.dao.DayRecurrenceMergeIdentity
import com.romankozak.forwardappmobile.data.dao.DayTaskDao
import com.romankozak.forwardappmobile.data.recurrence.CanonicalRecurrenceSnapshotMapper
import com.romankozak.forwardappmobile.database.AppDatabase

// Identity queries can bind up to two parameters per key. Stay below SQLite's older 999 limit.
internal const val DAY_MERGE_BATCH_SIZE = 200

internal data class DayOccurrenceMergePlan(
    val tasks: List<DayTaskSnapshot>,
    val focus: List<DayFocusItemSnapshot>,
)

private fun DayRecurrenceMergeIdentity.key() = recurrenceSeriesId to recurrenceOccurrenceDayKey

private suspend fun matchingRecurrenceRows(
    keys: List<Pair<String, String>>,
    find: suspend (List<String>, List<String>) -> List<DayRecurrenceMergeIdentity>,
): List<DayRecurrenceMergeIdentity> = buildList {
    for (batch in keys.distinct().chunked(DAY_MERGE_BATCH_SIZE)) {
        val exactKeys = batch.toHashSet()
        val rows = find(batch.map { it.first }.distinct(), batch.map { it.second }.distinct())
        addAll(rows.filter { it.key() in exactKeys })
    }
}

internal suspend fun AppDatabase.planDayOccurrenceMerge(
    bundle: SnapshotBundle,
    tasks: List<DayTaskSnapshot>,
    focus: List<DayFocusItemSnapshot>,
    validPlanIds: Set<String>,
    legacyPlanRemap: Map<String, String>,
    taskDao: DayTaskDao,
    focusDao: DayFocusItemDao,
): DayOccurrenceMergePlan {
    require(tasks.mapTo(hashSetOf()) { it.id }.size == tasks.size) { "Duplicate DayTask identity in snapshot" }
    require(focus.mapTo(hashSetOf()) { it.id }.size == focus.size) { "Duplicate DayFocusItem identity in snapshot" }
    check(bundle.recurringTasks.isEmpty()) { "Legacy recurrence-v1 recurringTasks payload is not supported by canonical sync" }
    check(tasks.none { task ->
        task.recurringTaskId != null || task.nextOccurrenceTime != null || task.id.startsWith("recurring-task-instance-") ||
            (task.id.startsWith("recurrence:TASK:") && task.recurrence == null)
    }) { "Legacy recurrence-v1 DayTask payload is not supported by canonical sync" }

    val localTasks = matchingRecurrenceRows(tasks.mapNotNull { task ->
        task.recurrence?.let { it.seriesId to it.occurrenceDayKey }
    }, taskDao::findRecurrenceMergeIdentities)
    val localFocus = matchingRecurrenceRows(focus.mapNotNull { item ->
        item.recurrence?.let { it.seriesId to it.occurrenceDayKey }
    }, focusDao::findRecurrenceMergeIdentities)

    if (tasks.any { it.recurrence != null } || focus.any { it.recurrence != null }) {
        val personalDays = dayPlanningScopeExtensionDao().getAll().filter { it.localDate != null }.map { it.scopeId } +
            bundle.dayPlanningScopeExtensions.orEmpty().filter { it.localDate != null }.map { it.scopeId }
        requirePersonalDayRecurrenceOwners(personalDays.toSet(), tasks, focus, localTasks, localFocus)
    }

    val localTaskIdsByOccurrence = localTasks.groupBy({ it.key() }, { it.id })
    val localFocusIdsByOccurrence = localFocus.groupBy({ it.key() }, { it.id })
    val remappedFocusIds = bundle.dayFocusItems.filter { it.dayPlanId in legacyPlanRemap }.mapTo(hashSetOf()) { it.id }
    val legacyKeys = focus.mapNotNull { item ->
        item.recurringKey?.takeIf { item.recurrence == null && item.id in remappedFocusIds }
            ?.let { item.dayPlanId to it }
    }.distinct()
    val legacyFocusIds = buildList {
        for (batch in legacyKeys.chunked(DAY_MERGE_BATCH_SIZE)) {
            val rows = focusDao.findLegacyMergeIdentities(batch.map { it.first }.distinct(), batch.map { it.second }.distinct())
            val exactKeys = batch.toHashSet()
            addAll(rows.filter { (it.dayPlanId to it.recurringKey) in exactKeys })
        }
    }.groupBy({ it.dayPlanId to it.recurringKey }, { it.id })

    val candidateFocus = focus.filter { item ->
        if (item.dayPlanId !in validPlanIds) return@filter false
        val recurrence = item.recurrence
        val aliases = when {
            recurrence != null -> localFocusIdsByOccurrence[recurrence.seriesId to recurrence.occurrenceDayKey]
            item.id in remappedFocusIds -> item.recurringKey?.let { legacyFocusIds[item.dayPlanId to it] }
            else -> null
        }
        aliases.orEmpty().none { it != item.id }
    }
    val focusWinners = buildList {
        for (batch in candidateFocus.asSequence().chunked(DAY_MERGE_BATCH_SIZE)) {
            val local = focusDao.findMergeRevisions(batch.map { it.id }).associateBy { it.id }
            batch.filterTo(this) { item ->
                val previous = local[item.id] ?: return@filterTo true
                val previousTime = previous.updatedAt ?: Long.MIN_VALUE
                when {
                    item.version != previous.version -> item.version > previous.version
                    item.updatedAt != previousTime -> item.updatedAt > previousTime
                    else -> item.isDeleted && !previous.isDeleted
                }
            }
        }
    }

    val candidateTasks = tasks.filter { task ->
        if (task.dayPlanId !in validPlanIds) return@filter false
        val recurrence = task.recurrence ?: return@filter true
        localTaskIdsByOccurrence[recurrence.seriesId to recurrence.occurrenceDayKey].orEmpty().none { it != task.id }
    }
    val goals = bundle.goals.mapTo(hashSetOf()) { it.id }
    candidateTasks.mapNotNull { it.goalId }.distinct().filterNot(goals::contains).chunked(DAY_MERGE_BATCH_SIZE)
        .forEach { goals.addAll(goalDao().findExistingIdsForMerge(it)) }
    val activities = bundle.activityRecords.mapTo(hashSetOf()) { it.id }
    candidateTasks.mapNotNull { it.activityRecordId }.distinct().filterNot(activities::contains).chunked(DAY_MERGE_BATCH_SIZE)
        .forEach { activities.addAll(activityRecordDao().findExistingIdsForMerge(it)) }

    return DayOccurrenceMergePlan(
        tasks = candidateTasks.map { task ->
            val goal = task.goalId?.takeIf(goals::contains)
            val activity = task.activityRecordId?.takeIf(activities::contains)
            if (goal == task.goalId && activity == task.activityRecordId) task
            else task.copy(goalId = goal, activityRecordId = activity)
        },
        focus = focusWinners,
    )
}

internal suspend fun DayTaskDao.applySnapshotBatches(tasks: List<DayTaskSnapshot>) {
    for (batch in tasks.asSequence().chunked(DAY_MERGE_BATCH_SIZE)) {
        val existing = findTasksForMerge(batch.map { it.id }).associateBy { it.id }
        insertTasks(batch.mapNotNull { snapshot ->
            val local = existing[snapshot.id]
            val merged = mergeDayTaskRealizations(local, snapshot,
                CanonicalRecurrenceSnapshotMapper.dayTaskEntity(snapshot, snapshot.toEntity()))
            // REPLACE of an unchanged row would create another outgoing change on every full round.
            merged.takeUnless { local != null && it.toCanonicalDaySnapshot() == local.toCanonicalDaySnapshot() }
        })
    }
}

internal suspend fun DayFocusItemDao.applySnapshotBatches(items: List<DayFocusItemSnapshot>) {
    for (batch in items.asSequence().chunked(DAY_MERGE_BATCH_SIZE)) {
        insertAll(batch.map { snapshot ->
            CanonicalRecurrenceSnapshotMapper.dayFocusItemEntity(snapshot, snapshot.toEntity())
        })
    }
}
