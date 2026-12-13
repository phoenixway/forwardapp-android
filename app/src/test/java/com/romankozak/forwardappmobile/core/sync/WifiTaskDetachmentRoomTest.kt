package com.romankozak.forwardappmobile.core.sync

import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.core.data.models.entities.TaskPriority
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayTask
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.TaskExecutionStrictness
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.AspectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.ManagedSubjectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.entities.planning.*
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningReferenceRepository
import com.romankozak.forwardappmobile.data.recurrence.recurrencePlanningSources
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
class WifiTaskDetachmentRoomTest : WifiRecurringTaskFixture() {
    private suspend fun WifiTestNode.prepare() {
        seed(0)
        orientation()
        db.orientationDao().upsertManagedSubjects(listOf(
            ManagedSubjectEntity("aspect", "ASPECT", "Aspect", null, 1, 1, null, false, 1)))
        db.orientationDao().upsertAspects(listOf(AspectEntity("aspect", null, 7, false)))
        db.workspaceDao().upsert(listOf(WorkspaceEntity("w", "Initial", null, null, 1, 1, null, false, 1,
            "STANDALONE", null)))
    }

    private suspend fun WifiTestNode.attach(task: DayTask, kind: PlanningReferenceTargetKind, target: String) =
        CanonicalPlanningReferenceRepository(db).attach(
            PlanningReferenceOwner(PlanningReferenceOwnerKind.DAY_TASK, task.id),
            PlanningReferenceTarget(kind, target), PlanningReferenceRole.RELATED)

    private suspend fun WifiTestNode.related(id: String) =
        db.planningReferenceDao().getForOwner("DAY_TASK", id)
            .filter { it.role == "RELATED" && !it.isDeleted }.map { it.targetId }.toSet()

    @Test fun relayDetachmentWithSourceParticipationRelatedAndCoalescedNotes() = runBlocking {
        peers { a, b ->
            WifiTestNode.open(context, prefix + "C", true).use { c ->
                val cId = wifiTestIdentity(tmp.root, "c")
                val bc = bId.confirm(cId.certificate)
                val cb = cId.confirm(bId.certificate)
                suspend fun relay() = (exchange(b, c, bc, cb) as WifiPreferenceRound.Delivered).receipt.manifest
                a.prepare()
                val original = a.create(orientation)
                a.attach(original, PlanningReferenceTargetKind.ASPECT, "aspect")
                assertTrue(delivered(a, b).isFullRoomImage)
                assertTrue(relay().isFullRoomImage)
                val detached = a.author().detachCurrentOccurrence(original)
                a.db.dayTaskDao().updateNotesIfLive(detached.id, "only today", System.currentTimeMillis())
                assertFalse("detach", delivered(a, b).isFullRoomImage)
                assertFalse("relay", relay().isFullRoomImage)
                for (peer in listOf(b, c)) {
                    assertTrue(peer.member(original).isDeleted)
                    assertTrue(peer.related(original.id).isEmpty())
                    assertNull(recurrencePlanningSources(peer.db).source(original.id))
                    assertEquals(orientation, recurrencePlanningSources(peer.db).source(detached.id))
                    assertEquals(setOf("aspect"), peer.related(detached.id))
                    assertEquals(a.member(detached), peer.member(detached))
                    assertEquals("only today", peer.db.dayTaskDao().getTaskById(detached.id)?.notes)
                }
                a.attach(detached, PlanningReferenceTargetKind.WORKSPACE, "w")
                assertFalse(delivered(a, b).isFullRoomImage)
                assertFalse(relay().isFullRoomImage)
                assertEquals(setOf("aspect", "w"), c.related(detached.id))
                val tomorrow = a.tomorrow(a.materializer())
                assertFalse(delivered(a, b).isFullRoomImage)
                val future = b.db.dayTaskDao().getTasksForDayIncludingDeletedSync(tomorrow).single()
                assertEquals(orientation, recurrencePlanningSources(b.db).source(future.id))
                assertTrue(b.related(future.id).isEmpty())
                compareFullMerge(a, b)
                assertEquals(WifiPreferenceRound.Idle, round(a, b))
            }
        }
    }

    @Test fun addRemoveAndReattachRelatedOrientationDoesNotCreateParticipation() = runBlocking {
        peers { a, b ->
            a.prepare()
            val original = a.create(null)
            assertTrue(delivered(a, b).isFullRoomImage)
            val id = a.attach(original, PlanningReferenceTargetKind.ORIENTATION, "o")
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(setOf("o"), b.related(original.id))
            CanonicalPlanningReferenceRepository(a.db).remove(id, 1)
            assertFalse(delivered(a, b).isFullRoomImage)
            assertTrue(b.related(original.id).isEmpty())
            assertEquals(id, a.attach(original, PlanningReferenceTargetKind.ORIENTATION, "o"))
            val detached = a.author().detachCurrentOccurrence(original)
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(setOf("o"), b.related(detached.id))
            assertTrue(b.db.planningDao().getAllCommitments().isEmpty())
            assertNull(recurrencePlanningSources(b.db).source(detached.id))
            compareFullMerge(a, b)
        }
    }

