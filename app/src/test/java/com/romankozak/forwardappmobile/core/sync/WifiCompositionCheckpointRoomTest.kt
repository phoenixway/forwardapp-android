package com.romankozak.forwardappmobile.core.sync

import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayTask
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.ManagedSubjectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationEntity
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningCommitmentRelationRepository
import com.romankozak.forwardappmobile.data.planning.day.dayTaskParticipationId
import com.romankozak.forwardappmobile.shared.core.models.recurrence.RecurringTaskPlanningSource
import com.romankozak.forwardappmobile.shared.core.models.recurrence.RecurringTaskSourceKind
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
class WifiCompositionCheckpointRoomTest : WifiRecurringTaskFixture() {
    private val DayTask.key get() = dayTaskParticipationId(id)
    private val WifiTestNode.links get() = CanonicalPlanningCommitmentRelationRepository(db)
    private suspend fun WifiTestNode.rows() = db.planningCommitmentRelationDao().getAll()

    private suspend fun WifiTestNode.prepare() {
        seed(0)
        val ids = listOf("first", "second", "third")
        db.orientationDao().upsertManagedSubjects(ids.map {
            ManagedSubjectEntity(it, "ORIENTATION", it, null, 1, 1, null, false, 1)
        })
        db.orientationDao().upsertOrientations(ids.map { OrientationEntity(it, "INTENT", null, "UNSET") })
    }

    private suspend fun WifiTestNode.task(id: String) =
        create(RecurringTaskPlanningSource(RecurringTaskSourceKind.ORIENTATION, id))

