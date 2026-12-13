package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.entities.TaskPriority
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayTask
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.TaskExecutionStrictness
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.*
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningReferenceRepository
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningRepository
import com.romankozak.forwardappmobile.data.planning.day.PlanningDaySourceWriter
import com.romankozak.forwardappmobile.data.planning.day.dayTaskParticipationId
import com.romankozak.forwardappmobile.data.recurrence.*
import com.romankozak.forwardappmobile.shared.core.models.recurrence.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

abstract class WifiRecurringTaskFixture : WifiDayCheckpointFixture() {
    internal val daily = RecurrenceRule(RecurrenceFrequency.DAILY, 1, null)
    internal val orientation = RecurringTaskPlanningSource(RecurringTaskSourceKind.ORIENTATION, "o")

    internal val WifiTestNode.writer get() = PlanningDaySourceWriter(db, CanonicalPlanningReferenceRepository(db),
        CanonicalPlanningRepository(db, db.planningDao(), db.dayPlanningScopeExtensionDao(),
            db.tacticalPlanningScopeExtensionDao()))

    internal fun WifiTestNode.materializer() =
        CanonicalRecurrenceMaterializationAdapter(db, Dispatchers.Unconfined, recurrencePlanningSources(db))

    internal fun WifiTestNode.author() =
        CanonicalTaskRecurrenceAuthoringAdapter(db, materializer(), recurrencePlanningSources(db))

    internal suspend fun WifiTestNode.create(source: RecurringTaskPlanningSource?, order: Long? = null) =
        author().createSeriesForPlan(day.scopeId, "Daily", null, null, null, null, emptyList(), emptyList(),
            TaskPriority.MEDIUM, null, 0, TaskExecutionStrictness.NORMAL, daily,
            scheduledTime = order?.let { day.start + 1000 }, dueTime = order?.let { day.start + 2000 },
            order = order, planningSource = source)

