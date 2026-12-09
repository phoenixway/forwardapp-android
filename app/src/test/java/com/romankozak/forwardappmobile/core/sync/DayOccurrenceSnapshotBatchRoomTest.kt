package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.entities.TaskPriority
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayFocusItem
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayFocusType
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayPlan
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayTask
import com.romankozak.forwardappmobile.core.data.models.sync.CURRENT_PLANNING_FORMAT_VERSION
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.toSnapshot
import com.romankozak.forwardappmobile.data.planning.PlanningSourceRoomFixture
import com.romankozak.forwardappmobile.data.planning.day.toCanonicalDayPlanningScope
import com.romankozak.forwardappmobile.data.planning.day.toCanonicalDayPlanningScopeExtension
import com.romankozak.forwardappmobile.data.planning.day.toSnapshot
import com.romankozak.forwardappmobile.data.planning.toTransportSnapshot
import com.romankozak.forwardappmobile.sync.datasource.SnapshotMergeTimings
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DayOccurrenceSnapshotBatchRoomTest {
    @Test
    fun lateTaskConflictRollsBackEarlierBatchesAndCorrectedRetryCommits() = runBlocking {
        PlanningSourceRoomFixture().use { fixture ->
            val db = fixture.db
            val plan = DayPlan(id = "day", date = 1_786_910_400_000L, createdAt = 1L, updatedAt = 1L, version = 1L)
            db.dayPlanDao().insert(plan)
            val newTasks = List(DAY_MERGE_BATCH_SIZE) { index ->
                DayTask(
                    id = "task-$index", dayPlanId = plan.id, title = "Task $index",
                    priority = TaskPriority.MEDIUM, createdAt = 1L, updatedAt = 1L, version = 1L,
                )
            }
            val newFocus = List(DAY_MERGE_BATCH_SIZE + 1) { index ->
                DayFocusItem(
                    id = "focus-$index", dayPlanId = plan.id, title = "Focus $index", type = DayFocusType.FOCUS,
                    createdAt = 1L, updatedAt = 1L, version = 1L,
                )
            }
            val local = newTasks.first().copy(id = "already-on-device", version = 2L)
            db.dayTaskDao().insertTasks(listOf(local))
            val incoming = SnapshotBundle(
                version = 2,
                planningFormatVersion = CURRENT_PLANNING_FORMAT_VERSION,
                planningScopes = listOf(plan.toCanonicalDayPlanningScope().toTransportSnapshot()),
                planningCommitments = emptyList(),
                dayPlanningScopeExtensions = listOf(plan.toCanonicalDayPlanningScopeExtension().toSnapshot()),
                strategicPlanningScopeExtensions = emptyList(),
                tacticalPlanningScopeExtensions = emptyList(),
                dayPlans = listOf(plan.toSnapshot()),
                dayFocusItems = newFocus.map { it.toSnapshot() },
                dayTasks = newTasks.map { it.toSnapshot() } +
                    local.toSnapshot().copy(realizedDayFocusItemIds = listOf(newFocus.first().id)),
            )
            val subject = createRoomMergeSubject(db)
            val timings = SnapshotMergeTimings()
            val failure = runCatching {
                withContext(timings) { subject.applySnapshotBundle(incoming) }
            }.exceptionOrNull()
            assertEquals(setOf("write"), timings.finish().keys)
            assertTrue(failure?.message.orEmpty(), failure?.message?.contains("divergent DayTask realization") == true)
            assertEquals(listOf(local), db.dayTaskDao().getAllTasksSync())
            assertTrue(db.dayFocusItemDao().getAllSync().isEmpty())

            subject.applySnapshotBundle(incoming.copy(dayTasks = newTasks.map { it.toSnapshot() } + local.toSnapshot()))
            assertEquals((newTasks + local).map { it.id }.toSet(), db.dayTaskDao().getAllTasksSync().map { it.id }.toSet())
            assertEquals(newFocus.map { it.id }.toSet(), db.dayFocusItemDao().getAllSync().map { it.id }.toSet())
        }
    }
}
