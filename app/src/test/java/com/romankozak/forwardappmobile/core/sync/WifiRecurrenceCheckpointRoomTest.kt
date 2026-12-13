package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.ManagedSubjectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationEntity
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningReferenceRepository
import com.romankozak.forwardappmobile.core.data.models.entities.TaskPriority
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayFocusType
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayTask
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.TaskExecutionStrictness
import com.romankozak.forwardappmobile.data.planning.day.CanonicalDayPlanningAdapter
import com.romankozak.forwardappmobile.data.planning.day.PersonalPlanningDay
import com.romankozak.forwardappmobile.data.recurrence.*
import com.romankozak.forwardappmobile.shared.core.models.recurrence.*
import com.romankozak.forwardappmobile.sync.*
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class WifiRecurrenceCheckpointRoomTest : WifiDayCheckpointFixture() {
    @Test fun seriesEditsNewDayAndForwardRealizesTravelWithoutAFullImage() = runBlocking {
        peers { a, b ->
            a.seed(0)
            assertTrue(delivered(a, b).isFullRoomImage)
            val db = a.db
            val sources = recurrencePlanningSources(db)
            val materializer = CanonicalRecurrenceMaterializationAdapter(db, Dispatchers.Unconfined, sources)
            val tasks = CanonicalTaskRecurrenceAuthoringAdapter(db, materializer, sources)
            val priorities = CanonicalFocusRecurrenceAuthoringAdapter(db, materializer)
            val priority = priorities.createDailySeriesForPlan(day.scopeId, "Daily focus", null, emptyList(),
                DayFocusType.FOCUS, 10)
            val task = tasks.createSeriesForPlan(day.scopeId, "Daily task", null, null, null, null,
                emptyList(), emptyList(), TaskPriority.MEDIUM, null, 0, TaskExecutionStrictness.NORMAL,
                RecurrenceRule(RecurrenceFrequency.DAILY, 1, null))
            assertFalse("new series", delivered(a, b).isFullRoomImage)
            assertEquals(task, b.db.dayTaskDao().getTaskById(task.id))
            assertEquals(priority, b.db.dayFocusItemDao().getByIdForCanonicalRecurrenceSync(priority.id))

            val next = PersonalPlanningDay(day.date.plusDays(1), day.zone)
            CanonicalDayPlanningAdapter(db, db.dayPlanDao(), db.planningDao(), db.dayPlanningScopeExtensionDao(),
                mockk(relaxed = true)).createOrUpdate(next.start, null, 5000L, next.zone)
            materializer.materializeForPlan(next.scopeId, 6000L)
            assertFalse("new Day", delivered(a, b).isFullRoomImage)
            assertEquals(next.zone.id, b.db.dayPlanningScopeExtensionDao().get(next.scopeId)?.timeZoneId)
            val nextTask = db.dayTaskDao().getTasksForDayIncludingDeletedSync(next.scopeId).single()
            val nextFocus = db.dayFocusItemDao().getItemsForDayPlanSync(next.scopeId).single()
            assertEquals(nextTask, b.db.dayTaskDao().getTaskById(nextTask.id))
            assertEquals(nextFocus, b.db.dayFocusItemDao().getByIdForCanonicalRecurrenceSync(nextFocus.id))

            tasks.updateSeriesTemplate(task, "Updated task", "details", null, null, null,
                emptyList(), emptyList(), TaskPriority.MEDIUM, 10, 5, TaskExecutionStrictness.NORMAL)
            priorities.updateSeriesTemplate(priority, "Updated focus", "notes", emptyList(), 20)
            assertFalse("template changes", delivered(a, b).isFullRoomImage)
            assertEquals("Updated task", b.db.dayTaskDao().getTaskById(nextTask.id)?.title)
            assertEquals(20, b.db.dayFocusItemDao().getByIdForCanonicalRecurrenceSync(nextFocus.id)?.budgetPercent)

            val editor = RecurringTaskRealizesEditor(db)
            editor.set(task.id, TaskRealizesKind.PRIORITIES, setOf(priority.id), selected = true, forward = true)
            editor.set(nextTask.id, TaskRealizesKind.PRIORITIES, setOf(nextFocus.id), selected = false, forward = false)
            assertFalse("forward defaults and exception", delivered(a, b).isFullRoomImage)
            assertEquals(listOf(priority.id), b.db.dayTaskDao().getTaskById(task.id)?.realizedDayFocusItemIds)
            assertEquals(db.dayTaskDao().getTaskById(nextTask.id), b.db.dayTaskDao().getTaskById(nextTask.id))
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            compareFullMerge(a, b)
            assertTrue((round(b, a, reverse = true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    private suspend fun compareFullMerge(a: WifiTestNode, b: WifiTestNode) {
        WifiTestNode.open(context, prefix + "reference", true).use { ref ->
            val image = tmp.newFile()
            a.full().write(image)
            ref.full().withPreparedMerge(image, { ref.db.requireCompatibleDayText(it) }) { merge ->
                ref.db.withTransaction { merge() }
            }
            assertEquals(ref.db.planningReferenceDao().getAll(), b.db.planningReferenceDao().getAll())
            fun byPlan(tasks: List<DayTask>) = tasks.associateBy { it.id }
            assertEquals(byPlan(ref.db.dayTaskDao().getAllTasksSync()), byPlan(b.db.dayTaskDao().getAllTasksSync()))
            assertEquals(ref.db.dayFocusItemDao().getAllSync().associateBy { it.id },
                b.db.dayFocusItemDao().getAllSync().associateBy { it.id })
            assertEquals(ref.db.canonicalRecurringSeriesDao().getAllSync().map { it.toCanonicalSeries() }.toSet(),
                b.db.canonicalRecurringSeriesDao().getAllSync().map { it.toCanonicalSeries() }.toSet())
            assertEquals(ref.db.dayPlanDao().getAllPlansSync().associateBy { it.id },
                b.db.dayPlanDao().getAllPlansSync().associateBy { it.id })
            assertEquals(ref.db.dayPlanningScopeExtensionDao().getAll().toSet(),
                b.db.dayPlanningScopeExtensionDao().getAll().toSet())
        }
    }

    @Test fun equalVersionTemplateConflictRollsBackAndPreservesTheReceipt() = runBlocking {
        peers { a, b ->
            a.seed(0)
            val rule = RecurrenceRule(RecurrenceFrequency.DAILY, 1, null)
            val master = RecurringFocusSeries("daily", 1000, 1000, null, false, 1, rule,
                day.date.toString(), null, RecurringFocusTemplate("shared", null, emptyList(), 10))
            a.db.canonicalRecurringSeriesDao().insert(master.toAndroidEntity())
            val initial = delivered(a, b)
            fun edit(name: String, now: Long) = master.copy(version = 2, updatedAt = now,
                template = master.template.copy(title = name)).toAndroidEntity()
            a.db.canonicalRecurringSeriesDao().update(edit("left", 4000))
            b.db.canonicalRecurringSeriesDao().update(edit("right", 3000))
            val failure = runCatching { round(a, b) }.exceptionOrNull()
            assertNotNull(failure)
            assertTrue((listOfNotNull(failure) + failure!!.suppressed).any {
                it.message == "Conflicting recurring series revision"
            })
            assertEquals(initial, b.store.receiver(initial.direction).lastReceipt?.manifest)
            assertEquals(edit("right", 3000), b.db.canonicalRecurringSeriesDao().getById(master.id))
            assertTrue(requireNotNull(a.store.sender(initial.direction).pending).isFullRoomImage)
        }
    }

    private val daily = RecurrenceRule(RecurrenceFrequency.DAILY, 1, null)
    private val alternate = RecurrenceRule(RecurrenceFrequency.DAILY, 2, null)

    private suspend fun WifiTestNode.tomorrow(
        materializer: CanonicalRecurrenceMaterializationAdapter, now: Long = 6000L,
    ): String {
        val next = PersonalPlanningDay(day.date.plusDays(1), day.zone)
        CanonicalDayPlanningAdapter(db, db.dayPlanDao(), db.planningDao(), db.dayPlanningScopeExtensionDao(),
            mockk(relaxed = true)).createOrUpdate(next.start, null, 5000L, next.zone)
        materializer.materializeForPlan(next.scopeId, now)
        return next.scopeId
    }

    private suspend fun WifiTestNode.orientation() {
        db.orientationDao().upsertManagedSubjects(listOf(
            ManagedSubjectEntity("o", "ORIENTATION", "Meaning", null, 1, 1, null, false, 1)))
        db.orientationDao().upsertOrientations(listOf(OrientationEntity("o", "INTENT", null, "UNSET")))
    }

    @Test fun independentlyMaterializedSourcedPrioritiesConvergeInBothDirections() = runBlocking {
        peers { a, b ->
            a.seed(0)
            a.orientation()
            val series = RecurringFocusSeries("priority", 1000, 1000, null, false, 1, daily,
                day.date.toString(), null, RecurringFocusTemplate("Focus", null, emptyList(), 10, sourceOrientationId = "o"))
            a.db.canonicalRecurringSeriesDao().insert(series.toAndroidEntity())
            assertTrue(delivered(a, b).isFullRoomImage)
            assertTrue((round(b, a, reverse = true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            val next = a.tomorrow(CanonicalRecurrenceMaterializationAdapter(
                a.db, Dispatchers.Unconfined, recurrencePlanningSources(a.db)), 7000L)
            b.tomorrow(CanonicalRecurrenceMaterializationAdapter(
                b.db, Dispatchers.Unconfined, recurrencePlanningSources(b.db)), 8000L)
            assertFalse(delivered(a, b).isFullRoomImage)
            val reply = round(b, a, reverse = true) as WifiPreferenceRound.Delivered
            assertFalse(reply.receipt.manifest.isFullRoomImage)
            val expected = b.db.planningReferenceDao().getAll().single()
            assertEquals(8000L, expected.updatedAt)
            assertEquals(expected, a.db.planningReferenceDao().getAll().single())
            assertEquals(expected.ownerId, a.db.dayFocusItemDao().getItemsForDayPlanSync(next).single().id)
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun orientationPriorityConversionMaterializationSplitAndRemovalMatchFullMerge() = runBlocking {
        peers { a, b ->
            a.seed(0)
            val db = a.db
            a.orientation()
            val bridge = FocusRecurrenceSourceBridge(db, CanonicalPlanningReferenceRepository(db))
            bridge.materialize("p", "o", 2000L)
            assertTrue(delivered(a, b).isFullRoomImage)
            val materializer = CanonicalRecurrenceMaterializationAdapter(db, Dispatchers.Unconfined, recurrencePlanningSources(db))
            val author = CanonicalFocusRecurrenceAuthoringAdapter(db, materializer)
            val original = requireNotNull(db.dayFocusItemDao().getByIdForCanonicalRecurrenceSync("p"))
            val converted = author.convertOneOffToSeries(original, "Daily", null, emptyList(),
                DayFocusType.RESPONSIBILITY, 20, daily, "o")
            assertFalse("converted priority", delivered(a, b).isFullRoomImage)
            val target = FocusRecurrenceSourceBridge(b.db, CanonicalPlanningReferenceRepository(b.db))
            assertNull(target.sourceOrientationId("p"))
            assertEquals("o", target.sourceOrientationId(converted.id))
            val tomorrow = a.tomorrow(materializer)
            val second = db.dayFocusItemDao().getItemsForDayPlanSync(tomorrow).single()
            assertFalse("new sourced priority", delivered(a, b).isFullRoomImage)
            assertEquals("o", target.sourceOrientationId(second.id))
            val replacement = author.splitSeriesFromOccurrence(second, "Alternate", null, emptyList(), 15, alternate)
            assertFalse("priority split", delivered(a, b).isFullRoomImage)
            assertNull(target.sourceOrientationId(second.id))
            assertEquals("o", target.sourceOrientationId(replacement.id))
            bridge.retire(replacement.id, System.currentTimeMillis())
            assertFalse("explicit removal", delivered(a, b).isFullRoomImage)
            assertNull(target.sourceOrientationId(replacement.id))
            materializer.materializeForPlan(tomorrow, System.currentTimeMillis())
            assertNull(bridge.sourceOrientationId(replacement.id))
            db.dayFocusItemDao().softDeleteCanonicalRecurrenceSeries(
                requireNotNull(replacement.recurrenceSeriesId), System.currentTimeMillis())
            assertFalse("retired master", delivered(a, b).isFullRoomImage)
            assertTrue(requireNotNull(b.db.dayFocusItemDao().getByIdForCanonicalRecurrenceSync(replacement.id)).isDeleted)
            compareFullMerge(a, b)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun firstDayTaskSplitAndStopCarryTombstonesAndEmptyDateRanges() = runBlocking {
        peers { a, b ->
            a.seed(0)
            val sources = recurrencePlanningSources(a.db)
            val materializer = CanonicalRecurrenceMaterializationAdapter(a.db, Dispatchers.Unconfined, sources)
            val author = CanonicalTaskRecurrenceAuthoringAdapter(a.db, materializer, sources)
            val task = author.createSeriesForPlan(day.scopeId, "Daily", null, null, null, null,
                emptyList(), emptyList(), TaskPriority.MEDIUM, null, 0, TaskExecutionStrictness.NORMAL, daily)
            val tomorrow = a.tomorrow(materializer)
            assertTrue(delivered(a, b).isFullRoomImage)
            val replacement = author.splitSeriesFromOccurrence(task, "Alternate", null, null, null, null,
                emptyList(), emptyList(), TaskPriority.MEDIUM, null, 0, TaskExecutionStrictness.NORMAL, alternate)
            assertFalse("first day split", delivered(a, b).isFullRoomImage)
            assertTrue(requireNotNull(b.db.dayTaskDao().getTaskById(task.id)).isDeleted)
            assertTrue(b.db.dayTaskDao().getTasksForDayIncludingDeletedSync(tomorrow).single().isDeleted)
            assertEquals(replacement, b.db.dayTaskDao().getTaskById(replacement.id))
            author.stopSeriesFromOccurrence(replacement)
            assertFalse("stop", delivered(a, b).isFullRoomImage)
            assertTrue(requireNotNull(b.db.dayTaskDao().getTaskById(replacement.id)).isDeleted)
            compareFullMerge(a, b)
        }
    }

    @Test fun receiverOnlyFutureOccurrenceBlocksRetirementAndRollsBackReceipt() = retirementConflict(false)

    @Test fun fullRecoveryCannotBypassReceiverOnlyOccurrenceConflict() = retirementConflict(true)

    private fun retirementConflict(forceFull: Boolean) = runBlocking {
        peers { a, b ->
            a.seed(0)
            val sources = recurrencePlanningSources(a.db)
            val author = CanonicalTaskRecurrenceAuthoringAdapter(a.db,
                CanonicalRecurrenceMaterializationAdapter(a.db, Dispatchers.Unconfined, sources), sources)
            val task = author.createSeriesForPlan(day.scopeId, "Daily", null, null, null, null,
                emptyList(), emptyList(), TaskPriority.MEDIUM, null, 0, TaskExecutionStrictness.NORMAL, daily)
            val baseline = delivered(a, b)
            val future = b.tomorrow(CanonicalRecurrenceMaterializationAdapter(
                b.db, Dispatchers.Unconfined, recurrencePlanningSources(b.db)))
            author.stopSeriesFromOccurrence(task)
            if (forceFull) {
                val focus = requireNotNull(a.db.dayFocusItemDao().getByIdForCanonicalRecurrenceSync("p"))
                a.db.dayFocusItemDao().update(focus.copy(order = 12, version = 2, updatedAt = 8000))
            }
            val failure = runCatching { round(a, b) }.exceptionOrNull()
            assertNotNull(failure)
            assertTrue((listOfNotNull(failure) + failure!!.suppressed).any {
                it.message == "Live occurrence outside retired series"
            })
            assertEquals(forceFull, requireNotNull(a.store.sender(baseline.direction).pending).isFullRoomImage)
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertEquals(task, b.db.dayTaskDao().getTaskById(task.id))
            assertFalse(b.db.dayTaskDao().getTasksForDayIncludingDeletedSync(future).single().isDeleted)
            assertNull(b.db.canonicalRecurringSeriesDao().getById(requireNotNull(task.recurrenceSeriesId))?.endDayKey)
        }
    }
}
