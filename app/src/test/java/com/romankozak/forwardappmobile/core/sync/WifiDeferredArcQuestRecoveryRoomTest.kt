package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.romankozak.forwardappmobile.core.data.models.entities.ArcQuestEntity
import com.romankozak.forwardappmobile.core.data.models.entities.ArcQuestSourceType
import com.romankozak.forwardappmobile.sync.WifiDeliveryManifest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class WifiDeferredArcQuestRecoveryRoomTest : WifiArcQuestFixture() {
    private val quest = ArcQuestEntity(
        id = "deferred-quest", arcKey = "2030-04", title = "Deferred", description = "First",
        sourceType = ArcQuestSourceType.CONTEXT.name, sourceId = "context-missing",
        order = 1L, createdAt = 1000L, updatedAt = 1000L, version = 1L,
    )

    @Test fun independentOrderDetailsAndLinksDeliverWholeDeferredCarrier() = runBlocking {
        peers { a, b ->
            val baseline = delivered(a, b)
            val inserted = a.seedArcQuest(quest)
            var previous = fullAfter(a, b, baseline)
            assertEquals(inserted, b.readQuest())
            assertNoFocus(b)

            val ordered = inserted.copy(order = 8L, version = inserted.version + 1L, updatedAt = 2000L)
            a.db.arcQuestDao().update(ordered)
            previous = fullAfter(a, b, previous)
            assertEquals(ordered, b.readQuest())

            val detailed = ordered.copy(title = "Revised", description = "More detail",
                version = ordered.version + 1L, updatedAt = 3000L)
            a.db.arcQuestDao().update(detailed)
            previous = fullAfter(a, b, previous)
            assertEquals(detailed, b.readQuest())

            val linked = detailed.copy(linkedContextId = "operational-context", linkedMissionId = 42L,
                version = detailed.version + 1L, updatedAt = 4000L)
            a.db.arcQuestDao().update(linked)
            fullAfter(a, b, previous)
            assertEquals(linked, b.readQuest())
            assertNoFocus(b)
            assertOrdinaryParity(a, b)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun newerLocalRevisionSurvivesStaleCarrierAndRelaysBack() = runBlocking {
        peers { a, b ->
            val inserted = a.seedArcQuest(quest)
            val baseline = delivered(a, b)
            round(b, a, reverse = true)
            val local = inserted.copy(title = "Local", version = inserted.version + 2L, updatedAt = 4000L)
            b.db.arcQuestDao().update(local)
            a.db.arcQuestDao().update(inserted.copy(title = "Stale", version = inserted.version + 1L,
                updatedAt = 5000L))
            val stale = fullAfter(a, b, baseline)
            assertEquals(local, b.readQuest())
            round(b, a, reverse = true)
            assertEquals(local, a.readQuest())
            fullAfter(a, b, stale)
            assertOrdinaryParity(b, a)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
        }
    }

    @Test fun tombstoneDeliversButPhysicalRemovalRequiresEvidence() = runBlocking {
        peers { a, b ->
            val inserted = a.seedArcQuest(quest)
            val baseline = delivered(a, b)
            val tombstone = inserted.copy(isDeleted = true, version = inserted.version + 1L,
                updatedAt = 2000L)
            a.db.arcQuestDao().update(tombstone)
            val retirement = fullAfter(a, b, baseline)
            assertEquals(tombstone, b.readQuest())
            assertOrdinaryParity(a, b)
            a.sql.execSQL("DELETE FROM arc_quests WHERE id = ?", arrayOf<Any>(quest.id))
            assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
            assertNull(a.store.sender(retirement.direction).pending)
            assertEquals(retirement.throughInclusive,
                a.store.sender(retirement.direction).acknowledgedThrough)
            assertEquals(tombstone, b.readQuest())
        }
    }

    @Test fun laterTimestampAloneCannotProveRetirement() = runBlocking {
        peers { a, b ->
            val row = a.seedArcQuest(quest)
            val baseline = delivered(a, b)
            a.db.arcQuestDao().update(row.copy(isDeleted = true, updatedAt = requireNotNull(row.updatedAt) + 1L))
            assertTrue(runCatching { round(a, b) }.isFailure)
            assertEquals(row, b.readQuest())
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
        }
    }

    @Test fun tiedDivergentTitleRejectsEntireReceipt() = runBlocking {
        peers { a, b ->
            val inserted = a.seedArcQuest(quest)
            val baseline = delivered(a, b)
            val revised = inserted.copy(title = "Remote", version = inserted.version + 1L,
                updatedAt = 2000L)
            val local = revised.copy(title = "Local")
            b.db.arcQuestDao().update(local)
            a.db.arcQuestDao().insertAll(listOf(revised, inserted.copy(id = "other-deferred")))
            val before = WorkspaceOwnerJournal(b.sql).window()
            assertTrue(runCatching { round(a, b) }.isFailure)
            assertEquals(local, b.readQuest())
            assertNull(b.db.arcQuestDao().getById("other-deferred"))
            assertEquals(before, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertEquals(baseline.throughInclusive,
                a.store.sender(baseline.direction).acknowledgedThrough)
        }
    }

    @Test fun mixedDayFailureRollsBackAndRetriesFrozenCarrierImage() = runBlocking {
        peers { a, b ->
            a.seed(1)
            val baseline = delivered(a, b)
            val originalTask = b.db.dayTaskDao().getTaskById("t0")
            val before = WorkspaceOwnerJournal(b.sql).window()
            lateinit var inserted: ArcQuestEntity
            a.db.withTransaction {
                inserted = a.seedArcQuest(quest)
                a.db.dayTaskDao().updateNotesIfLive("t0", "Frozen notes", 2000L)
            }
            b.sql.execSQL("""CREATE TRIGGER fail_arc_receipt BEFORE UPDATE ON wifi_delivery
                WHEN NEW.role='RECEIVE' BEGIN SELECT RAISE(ABORT, 'test arc receipt failure'); END""")
            assertTrue(runCatching { round(a, b) }.isFailure)
            val frozen = requireNotNull(a.store.sender(baseline.direction).pending)
            assertTrue(frozen.isFullRoomImage)
            assertEquals(baseline.throughInclusive, frozen.fromExclusive)
            assertEquals(before, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(originalTask, b.db.dayTaskDao().getTaskById("t0"))
            assertNull(b.readQuest())
            b.sql.execSQL("DROP TRIGGER fail_arc_receipt")
            a.db.dayTaskDao().updateNotesIfLive("t0", "Later notes", 3000L)
            assertEquals(frozen, delivered(a, b))
            assertEquals("Frozen notes", b.db.dayTaskDao().getTaskById("t0")?.notes)
            assertEquals(inserted, b.readQuest())
            val delta = delivered(a, b)
            assertFalse(delta.isFullRoomImage)
            assertEquals(frozen.throughInclusive, delta.fromExclusive)
            assertEquals("Later notes", b.db.dayTaskDao().getTaskById("t0")?.notes)
            assertOrdinaryParity(a, b)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    private suspend fun WifiTestNode.readQuest() = db.arcQuestDao().getById(quest.id)

    private suspend fun assertNoFocus(node: WifiTestNode) {
        assertTrue(node.db.planningDao().getAllCommitments().isEmpty())
    }

    private suspend fun assertOrdinaryParity(source: WifiTestNode, target: WifiTestNode) {
        WifiTestNode.open(context, prefix + "reference", true).use { reference ->
            reference.mergeFullFrom(source)
            val before = WorkspaceOwnerJournal(reference.sql).window()
            reference.mergeFullFrom(source)
            assertEquals(before, WorkspaceOwnerJournal(reference.sql).window())
            assertEquals(reference.db.arcQuestDao().getAllSync().associateBy { it.id },
                target.db.arcQuestDao().getAllSync().associateBy { it.id })
        }
    }

    private suspend fun fullAfter(a: WifiTestNode, b: WifiTestNode, previous: WifiDeliveryManifest) =
        delivered(a, b).also {
            assertTrue(it.isFullRoomImage)
            assertEquals(previous.direction, it.direction)
            assertEquals(previous.throughInclusive, it.fromExclusive)
            assertTrue(it.throughInclusive > previous.throughInclusive)
        }
}
