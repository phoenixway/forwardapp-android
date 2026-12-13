package com.romankozak.forwardappmobile.core.sync

import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.core.data.models.entities.TaskPriority
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayTask
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.NewTaskParameters
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.TaskExecutionStrictness
import com.romankozak.forwardappmobile.core.data.models.entities.planning.PlanningReferenceTarget
import com.romankozak.forwardappmobile.core.data.models.entities.planning.PlanningReferenceTargetKind
import com.romankozak.forwardappmobile.data.repository.DAY_PROGRESS
import com.romankozak.forwardappmobile.data.repository.DayManagementRepository.UpdateTaskParams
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
class WifiTaskPropertiesRoomTest : WifiDayProgressFixture() {
    private suspend fun WifiTestNode.task(id: String) = requireNotNull(db.dayTaskDao().getTaskById(id))

    private suspend fun WifiTestNode.metric() =
        requireNotNull(db.dailyMetricDao().getMetricForDay(day.scopeId))

    private fun DayTask.edit() = UpdateTaskParams(id, title, description, priority, estimatedDurationMinutes,
        scheduledTime, dueTime, executionStrictness, points)

    @Test fun realSaveSortsNeighborsRelaysTimingAndClearsNullableFields() = runBlocking {
        peers { a, b ->
            WifiTestNode.open(context, prefix + "C", true).use { c ->
                val cId = wifiTestIdentity(tmp.root, "c")
                val bc = bId.confirm(cId.certificate)
                val cb = cId.confirm(bId.certificate)
                suspend fun relay() = (exchange(b, c, bc, cb) as WifiPreferenceRound.Delivered).receipt.manifest
                a.seed(2)
                a.addTheme()
                a.assign("t1", 1)
                assertTrue(delivered(a, b).isFullRoomImage)
                assertTrue(relay().isFullRoomImage)
                val repo = a.repository()
                val start = day.start + 60000L
                repo.updateTask(a.task("t1").edit().copy(title = "Edited", description = "Instructions",
                    priority = TaskPriority.CRITICAL, scheduledTime = start, duration = 20,
                    executionStrictness = TaskExecutionStrictness.HARD, points = 6, updateNotes = true,
                    notes = "Journal", updateContextLinks = true, linkedProjectIds = emptyList()))
                assertFalse(delivered(a, b).isFullRoomImage)
                assertFalse(relay().isFullRoomImage)
                val edited = c.task("t1")
                assertEquals(a.task("t1"), edited)
                assertEquals(start + 1200000L, edited.dueTime)
                assertEquals(0L, edited.order)
                assertEquals(1L, c.task("t0").order)
                assertEquals(listOf("p"), edited.realizedDayFocusItemIds)
                assertEquals(a.memberships(), c.memberships())
                assertTrue(c.db.dailyMetricDao().getAll().isEmpty())
                repo.updateTask(edited.edit().copy(description = null, scheduledTime = null, duration = null,
                    dueTime = null, executionStrictness = TaskExecutionStrictness.SOFT, points = 0))
                assertFalse(delivered(a, b).isFullRoomImage)
                assertFalse(relay().isFullRoomImage)
                val cleared = c.task("t1")
                assertNull(cleared.description)
                assertNull(cleared.scheduledTime)
                assertNull(cleared.dueTime)
                assertNull(cleared.estimatedDurationMinutes)
                assertEquals("Journal", cleared.notes)
                compareFullMerge(a, c)
                assertEquals(WifiPreferenceRound.Idle, round(a, b))
            }
        }
    }