    internal suspend fun WifiTestNode.member(task: DayTask) =
        requireNotNull(db.planningDao().getCommitment(dayTaskParticipationId(task.id).value))
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class WifiTaskParticipationRoomTest : WifiRecurringTaskFixture() {
    @Test fun authoredOrderNewDayStatusAndStopAgreeWithIndexedMerge() = runBlocking {
        peers { a, b ->
            a.seed(0)
            a.orientation()
            assertTrue(delivered(a, b).isFullRoomImage)
            val task = a.create(orientation, -12)
            assertFalse("author", delivered(a, b).isFullRoomImage)
            assertEquals(task, b.db.dayTaskDao().getTaskById(task.id))
            assertEquals(orientation, recurrencePlanningSources(b.db).source(task.id))
            assertEquals(-12L, b.member(task).commitmentOrder)
            val next = a.tomorrow(a.materializer())
            val future = a.db.dayTaskDao().getTasksForDayIncludingDeletedSync(next).single()
            assertFalse("future", delivered(a, b).isFullRoomImage)
            assertEquals(orientation, recurrencePlanningSources(b.db).source(future.id))
            assertEquals(next, b.member(future).scopeId)
            val current = a.member(task)
            val edit = current.copy(version = current.version + 1, status = "ACTIVE", priorityLevel = "HIGH",
                updatedAt = System.currentTimeMillis())
            a.db.planningDao().upsertCommitment(edit)
            assertFalse("participation", delivered(a, b).isFullRoomImage)
            assertEquals(edit, b.member(task))
            a.author().stopSeriesFromOccurrence(future)
            assertFalse("stop", delivered(a, b).isFullRoomImage)
            assertTrue(b.member(future).isDeleted)
            assertFalse(b.member(task).isDeleted)
            assertNull(recurrencePlanningSources(b.db).source(future.id))
            compareFullMerge(a, b)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun explicitSourceRemovalDoesNotDeleteParticipationOrRepairItself() = runBlocking {
        peers { a, b ->
            a.seed(0)
            a.orientation()
            val task = a.create(orientation)
            assertTrue(delivered(a, b).isFullRoomImage)
            val initial = b.member(task)
            val source = a.db.planningReferenceDao().getAll().single()
            CanonicalPlanningReferenceRepository(a.db).remove(source.id, source.version)
            assertFalse(delivered(a, b).isFullRoomImage)
            b.materializer().materializeForPlan(day.scopeId, System.currentTimeMillis())
            assertNull(recurrencePlanningSources(b.db).source(task.id))
            assertEquals(initial, b.member(task))
            compareFullMerge(a, b)
        }
    }

    @Test fun conversionAndSplitMoveOwnershipAndPreservePriority() = runBlocking {
        peers { a, b ->
            a.seed(1)
            a.orientation()
            val original = requireNotNull(a.db.dayTaskDao().getTaskById("t0"))
            recurrencePlanningSources(a.db).materialize(original, orientation, 3000)
            val initial = a.member(original)
            a.db.planningDao().upsertCommitment(initial.copy(priorityLevel = "HIGH", version = 2, updatedAt = 4000))
            assertTrue(delivered(a, b).isFullRoomImage)
            val series = a.author().convertOneOffToSeries(original, "Daily", null, null, null, null,
                emptyList(), emptyList(), TaskPriority.MEDIUM, null, 0, TaskExecutionStrictness.NORMAL, daily)
            assertFalse("conversion", delivered(a, b).isFullRoomImage)
            assertTrue(b.member(original).isDeleted)
            assertEquals("HIGH", b.member(series).priorityLevel)
            val next = a.author().splitSeriesFromOccurrence(series, "Alternate", null, null, null, null,
                emptyList(), emptyList(), TaskPriority.MEDIUM, null, 0, TaskExecutionStrictness.NORMAL,
                daily.copy(interval = 2))
            assertFalse("split", delivered(a, b).isFullRoomImage)
            assertTrue(b.member(series).isDeleted)
            assertEquals("HIGH", b.member(next).priorityLevel)
            assertEquals(next.id, b.db.planningReferenceDao().getAll().single { !it.isDeleted }.ownerId)
            assertEquals(next.id, b.db.planningDao().getAllCommitments().single { !it.isDeleted }.provenanceSourceId)
            compareFullMerge(a, b)
        }
    }

    @Test fun aspectAndWorkspaceAreSourcesWithoutParticipation() = runBlocking {
        peers { a, b ->
            a.seed(0)
            a.db.orientationDao().upsertManagedSubjects(listOf(
                ManagedSubjectEntity("s", "ASPECT", "Aspect", null, 1, 1, null, false, 1)))
            a.db.orientationDao().upsertAspects(listOf(AspectEntity("s", null, 7, false)))
            a.db.workspaceDao().upsert(listOf(WorkspaceEntity("w", "Initial", null, null, 1, 1, null, false, 1,
                "STANDALONE", null)))
            assertTrue(delivered(a, b).isFullRoomImage)
            val aspect = RecurringTaskPlanningSource(RecurringTaskSourceKind.ASPECT, "s")
            val workspace = RecurringTaskPlanningSource(RecurringTaskSourceKind.WORKSPACE, "w")
            val first = a.create(aspect)
            val second = a.create(workspace)
            a.tomorrow(a.materializer())
            assertFalse(delivered(a, b).isFullRoomImage)
            val refs = recurrencePlanningSources(b.db)
            assertEquals(aspect, refs.source(first.id))
            assertEquals(workspace, refs.source(second.id))
            assertEquals(4, b.db.planningReferenceDao().getAll().size)
            assertTrue(b.db.planningDao().getAllCommitments().isEmpty())
            compareFullMerge(a, b)
        }
    }

    @Test fun independentDaysConvergeAcrossThreePeersAndRelayRemoval() = runBlocking {
        peers { a, b ->
            WifiTestNode.open(context, prefix + "C", true).use { c ->
                val cId = wifiTestIdentity(tmp.root, "c")
                val bc = bId.confirm(cId.certificate)
                val cb = cId.confirm(bId.certificate)
                suspend fun forward() = exchange(b, c, bc, cb)
                suspend fun back() = exchange(c, b, cb, bc)
                fun full(result: WifiPreferenceRound) = (result as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage
                a.seed(0)
                a.orientation()
                a.create(orientation)
                assertTrue(full(round(a, b)))
                assertTrue(full(round(b, a, reverse = true)))
                assertTrue(full(forward()))
                assertTrue(full(back()))
                val plan = a.tomorrow(a.materializer(), 6000L)
                b.tomorrow(b.materializer(), 7000L)
                c.tomorrow(c.materializer(), 8000L)
                assertFalse(full(round(a, b)))
                assertFalse(full(forward()))
                assertFalse(full(back()))
                assertFalse(full(round(b, a, reverse = true)))
                assertFalse(full(round(a, b)))
                assertFalse(full(forward()))
                assertEquals(WifiPreferenceRound.Idle, back())
                assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
                val task = a.db.dayTaskDao().getTasksForDayIncludingDeletedSync(plan).single()
                for (peer in listOf(a, b, c)) {
                    assertEquals(8000L, peer.member(task).updatedAt)
                    assertEquals(a.member(task), peer.member(task))
                    assertEquals(c.db.planningReferenceDao().getAll(), peer.db.planningReferenceDao().getAll())
                }
                a.author().deleteCurrentOccurrence(task)
                assertFalse(full(round(a, b)))
                assertFalse(full(forward()))
                assertTrue(c.member(task).isDeleted)
                assertNull(recurrencePlanningSources(c.db).source(task.id))
            }
        }
    }

    @Test fun equalRevisionParticipationConflictBlocksRetirement() = retirementConflict(1,
        "Equal-version Planning commitment divergence")

    @Test fun newerParticipationCannotBeStrandedByFullRecovery() = retirementConflict(2,
        "Retired task still has live planning metadata")

    private fun retirementConflict(advance: Long, message: String) = runBlocking {
        peers { a, b ->
            a.seed(0)
            a.orientation()
            val task = a.create(orientation)
            val initial = delivered(a, b)
            val original = b.member(task)
            val local = original.copy(status = "ACTIVE", updatedAt = 5000, version = original.version + advance)
            b.db.planningDao().upsertCommitment(local)
            a.author().stopSeriesFromOccurrence(task)
            val failure = runCatching { round(a, b) }.exceptionOrNull()
            assertNotNull(failure)
            assertTrue((listOfNotNull(failure) + failure!!.suppressed).any {
                it.message.orEmpty().contains(message)
            })
            assertEquals(local, b.member(task))
            assertEquals(orientation, recurrencePlanningSources(b.db).source(task.id))
            assertEquals(task, b.db.dayTaskDao().getTaskById(task.id))
            assertEquals(initial, b.store.receiver(initial.direction).lastReceipt?.manifest)
            assertTrue(requireNotNull(a.store.sender(initial.direction).pending).isFullRoomImage)
        }
    }
}