    @Test fun editedFutureOccurrenceOutsideNewRuleBecomesStandaloneDuringSplit() = runBlocking {
        peers { a, b ->
            a.prepare()
            val first = a.create(orientation)
            val tomorrow = a.tomorrow(a.materializer())
            val second = a.db.dayTaskDao().getTasksForDayIncludingDeletedSync(tomorrow).single()
            val edited = second.copy(title = "Keep this", version = second.version + 1, updatedAt = 9000)
            a.db.dayTaskDao().updateRaw(edited)
            a.attach(edited, PlanningReferenceTargetKind.WORKSPACE, "w")
            assertTrue(delivered(a, b).isFullRoomImage)
            a.author().splitSeriesFromOccurrence(first, "Alternate", null, null, null, null, emptyList(),
                emptyList(), TaskPriority.MEDIUM, null, 0, TaskExecutionStrictness.NORMAL, daily.copy(interval = 2))
            assertFalse(delivered(a, b).isFullRoomImage)
            val kept = b.db.dayTaskDao().getTasksForDayIncludingDeletedSync(tomorrow).single { !it.isDeleted }
            assertEquals("Keep this", kept.title)
            assertNull(kept.recurrenceSeriesId)
            assertEquals(setOf("w"), b.related(kept.id))
            assertTrue(b.member(second).isDeleted)
            assertFalse(b.member(kept).isDeleted)
            compareFullMerge(a, b)
        }
    }

    @Test fun independentDetachmentsBlockTheSecondReplacementAndKeepReceipt() = runBlocking {
        peers { a, b ->
            a.seed(0)
            val original = a.create(null)
            val baseline = delivered(a, b)
            val left = a.author().detachCurrentOccurrence(original)
            val right = b.author().detachCurrentOccurrence(original)
            val failure = runCatching { round(a, b) }.exceptionOrNull()
            assertNotNull(failure)
            assertTrue((listOfNotNull(failure) + failure!!.suppressed).any {
                it.message == "Occurrence was already retired independently"
            })
            assertNull(b.db.dayTaskDao().getTaskById(left.id))
            assertEquals(right, b.db.dayTaskDao().getTaskById(right.id))
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
        }
    }

    @Test fun omittedRelatedRowRollsBackTheWholeReplacementAndReceipt() = runBlocking {
        peers { a, b ->
            a.prepare()
            val original = a.create(orientation)
            a.attach(original, PlanningReferenceTargetKind.ASPECT, "aspect")
            val baseline = delivered(a, b)
            val detached = a.author().detachCurrentOccurrence(original)
            val omitted = a.db.planningReferenceDao().getForOwner("DAY_TASK", detached.id).single { it.role == "RELATED" }
            val direction = baseline.direction
            val frozen = a.store.prepareRecoverable(direction, tmp.root, b.store.receiver(direction), a.full())
                as WifiPreferencePreparation.Ready
            assertFalse(frozen.manifest.isFullRoomImage)
            a.store.withFrozenBody(frozen.manifest, tmp.root) { valid ->
                val body = JsonParser.parseString(valid.readText()).asJsonObject
                val edits = body.getAsJsonArray("dayEdits")
                edits.remove(edits.single { it.asJsonObject.get("id").asString == omitted.id })
                val invalid = tmp.newFile().apply { writeText(body.toString()) }
                val manifest = frozen.manifest.copy(sha256 = sha256Hex(invalid.readBytes()))
                val failure = runCatching {
                    b.store.receive(manifest, invalid, tmp.root, b.store::applyRoomDelta)
                }.exceptionOrNull()
                assertEquals("Incomplete task detachment", failure?.message)
            }
            assertEquals(baseline, b.store.receiver(direction).lastReceipt?.manifest)
            assertNull(b.db.dayTaskDao().getTaskById(detached.id))
            assertEquals(original, b.db.dayTaskDao().getTaskById(original.id))
            assertEquals(setOf("aspect"), b.related(original.id))
            assertFalse(b.member(original).isDeleted)
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(setOf("aspect"), b.related(detached.id))
        }
    }

    @Test fun unmarkedOneOffStillRequiresFullRecovery() = runBlocking {
        peers { a, b ->
            a.seed(0)
            val original = a.create(null)
            assertTrue(delivered(a, b).isFullRoomImage)
            val detached = a.author().detachCurrentOccurrence(original)
            a.db.dayTaskDao().insert(detached.copy(id = "another"))
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals(detached, b.db.dayTaskDao().getTaskById(detached.id))
        }
    }
}