    @Test fun newCommitmentsReorderRemovalAndReAddUseDeltasAndMatchFullMerge() = runBlocking {
        peers { a, b ->
            a.prepare()
            assertTrue(delivered(a, b).isFullRoomImage)
            val first = a.task("first")
            val second = a.task("second")
            val parent = a.task("third")
            val left = a.links.addRelation(first.key, parent.key, now = 100)
            val right = a.links.addRelation(second.key, parent.key, now = 110)
            assertFalse("new endpoints", delivered(a, b).isFullRoomImage)
            assertEquals(a.rows(), b.rows())
            a.links.reorderComponents(parent.key, listOf(right.id, left.id), 200)
            assertFalse("order", delivered(a, b).isFullRoomImage)
            assertEquals(listOf(right.id.value, left.id.value), b.rows().map { it.id })
            a.links.removeRelation(left.id, 2, 300)
            assertFalse("remove", delivered(a, b).isFullRoomImage)
            assertTrue(b.rows().single { it.id == left.id.value }.isDeleted)
            assertFalse(b.member(first).isDeleted)
            val restored = a.links.addRelation(first.key, parent.key, now = 400)
            assertEquals(left.id, restored.id)
            assertFalse("re-add", delivered(a, b).isFullRoomImage)
            assertEquals(a.rows(), b.rows())
            compareFullMerge(a, b)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun crossDayEdgesRetireInBothDirectionsAndRelayWithoutMovingToDetachedTask() = runBlocking {
        peers { a, b ->
            WifiTestNode.open(context, prefix + "C", true).use { c ->
                val cId = wifiTestIdentity(tmp.root, "c")
                val bc = bId.confirm(cId.certificate)
                val cb = cId.confirm(bId.certificate)
                suspend fun relay() = (exchange(b, c, bc, cb) as WifiPreferenceRound.Delivered).receipt.manifest
                a.prepare()
                val first = a.task("first")
                val other = a.task("second")
                assertTrue(delivered(a, b).isFullRoomImage)
                assertTrue(relay().isFullRoomImage)
                val plan = a.tomorrow(a.materializer())
                val next = a.db.dayTaskDao().getTasksForDayIncludingDeletedSync(plan)
                    .single { it.recurrenceSeriesId == first.recurrenceSeriesId }
                a.links.addRelation(next.key, first.key)
                a.links.addRelation(first.key, other.key)
                val unaffected = a.links.addRelation(next.key, other.key)
                assertFalse(delivered(a, b).isFullRoomImage)
                assertFalse(relay().isFullRoomImage)
                val detached = a.author().detachCurrentOccurrence(first)
                assertFalse("retire", delivered(a, b).isFullRoomImage)
                assertFalse("retire relay", relay().isFullRoomImage)
                assertTrue(c.member(first).isDeleted)
                assertFalse(c.member(detached).isDeleted)
                assertEquals(2, c.rows().count { it.isDeleted })
                assertEquals(unaffected.id.value, c.rows().single { !it.isDeleted }.id)
                assertEquals(a.rows(), c.rows())
                compareFullMerge(a, c)
            }
        }
    }

    @Test fun reverseDirectionCoalescesIntermediateAddRemoveAndReAddThenReachesIdle() = runBlocking {
        peers { a, b ->
            a.prepare()
            val child = a.task("first")
            val parent = a.task("second")
            assertTrue(delivered(a, b).isFullRoomImage)
            assertTrue((round(b, a, reverse = true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            val edge = a.links.addRelation(child.key, parent.key, now = 100)
            assertFalse(delivered(a, b).isFullRoomImage)
            b.links.removeRelation(edge.id, 1, 200)
            b.links.addRelation(child.key, parent.key, now = 300)
            val echo = round(b, a, reverse = true) as WifiPreferenceRound.Delivered
            assertFalse(echo.receipt.manifest.isFullRoomImage)
            assertEquals(3L, a.rows().single().version)
            assertEquals(b.rows(), a.rows())
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun largeTombstoneHistoryDoesNotForceAnUnrelatedFullImage() = runBlocking {
        peers { a, b ->
            a.prepare()
            val child = a.task("first")
            val parent = a.task("second")
            val third = a.task("third")
            assertTrue(delivered(a, b).isFullRoomImage)
            val edge = b.links.addRelation(child.key, parent.key, now = 100)
            b.links.removeRelation(edge.id, 1, 200)
            val historical = b.rows().single()
            // Older imports can have distinct retired IDs for the same tuple.
            b.db.planningCommitmentRelationDao().upsert(List(2050) { historical.copy(id = "history-$it") })
            val fresh = a.links.addRelation(third.key, parent.key, now = 300)
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(fresh.id.value, b.db.planningCommitmentRelationDao().liveRelations().single().id)
            assertEquals(historical, b.db.planningCommitmentRelationDao().get(edge.id.value))
        }
    }

    @Test fun receiverOnlyPathBlocksCycleAndRollsBackEarlierTaskChanges() = runBlocking {
        peers { a, b ->
            a.prepare()
            val first = a.task("first")
            val second = a.task("second")
            val third = a.task("third")
            val baseline = delivered(a, b)
            b.links.addRelation(third.key, first.key)
            val before = b.rows()
            a.links.addRelation(first.key, second.key)
            a.links.addRelation(second.key, third.key)
            a.db.dayTaskDao().updateNotesIfLive(first.id, "pending", System.currentTimeMillis())
            val failure = runCatching { round(a, b) }.exceptionOrNull()
            assertNotNull(failure)
            assertTrue((listOfNotNull(failure) + failure!!.suppressed).any {
                it.message.orEmpty().contains("COMPONENT_OF must be acyclic")
            })
            assertEquals(before, b.rows())
            assertEquals(first, b.db.dayTaskDao().getTaskById(first.id))
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertFalse(requireNotNull(a.store.sender(baseline.direction).pending).isFullRoomImage)
        }
    }

    @Test fun concurrentReorderAndRemoveAtSameRevisionCannotChooseByClock() = runBlocking {
        peers { a, b ->
            a.prepare()
            val first = a.task("first")
            val second = a.task("second")
            val target = a.task("third")
            val left = a.links.addRelation(first.key, target.key, now = 10)
            val right = a.links.addRelation(second.key, target.key, now = 20)
            val baseline = delivered(a, b)
            b.links.reorderComponents(target.key, listOf(right.id, left.id), 30)
            val before = b.rows()
            a.links.removeRelation(left.id, 1, 40)
            val failure = runCatching { round(a, b) }.exceptionOrNull()
            assertNotNull(failure)
            assertTrue((listOfNotNull(failure) + failure!!.suppressed).any {
                it.message.orEmpty().contains("Equal-version composition divergence")
            })
            assertEquals(before, b.rows())
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
        }
    }

    @Test fun incompleteRetirementAndWrongEndpointProofRollBackBeforeValidRetry() = runBlocking {
        peers { a, b ->
            a.prepare()
            val first = a.task("first")
            val second = a.task("second")
            a.links.addRelation(first.key, second.key)
            val baseline = delivered(a, b)
            val direction = baseline.direction
            a.author().deleteCurrentOccurrence(first)
            val frozen = a.store.prepareRecoverable(direction, tmp.root, b.store.receiver(direction), a.full())
                as WifiPreferencePreparation.Ready
            assertFalse(frozen.manifest.isFullRoomImage)
            a.store.withFrozenBody(frozen.manifest, tmp.root) { valid ->
                for (omit in listOf(true, false)) {
                    val body = JsonParser.parseString(valid.readText()).asJsonObject
                    val edits = body.getAsJsonArray("dayEdits")
                    val link = edits.single { it.asJsonObject.get("family").asString == COMPOSITION }
                    if (omit) edits.remove(link) else link.asJsonObject.addProperty("endpoints", "0".repeat(64))
                    val invalid = tmp.newFile().apply { writeText(body.toString()) }
                    val manifest = frozen.manifest.copy(sha256 = sha256Hex(invalid.readBytes()))
                    val failure = runCatching {
                        b.store.receive(manifest, invalid, tmp.root, b.store::applyRoomDelta)
                    }.exceptionOrNull()
                    assertEquals(if (omit) "Retired task participation still has composition links"
                        else "Composition endpoint identity changed", failure?.message)
                    assertFalse(b.rows().single().isDeleted)
                    assertFalse(b.member(first).isDeleted)
                    assertEquals(first, b.db.dayTaskDao().getTaskById(first.id))
                    assertEquals(baseline, b.store.receiver(direction).lastReceipt?.manifest)
                }
            }
            assertFalse(delivered(a, b).isFullRoomImage)
            assertTrue(b.rows().single().isDeleted)
            assertTrue(b.member(first).isDeleted)
        }
    }
}
