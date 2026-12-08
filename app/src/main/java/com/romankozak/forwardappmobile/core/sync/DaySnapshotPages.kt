package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayFocusItem
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayPlan
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayTask
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.toSnapshot
import com.romankozak.forwardappmobile.data.dao.DayFocusItemDao
import com.romankozak.forwardappmobile.data.dao.DayPlanDao
import com.romankozak.forwardappmobile.data.dao.DayTaskDao
import com.romankozak.forwardappmobile.data.recurrence.CanonicalRecurrenceSnapshotMapper
import com.romankozak.forwardappmobile.sync.datasource.WifiDaySnapshotRows
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

internal const val DAY_SNAPSHOT_PAGE_SIZE = 100

internal fun DayTask.toCanonicalDaySnapshot() = CanonicalRecurrenceSnapshotMapper.dayTaskSnapshot(this, toSnapshot())
internal fun DayFocusItem.toCanonicalDaySnapshot() = CanonicalRecurrenceSnapshotMapper.dayFocusItemSnapshot(this, toSnapshot())

internal fun wifiDaySnapshotRows(plans: DayPlanDao, focus: DayFocusItemDao, tasks: DayTaskDao) =
    WifiDaySnapshotRows(
        plans = snapshotPages(plans::loadSnapshotPage, DayPlan::id, DayPlan::toSnapshot),
        focusItems = snapshotPages(focus::loadSnapshotPage, DayFocusItem::id, DayFocusItem::toCanonicalDaySnapshot),
        tasks = snapshotPages(tasks::loadSnapshotPage, DayTask::id, DayTask::toCanonicalDaySnapshot),
    )

private fun <Row, Snapshot> snapshotPages(
    load: suspend (afterId: String?, limit: Int) -> List<Row>,
    id: (Row) -> String,
    snapshot: (Row) -> Snapshot,
): Flow<Snapshot> = flow {
    var afterId: String? = null
    do {
        val page = load(afterId, DAY_SNAPSHOT_PAGE_SIZE)
        for (row in page) emit(snapshot(row))
        afterId = page.lastOrNull()?.let(id)
    } while (page.size == DAY_SNAPSHOT_PAGE_SIZE)
}
