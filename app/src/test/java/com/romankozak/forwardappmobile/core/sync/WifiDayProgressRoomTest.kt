package com.romankozak.forwardappmobile.core.sync

import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toSnapshot
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DailyMetric
import com.romankozak.forwardappmobile.data.dao.progressMetricId
import com.romankozak.forwardappmobile.data.repository.DAY_PROGRESS
import kotlinx.coroutines.flow.first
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
class WifiDayProgressRoomTest : WifiDayProgressFixture() {
    private suspend fun WifiTestNode.metric() =
        requireNotNull(db.dailyMetricDao().getMetricForDay(day.scopeId))

    @Test fun repeatedRecalculationKeepsHistoryAndCountsOneDay() = runBlocking {
        peers { a, b ->
            a.seed(2)
            val dao = a.db.dailyMetricDao()
            val old = DailyMetric(id = "old", dayPlanId = day.scopeId, date = day.start, tasksPlanned = 12,
                morningEnergyLevel = 4, overallMood = "fine", customMetrics = mapOf("walk" to 3f),
                createdAt = 10, updatedAt = 10, version = 1)
            val recent = DailyMetric(id = "recent", dayPlanId = day.scopeId, date = day.start, tasksPlanned = 7,
                createdAt = 20, updatedAt = 20, version = 1)
            dao.insertMetrics(listOf(old, recent, recent.copy(id = "gone", isDeleted = true, updatedAt = 30)))
            assertEquals(recent, a.metric())
            val repo = a.repository()
            assertEquals(1, repo.getWeeklyInsights(day.start).first().totalDays)
            assertTrue(delivered(a, b).isFullRoomImage)
            repo.calculateAndSaveDailyMetrics(day.scopeId)
            val current = a.metric()
            assertEquals(progressMetricId(day.scopeId), current.id)
            assertEquals(2, current.tasksPlanned)
            assertEquals(old.customMetrics, current.customMetrics)
            assertEquals(old.morningEnergyLevel, current.morningEnergyLevel)
            assertEquals(old.overallMood, current.overallMood)
            repo.calculateAndSaveDailyMetrics(day.scopeId)
            assertEquals(current, a.metric())
            assertEquals(4, dao.getAll().size)
            assertEquals(1, dao.getAllMetrics().first().size)
            assertEquals(2, repo.getWeeklyInsights(day.start).first().totalTasks)
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(current, b.metric())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            compareFullMerge(a, b)
        }
    }

    @Test fun completeUndoAndDeleteRelayWithOneMetricAndMatchIndexedMerge() = runBlocking {
        peers { a, b ->
            WifiTestNode.open(context, prefix + "C", true).use { c ->
                val cId = wifiTestIdentity(tmp.root, "c")
                val bc = bId.confirm(cId.certificate)
                val cb = cId.confirm(bId.certificate)
                suspend fun relay() = (exchange(b, c, bc, cb) as WifiPreferenceRound.Delivered).receipt.manifest
                a.seed(3)
                val task = requireNotNull(a.db.dayTaskDao().getTaskById("t0"))
                a.db.dayTaskDao().insert(task.copy(points = 4, actualDurationMinutes = 12, estimatedDurationMinutes = 25))
                assertTrue(delivered(a, b).isFullRoomImage)
                assertTrue(relay().isFullRoomImage)
                val repo = a.repository()
                repo.completeTask("t0")
                assertFalse("complete", delivered(a, b).isFullRoomImage)
                assertFalse("relay", relay().isFullRoomImage)
                val first = c.metric()
                assertEquals(1f / 3f, first.completionRate)
                assertEquals(4, first.completedPoints)
                assertEquals(12L, first.totalActiveTime)
                assertEquals(25L, first.totalPlannedTime)
                assertEquals(first.completionRate, c.db.dayPlanDao().getPlanById(day.scopeId)?.completionPercentage)
                repo.toggleTaskCompletion("t0")
                repo.completeTask("t1")
                repo.deleteTask("t2")
                assertFalse("combined", delivered(a, b).isFullRoomImage)
                assertFalse("combined relay", relay().isFullRoomImage)
                val last = c.metric()
                assertEquals(first.id, last.id)
                assertEquals(4L, last.version)
                assertEquals(0.5f, last.completionRate)
                assertEquals(0, last.completedPoints)
                assertEquals(1, c.db.dailyMetricDao().getAll().size)
                compareFullMerge(a, c)
                assertEquals(WifiPreferenceRound.Idle, round(a, b))
            }
        }
    }

