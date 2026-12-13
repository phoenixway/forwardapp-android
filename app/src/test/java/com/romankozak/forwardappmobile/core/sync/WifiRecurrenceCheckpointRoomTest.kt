package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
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
}
