package com.romankozak.forwardappmobile.core.sync

import com.google.common.truth.Truth.assertThat
import com.romankozak.forwardappmobile.core.data.models.entities.TaskPriority
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayFocusItem
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayFocusType
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayPlan
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayTask
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.context.ContextLogSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.toSnapshot
import com.romankozak.forwardappmobile.data.planning.PlanningSourceRoomFixture
import com.romankozak.forwardappmobile.data.recurrence.CanonicalRecurrenceSnapshotMapper
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MergeLocalDataSourceImplRecurringOccurrenceTest {
    private val localPlan = DayPlan(id = "plan-local", date = 1_786_910_400_000L, createdAt = 1_000L, updatedAt = 1_000L)
    private val peerPlan = localPlan.copy(id = "plan-incoming")

    @Test
    fun `plan remap does not insert live recurring alias beside local tombstone`() =
        assertTaskAlias(localDeleted = true)

    @Test
    fun `plan remap does not insert tombstone recurring alias beside local live occurrence`() =
        assertTaskAlias(localDeleted = false)

    @Test
    fun `plan remap still inserts recurring occurrence from a different series`() =
        assertTaskAlias(localDeleted = true, differentSeries = true)

    @Test
    fun `plan remap does not insert live everyday focus alias beside local tombstone`() =
        assertFocusAlias(localDeleted = true)

    @Test
    fun `plan remap does not insert tombstone everyday focus alias beside local live occurrence`() =
        assertFocusAlias(localDeleted = false)

    @Test
    fun `plan remap still inserts everyday focus from a different recurring key`() =
        assertFocusAlias(localDeleted = true, differentKey = true)

    @Test
    fun `legacy Context logs are ignored after EXECUTION_LOG authority cutover`() = runBlocking {
        PlanningSourceRoomFixture().use { fixture ->
            val db = fixture.db
            createRoomMergeSubject(db).applySnapshotBundle(
                SnapshotBundle(
                    version = 2,
                    logs = listOf(
                        ContextLogSnapshot(
                            id = "legacy-log",
                            contextId = "context-1",
                            timestamp = 1_000L,
                            type = "COMMENT",
                            description = "legacy remote row",
                            details = null,
                            updatedAt = 6_000L,
                            version = 4L,
                            isDeleted = false,
                        ),
                    ),
                ),
            )
            assertThat(db.contextManagementDao().getAllLogs()).isEmpty()
        }
    }

    private fun assertTaskAlias(localDeleted: Boolean, differentSeries: Boolean = false) = runBlocking {
        PlanningSourceRoomFixture().use { fixture ->
            val db = fixture.db
            val dao = db.dayTaskDao()
            val local = DayTask(
                id = "local-task",
                dayPlanId = localPlan.id,
                title = "Recurring task",
                priority = TaskPriority.MEDIUM,
                recurrenceSeriesId = "local-series",
                recurrenceOccurrenceDayKey = "2026-08-16",
                recurrenceSourceSeriesVersion = 1L,
                isDeleted = localDeleted,
                createdAt = 2_000L,
                updatedAt = 3_000L,
                version = 3L,
            )
            val peer = local.copy(
                id = "peer-task",
                dayPlanId = peerPlan.id,
                recurrenceSeriesId = if (differentSeries) "peer-series" else local.recurrenceSeriesId,
                isDeleted = !localDeleted,
                createdAt = 4_000L,
                updatedAt = 4_000L,
                version = 1L,
            )
            db.dayPlanDao().insert(localPlan)
            dao.insertTasks(listOf(local))
            createRoomMergeSubject(db).applySnapshotBundle(
                SnapshotBundle(
                    version = 2,
                    dayPlans = listOf(peerPlan.toSnapshot()),
                    dayTasks = listOf(CanonicalRecurrenceSnapshotMapper.dayTaskSnapshot(peer, peer.toSnapshot())),
                ),
            )
            assertThat(dao.getAllTasksSync().map { it.id })
                .containsExactlyElementsIn(if (differentSeries) listOf(local.id, peer.id) else listOf(local.id))
            assertThat(dao.getTaskById(local.id)?.isDeleted).isEqualTo(localDeleted)
            if (differentSeries) assertThat(dao.getTaskById(peer.id)?.dayPlanId).isEqualTo(localPlan.id)
        }
    }

    private fun assertFocusAlias(localDeleted: Boolean, differentKey: Boolean = false) = runBlocking {
        PlanningSourceRoomFixture().use { fixture ->
            val db = fixture.db
            val dao = db.dayFocusItemDao()
            val local = DayFocusItem(
                id = "local-focus",
                dayPlanId = localPlan.id,
                title = "Everyday focus",
                type = DayFocusType.FOCUS,
                isEveryday = true,
                recurringKey = "local-key",
                isDeleted = localDeleted,
                createdAt = 2_000L,
                updatedAt = 3_000L,
                version = 3L,
            )
            val peer = local.copy(
                id = "peer-focus",
                dayPlanId = peerPlan.id,
                recurringKey = if (differentKey) "peer-key" else local.recurringKey,
                isDeleted = !localDeleted,
                createdAt = 4_000L,
                updatedAt = 4_000L,
                version = 1L,
            )
            db.dayPlanDao().insert(localPlan)
            dao.insertAll(listOf(local))
            createRoomMergeSubject(db).applySnapshotBundle(
                SnapshotBundle(version = 2, dayPlans = listOf(peerPlan.toSnapshot()), dayFocusItems = listOf(peer.toSnapshot())),
            )
            val stored = dao.getAllSync().associateBy { it.id }
            assertThat(stored.keys)
                .containsExactlyElementsIn(if (differentKey) listOf(local.id, peer.id) else listOf(local.id))
            assertThat(stored[local.id]?.isDeleted).isEqualTo(localDeleted)
            if (differentKey) assertThat(stored[peer.id]?.dayPlanId).isEqualTo(localPlan.id)
        }
    }
}
