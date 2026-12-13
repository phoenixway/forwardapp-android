package com.romankozak.forwardappmobile.core.sync

import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.core.data.models.entities.TaskPriority
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.NewTaskParameters
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.AspectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.ManagedSubjectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.entities.planning.*
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningReferenceRepository
import com.romankozak.forwardappmobile.data.planning.day.CanonicalDayPlanningAdapter
import com.romankozak.forwardappmobile.data.planning.day.DayTaskRealizationRepository
import com.romankozak.forwardappmobile.data.repository.DayManagementRepository
import com.romankozak.forwardappmobile.features.daymanagement.taskexecution.domain.TaskExecutionTimingCalculator
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

abstract class WifiDayProgressFixture : WifiRecurringTaskFixture() {
    internal fun WifiTestNode.repository() = DayManagementRepository(
        dayPlanDao = db.dayPlanDao(), dayFocusItemDao = db.dayFocusItemDao(), dayTaskDao = db.dayTaskDao(),
        dayProgressStore = com.romankozak.forwardappmobile.data.repository.DayProgressStore(db),
        dailyMetricDao = db.dailyMetricDao(), canonicalDayPlanningAdapter = CanonicalDayPlanningAdapter(db,
            db.dayPlanDao(), db.planningDao(), db.dayPlanningScopeExtensionDao(), mockk(relaxed = true)),
        goalDao = db.goalDao(), contextDao = db.contextDao(), canonicalRecurrenceMaterializationAdapter = materializer(),
        backlogPlacementCommands = mockk(), activityRepository = mockk(),
        taskExecutionTimingCalculator = TaskExecutionTimingCalculator(), taskExecutionAlarmCoordinator = mockk(relaxed = true),
        aiEventRepository = mockk(relaxed = true), systemWorkspacePresentationContextProjector = mockk(),
        canonicalOrientationRepository = mockk(), canonicalGoalSemanticReadRepository = mockk(),
        ioDispatcher = Dispatchers.IO, planningSourceWriter = writer,
    )
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class WifiStandaloneTaskRoomTest : WifiDayProgressFixture() {
    private val source = PlanningReferenceTarget(PlanningReferenceTargetKind.ORIENTATION, "o")

    private fun params(id: String, target: PlanningReferenceTarget? = null) =
        NewTaskParameters(id = id, dayPlanId = day.scopeId, title = id, planningSource = target)

    @Test fun repositorySortAndOrientationRelayWithPriorityAndThemeThenRetire() = runBlocking {
        peers { a, b ->
            WifiTestNode.open(context, prefix + "C", true).use { c ->
                val cId = wifiTestIdentity(tmp.root, "c")
                val bc = bId.confirm(cId.certificate)
                val cb = cId.confirm(bId.certificate)
                suspend fun relay() = (exchange(b, c, bc, cb) as WifiPreferenceRound.Delivered).receipt.manifest
                a.seed(1)
                a.addTheme()
                a.orientation()
                assertTrue(delivered(a, b).isFullRoomImage)
                assertTrue(relay().isFullRoomImage)
                val repo = a.repository()
                val task = repo.addTaskToDayPlan(params("important", source).copy(priority = TaskPriority.HIGH,
                    scheduledTime = day.start + 1000, estimatedDurationMinutes = 30))
                repo.updateTaskNotes(task.id, "new notes")
                DayTaskRealizationRepository(a.db).toggle(task.id, "p", System.currentTimeMillis())
                a.assign(task.id, 1)
                assertFalse("authored", delivered(a, b).isFullRoomImage)
                assertFalse("relay", relay().isFullRoomImage)
                val rows = c.db.dayTaskDao().getTasksForDaySync(day.scopeId)
                assertEquals(listOf("important", "t0"), rows.map { it.id })
                assertEquals(listOf(0L, 1L), rows.map { it.order })
                assertEquals(listOf("p"), rows.first().realizedDayFocusItemIds)
                assertEquals("new notes", rows.first().notes)
                assertEquals(task.dueTime, rows.first().dueTime)
                assertEquals(mapOf(task.id to setOf(themeId)), c.memberships())
                assertEquals(a.member(task), c.member(task))
                a.assign(null, 2)
                val now = System.currentTimeMillis()
                a.writer.deleteTask(task.id, now) { a.db.dayTaskDao().softDelete(task.id, now) }
                assertFalse(delivered(a, b).isFullRoomImage)
                assertFalse(relay().isFullRoomImage)
                assertTrue(c.member(task).isDeleted)
                assertTrue(c.db.planningReferenceDao().getForOwner("DAY_TASK", task.id).single().isDeleted)
                compareFullMerge(a, c)
                assertEquals(WifiPreferenceRound.Idle, round(a, b))
            }
        }
    }

    @Test fun unlinkedAspectAndWorkspaceUseNoParticipationAndAcceptReverseEdits() = runBlocking {
        peers { a, b ->
            a.seed(0)
            a.db.orientationDao().upsertManagedSubjects(listOf(
                ManagedSubjectEntity("aspect", "ASPECT", "Aspect", null, 1, 1, null, false, 1)))
            a.db.orientationDao().upsertAspects(listOf(AspectEntity("aspect", null, 7, false)))
            a.db.workspaceDao().upsert(listOf(WorkspaceEntity("w", "Initial", null, null, 1, 1, null, false, 1,
                "STANDALONE", null)))
            assertTrue(delivered(a, b).isFullRoomImage)
            assertTrue((round(b, a, reverse = true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            val repo = a.repository()
            repo.addTaskToDayPlan(params("plain"))
            repo.addTaskToDayPlan(params("one", PlanningReferenceTarget(PlanningReferenceTargetKind.ASPECT, "aspect")))
            repo.addTaskToDayPlan(params("two", PlanningReferenceTarget(PlanningReferenceTargetKind.WORKSPACE, "w")))
            assertFalse(delivered(a, b).isFullRoomImage)
            assertTrue(b.db.planningDao().getAllCommitments().isEmpty())
            assertEquals(setOf("aspect", "w"), b.db.planningReferenceDao().getAll().map { it.targetId }.toSet())
            b.repository().updateTaskNotes("plain", "reverse")
            val reply = round(b, a, reverse = true) as WifiPreferenceRound.Delivered
            assertFalse(reply.receipt.manifest.isFullRoomImage)
            assertEquals("reverse", a.db.dayTaskDao().getTaskById("plain")?.notes)
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
            compareFullMerge(a, b)
        }
    }

    @Test fun concurrentInsertsWithDistinctIdsConvergeAndSameIdDivergenceBlocksReceipt() = runBlocking {
        peers { a, b ->
            a.seed(0)
            assertTrue(delivered(a, b).isFullRoomImage)
            assertTrue((round(b, a, reverse = true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            val left = a.repository()
            val right = b.repository()
            left.addTaskToDayPlan(params("first"))
            right.addTaskToDayPlan(params("second"))
            assertFalse(delivered(a, b).isFullRoomImage)
            assertFalse((round(b, a, reverse = true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            val baseline = delivered(a, b)
            assertFalse(baseline.isFullRoomImage)
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
            compareFullMerge(a, b)
            left.addTaskToDayPlan(params("same").copy(title = "left"))
            val other = right.addTaskToDayPlan(params("same").copy(title = "right"))
            val failure = runCatching { round(a, b) }.exceptionOrNull()
            assertNotNull(failure)
            assertTrue((listOfNotNull(failure) + failure!!.suppressed).any {
                it.message.orEmpty().contains("Conflicting task creation")
            })
            assertEquals(other, b.db.dayTaskDao().getTaskById(other.id))
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
        }
    }

    @Test fun missingCreationOrLinksRollBackReorderAndAllowValidRetry() = runBlocking {
        peers { a, b ->
            a.seed(1)
            a.addTheme()
            a.orientation()
            val baseline = delivered(a, b)
            val direction = baseline.direction
            val task = a.repository().addTaskToDayPlan(params("urgent").copy(priority = TaskPriority.CRITICAL))
            CanonicalPlanningReferenceRepository(a.db).attach(
                PlanningReferenceOwner(PlanningReferenceOwnerKind.DAY_TASK, task.id), source, PlanningReferenceRole.RELATED)
            a.assign(task.id, 1)
            val frozen = a.store.prepareRecoverable(direction, tmp.root, b.store.receiver(direction), a.full())
                as WifiPreferencePreparation.Ready
            assertFalse(frozen.manifest.isFullRoomImage)
            a.store.withFrozenBody(frozen.manifest, tmp.root) { valid ->
                for (family in listOf(DAY_REFERENCES, ASSIGNMENTS, "day_tasks")) {
                    val body = JsonParser.parseString(valid.readText()).asJsonObject
                    val edits = body.getAsJsonArray("dayEdits")
                    val row = edits.first { it.asJsonObject.get("family").asString == family }
                    if (family == "day_tasks") row.asJsonObject.remove("creation") else edits.remove(row)
                    val invalid = tmp.newFile().apply { writeText(body.toString()) }
                    val manifest = frozen.manifest.copy(sha256 = sha256Hex(invalid.readBytes()))
                    val failure = runCatching {
                        b.store.receive(manifest, invalid, tmp.root, b.store::applyRoomDelta)
                    }.exceptionOrNull()
                    assertEquals(if (family == "day_tasks") "Unproven standalone task" else "Incomplete task creation",
                        failure?.message)
                    assertNull(b.db.dayTaskDao().getTaskById(task.id))
                    assertEquals(0L, b.db.dayTaskDao().getTaskById("t0")?.order)
                    assertEquals(baseline, b.store.receiver(direction).lastReceipt?.manifest)
                }
            }
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(a.memberships(), b.memberships())
            compareFullMerge(a, b)
        }
    }

    @Test fun deletedBeforeFirstDeliveryRelaysTheTombstonesWithoutResurrection() = runBlocking {
        peers { a, b ->
            a.seed(0)
            a.orientation()
            assertTrue(delivered(a, b).isFullRoomImage)
            val task = a.repository().addTaskToDayPlan(params("removed", source))
            val now = System.currentTimeMillis()
            a.writer.deleteTask(task.id, now) { a.db.dayTaskDao().softDelete(task.id, now) }
            assertFalse(delivered(a, b).isFullRoomImage)
            assertTrue(requireNotNull(b.db.dayTaskDao().getTaskById(task.id)).isDeleted)
            assertTrue(b.member(task).isDeleted)
            assertTrue(b.db.planningReferenceDao().getForOwner("DAY_TASK", task.id).single().isDeleted)
            compareFullMerge(a, b)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun repositoryDeleteIncludesDailyMetricsByDelta() = runBlocking {
        peers { a, b ->
            a.seed(0)
            a.orientation()
            assertTrue(delivered(a, b).isFullRoomImage)
            val repo = a.repository()
            val task = repo.addTaskToDayPlan(params("retire", source))
            assertFalse(delivered(a, b).isFullRoomImage)
            repo.deleteTask(task.id)
            assertFalse(delivered(a, b).isFullRoomImage)
            assertTrue(b.member(task).isDeleted)
            assertEquals(a.db.dailyMetricDao().getAll().single(), b.db.dailyMetricDao().getAll().single())
            repo.addTaskToDayPlan(params("after"))
            assertFalse(delivered(a, b).isFullRoomImage)
            compareFullMerge(a, b)
        }
    }

    @Test fun attachingSourceToEarlierRawInsertCannotClaimCommandCreation() = runBlocking {
        peers { a, b ->
            a.seed(1)
            a.orientation()
            assertTrue(delivered(a, b).isFullRoomImage)
            val raw = requireNotNull(a.db.dayTaskDao().getTaskById("t0")).copy(
                id = "imported", order = 1, version = 1, realizedDayFocusItemIds = emptyList())
            a.db.dayTaskDao().insert(raw)
            a.writer.persist(source) { raw }
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals(a.member(raw), b.member(raw))
            compareFullMerge(a, b)
        }
    }

    @Test fun concurrentEditOfDisplacedTaskBlocksWholeInsertion() = runBlocking {
        peers { a, b ->
            a.seed(1)
            val baseline = delivered(a, b)
            val task = a.repository().addTaskToDayPlan(params("top").copy(priority = TaskPriority.CRITICAL))
            b.db.dayTaskDao().updateNotesIfLive("t0", "local", 8000L)
            val failure = runCatching { round(a, b) }.exceptionOrNull()
            assertNotNull(failure)
            assertTrue((listOfNotNull(failure) + failure!!.suppressed).any {
                it.message.orEmpty().contains("Conflicting task order revision")
            })
            assertNull(b.db.dayTaskDao().getTaskById(task.id))
            val kept = requireNotNull(b.db.dayTaskDao().getTaskById("t0"))
            assertEquals("local", kept.notes)
            assertEquals(0L, kept.order)
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
        }
    }

    @Test fun linkedAttachmentStillRequiresFullRecovery() = runBlocking {
        peers { a, b ->
            a.seed(0)
            assertTrue(delivered(a, b).isFullRoomImage)
            val task = a.repository().addTaskToDayPlan(params("external").copy(linkedAttachmentIds = listOf("external-id")))
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals(task.linkedAttachmentIds, b.db.dayTaskDao().getTaskById(task.id)?.linkedAttachmentIds)
        }
    }
}