    @Test fun reverseCompletionAndDeleteUseTheIntermediateProgressAsPredecessor() = runBlocking {
        peers { a, b ->
            a.seed(2)
            assertTrue(delivered(a, b).isFullRoomImage)
            assertTrue((round(b, a, reverse = true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            a.repository().completeTask("t0")
            assertFalse(delivered(a, b).isFullRoomImage)
            b.repository().deleteTask("t1")
            val reply = round(b, a, reverse = true) as WifiPreferenceRound.Delivered
            assertFalse(reply.receipt.manifest.isFullRoomImage)
            assertEquals(1f, a.metric().completionRate)
            assertEquals(b.metric(), a.metric())
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
            compareFullMerge(a, b)
        }
    }

    @Test fun droppedOrCorruptProgressRollsBackCompletionAndReceipt() = runBlocking {
        peers { a, b ->
            a.seed(1)
            val baseline = delivered(a, b)
            val direction = baseline.direction
            a.repository().completeTask("t0")
            val frozen = a.store.prepareRecoverable(direction, tmp.root, b.store.receiver(direction), a.full())
                as WifiPreferencePreparation.Ready
            assertFalse(frozen.manifest.isFullRoomImage)
            a.store.withFrozenBody(frozen.manifest, tmp.root) { valid ->
                for (omit in listOf(true, false)) {
                    val body = JsonParser.parseString(valid.readText()).asJsonObject
                    val edits = body.getAsJsonArray("dayEdits")
                    val progress = edits.single { it.asJsonObject.get("family").asString == DAY_PROGRESS }
                    if (omit) edits.remove(progress) else progress.asJsonObject.addProperty("result", "0".repeat(64))
                    val invalid = tmp.newFile().apply { writeText(body.toString()) }
                    val manifest = frozen.manifest.copy(sha256 = sha256Hex(invalid.readBytes()))
                    val failure = runCatching {
                        b.store.receive(manifest, invalid, tmp.root, b.store::applyRoomDelta)
                    }.exceptionOrNull()
                    assertEquals(if (omit) "Missing Day progress for task completion" else "Invalid Day progress proof",
                        failure?.message)
                    assertFalse(requireNotNull(b.db.dayTaskDao().getTaskById("t0")).completed)
                    assertTrue(b.db.dailyMetricDao().getAll().isEmpty())
                    assertEquals(baseline, b.store.receiver(direction).lastReceipt?.manifest)
                }
            }
            assertFalse(delivered(a, b).isFullRoomImage)
            compareFullMerge(a, b)
        }
    }

    @Test fun independentCompletionsCannotPublishWrongTotals() = runBlocking {
        peers { a, b ->
            a.seed(2)
            val baseline = delivered(a, b)
            a.repository().completeTask("t0")
            b.repository().completeTask("t1")
            val failure = runCatching { round(a, b) }.exceptionOrNull()
            assertNotNull(failure)
            assertTrue((listOfNotNull(failure) + failure!!.suppressed).any {
                it.message.orEmpty().contains("Day progress conflicts with local tasks")
            })
            assertFalse(requireNotNull(b.db.dayTaskDao().getTaskById("t0")).completed)
            assertEquals(1, b.metric().tasksCompleted)
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
        }
    }

    @Test fun sameRateDifferentCompletedTasksBlockFullBaselineToo() = runBlocking {
        peers { a, b ->
            a.seed(2)
            b.seed(2)
            a.repository().completeTask("t0")
            b.repository().completeTask("t1")
            assertEquals(a.metric().completionRate, b.metric().completionRate)
            val failure = runCatching { round(a, b) }.exceptionOrNull()
            assertNotNull(failure)
            assertTrue((listOfNotNull(failure) + failure!!.suppressed).any {
                it.message.orEmpty().contains("Conflicting completed tasks at equal Day progress")
            })
            assertEquals(listOf("t1"), b.db.dayTaskDao().getAllTasksSync().filter { it.completed }.map { it.id })
        }
    }

    @Test fun fullMetricMergeRejectsDivergentTiesAndProtectsNewerLocalObservations() = runBlocking {
        peers { a, _ ->
            a.seed(1)
            val dao = a.db.dailyMetricDao()
            val key = progressMetricId(day.scopeId)
            val metric = DailyMetric(id = key, dayPlanId = day.scopeId, date = day.start, tasksPlanned = 1,
                morningEnergyLevel = 3, version = 2, createdAt = 1000, updatedAt = 2000)
            dao.insert(metric)
            suspend fun merge(next: DailyMetric) =
                a.db.mergeDailyMetrics(dao, listOf(next.toSnapshot()), emptyMap(), restore = false)
            merge(metric.copy(version = 1, morningEnergyLevel = null))
            assertEquals(metric, a.metric())
            assertTrue(runCatching { merge(metric.copy(tasksPlanned = 4)) }.isFailure)
            assertTrue(runCatching { merge(metric.copy(version = 3, morningEnergyLevel = null)) }.isFailure)
            assertEquals(metric, a.metric())
            val newer = metric.copy(version = 3, tasksPlanned = 2, updatedAt = 3000)
            merge(newer)
            assertEquals(newer, a.metric())
            a.db.mergeDailyMetrics(dao, listOf(metric.toSnapshot()), emptyMap(), restore = true)
            assertEquals(metric, a.metric())
        }
    }

    @Test fun completedOnCreationAndRecurringCompletionMatchFullMerge() = runBlocking {
        peers { a, b ->
            a.seed(0)
            val recurring = a.create(null)
            assertTrue(delivered(a, b).isFullRoomImage)
            val repo = a.repository()
            val next = repo.addTaskToDayPlan(
                com.romankozak.forwardappmobile.core.data.models.entities.day_management.NewTaskParameters(
                    dayPlanId = day.scopeId, title = "new", id = "one"))
            repo.completeTask(next.id)
            repo.completeTask(recurring.id)
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(2, b.metric().tasksCompleted)
            compareFullMerge(a, b)
        }
    }

    @Test fun singleDayReadsUseTheSameWinnerAsAnalyticsIncludingTombstones() = runBlocking {
        peers { a, _ ->
            a.seed(1)
            val dao = a.db.dailyMetricDao()
            val sample = DailyMetric(id = "a", dayPlanId = day.scopeId, date = day.start, tasksPlanned = 3,
                createdAt = 1, updatedAt = 2, version = 1)
            val current = sample.copy(id = progressMetricId(day.scopeId), updatedAt = 1, tasksPlanned = 1)
            dao.insertMetrics(listOf(sample, sample.copy(id = "b")))
            assertEquals("b", dao.getMetricForDay(day.scopeId)?.id)
            dao.insert(current)
            assertEquals(current, dao.getMetricForDayStream(day.scopeId).first())
            assertEquals(listOf(current), dao.getAllMetrics().first())
            dao.update(current.copy(isDeleted = true, version = 2))
            assertNull(dao.getMetricForDay(day.scopeId))
            assertNull(dao.getMetricForDayStream(day.scopeId).first())
            assertTrue(dao.getAllMetrics().first().isEmpty())
            assertEquals(3, dao.getAll().size)
        }
    }
}