    @Test fun isolatedDescriptionPriorityStrictnessAndPointsSurviveReverseCoalescing() = runBlocking {
        peers { a, b ->
            a.seed(1)
            assertTrue(delivered(a, b).isFullRoomImage)
            assertTrue((round(b, a, reverse = true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            val repo = a.repository()
            repo.updateTask(a.task("t0").edit().copy(description = "only description"))
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals("only description", b.task("t0").description)
            val reverse = b.repository()
            reverse.updateTask(b.task("t0").edit().copy(priority = TaskPriority.HIGH))
            reverse.updateTask(b.task("t0").edit().copy(executionStrictness = TaskExecutionStrictness.HARD))
            reverse.updateTask(b.task("t0").edit().copy(points = 8))
            reverse.updateTaskNotes("t0", "separate notes save")
            val reply = round(b, a, reverse = true) as WifiPreferenceRound.Delivered
            assertFalse(reply.receipt.manifest.isFullRoomImage)
            assertEquals(8, a.task("t0").points)
            assertEquals(TaskPriority.HIGH, a.task("t0").priority)
            assertEquals(b.task("t0"), a.task("t0"))
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
            compareFullMerge(a, b)
        }
    }

    @Test fun completedPointsAndDurationRefreshExistingMetricAndRejectMissingProgress() = runBlocking {
        peers { a, b ->
            a.seed(1)
            val repo = a.repository()
            repo.completeTask("t0")
            val before = a.metric()
            val baseline = delivered(a, b)
            val direction = baseline.direction
            val end = day.start + 3600000L
            repo.updateTask(a.task("t0").edit().copy(dueTime = end, duration = 25, points = 9))
            assertEquals(end - 1500000L, a.task("t0").scheduledTime)
            assertEquals(before.version + 1, a.metric().version)
            val frozen = a.store.prepareRecoverable(direction, tmp.root, b.store.receiver(direction), a.full())
                as WifiPreferencePreparation.Ready
            assertFalse(frozen.manifest.isFullRoomImage)
            a.store.withFrozenBody(frozen.manifest, tmp.root) { valid ->
                val body = JsonParser.parseString(valid.readText()).asJsonObject
                val edits = body.getAsJsonArray("dayEdits")
                edits.remove(edits.single { it.asJsonObject.get("family").asString == DAY_PROGRESS })
                val invalid = tmp.newFile().apply { writeText(body.toString()) }
                val manifest = frozen.manifest.copy(sha256 = sha256Hex(invalid.readBytes()))
                val failure = runCatching {
                    b.store.receive(manifest, invalid, tmp.root, b.store::applyRoomDelta)
                }.exceptionOrNull()
                assertEquals("Missing Day progress for task edit", failure?.message)
                assertEquals(before, b.metric())
                assertEquals(0, b.task("t0").points)
                assertEquals(baseline, b.store.receiver(direction).lastReceipt?.manifest)
            }
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(9, b.metric().completedPoints)
            assertEquals(25L, b.metric().totalPlannedTime)
            val saved = b.metric()
            repo.updateTask(a.task("t0").edit().copy(description = "no aggregate change"))
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(saved, b.metric())
            compareFullMerge(a, b)
        }
    }

    @Test fun coalescedCreationAndEditedCarryPreserveOrientationAndHistory() = runBlocking {
        peers { a, b ->
            a.seed(0)
            a.orientation()
            assertTrue(delivered(a, b).isFullRoomImage)
            val repo = a.repository()
            val initial = repo.addTaskToDayPlan(NewTaskParameters(dayPlanId = day.scopeId, title = "task",
                planningSource = PlanningReferenceTarget(PlanningReferenceTargetKind.ORIENTATION, "o")))
            repo.updateTask(initial.edit().copy(description = "today", points = 3))
            assertFalse(delivered(a, b).isFullRoomImage)
            val old = a.task(initial.id)
            val plan = a.tomorrow(a.materializer())
            val next = a.writer.carryForward(old, System.currentTimeMillis()) {
                requireNotNull(a.db.dayPlanDao().getPlanById(plan))
            }
            repo.updateTask(next.edit().copy(description = "tomorrow", points = 7, duration = 15))
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(old, b.task(old.id))
            assertEquals(7, b.task(next.id).points)
            assertEquals("tomorrow", b.task(next.id).description)
            assertEquals(a.member(next), b.member(next))
            compareFullMerge(a, b)
        }
    }

    @Test fun sameRevisionDifferentPropertiesBlockDeltaAndFullRetry() = runBlocking {
        for (full in listOf(false, true)) {
            try {
                peers { a, b ->
                    a.seed(1)
                    if (full) b.seed(1)
                    val baseline = if (full) null else delivered(a, b)
                    a.repository().updateTask(a.task("t0").edit().copy(points = 3))
                    b.repository().updateTask(b.task("t0").edit().copy(points = 8))
                    val failure = runCatching { round(a, b) }.exceptionOrNull()
                    assertNotNull(failure)
                    val expected = if (full) "Conflicting Day task properties" else "Conflicting task property revision"
                    assertTrue((listOfNotNull(failure) + failure!!.suppressed).any {
                        it.message.orEmpty().contains(expected)
                    })
                    assertEquals(8, b.task("t0").points)
                    if (baseline != null) assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
                }
            } finally {
                cleanup()
            }
        }
    }

    @Test fun externalAttachmentDoesNotBecomeAnOrdinaryPropertyDelta() = runBlocking {
        peers { a, b ->
            a.seed(1)
            val external = a.task("t0").copy(linkedAttachmentIds = listOf("ref"))
            a.db.dayTaskDao().insert(external)
            assertTrue(delivered(a, b).isFullRoomImage)
            a.repository().updateTask(external.edit().copy(description = "external task"))
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals("external task", b.task("t0").description)
            assertEquals(listOf("ref"), b.task("t0").linkedAttachmentIds)
        }
    }

    @Test fun localMetricFailureRollsBackTaskSortingAndCheckpoint() = runBlocking {
        peers { a, b ->
            a.seed(2)
            val repo = a.repository()
            repo.calculateAndSaveDailyMetrics(day.scopeId)
            assertTrue(delivered(a, b).isFullRoomImage)
            val before = a.metric()
            val task = a.task("t1")
            a.sql.execSQL("""CREATE TRIGGER reject_metric BEFORE UPDATE ON daily_metrics
                BEGIN SELECT RAISE(ABORT, 'test metric failure'); END""")
            try {
                val failed = runCatching {
                    repo.updateTask(task.edit().copy(priority = TaskPriority.HIGH, duration = 10))
                }
                assertTrue(failed.isFailure)
                assertEquals(before, a.metric())
                assertEquals(task, a.task("t1"))
                assertEquals(0L, a.task("t0").order)
                assertEquals(WifiPreferenceRound.Idle, round(a, b))
            } finally {
                a.sql.execSQL("DROP TRIGGER reject_metric")
            }
            repo.updateTask(task.edit().copy(priority = TaskPriority.HIGH, duration = 10))
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(10L, b.metric().totalPlannedTime)
            assertEquals(1L, b.task("t0").order)
        }
    }

    @Test fun detachedOccurrenceCanBeEditedBeforeItsFirstDelivery() = runBlocking {
        peers { a, b ->
            a.seed(0)
            a.orientation()
            val original = a.create(orientation)
            assertTrue(delivered(a, b).isFullRoomImage)
            val detached = a.author().detachCurrentOccurrence(original)
            a.repository().updateTask(detached.edit().copy(priority = TaskPriority.HIGH, duration = 40,
                description = "only this task", executionStrictness = TaskExecutionStrictness.HARD))
            assertFalse(delivered(a, b).isFullRoomImage)
            assertTrue(b.task(original.id).isDeleted)
            val received = b.task(detached.id)
            assertNull(received.recurrenceSeriesId)
            assertEquals("only this task", received.description)
            assertEquals(40L, received.estimatedDurationMinutes)
            assertEquals(a.member(detached), b.member(detached))
            compareFullMerge(a, b)
        }
    }
}
