package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.romankozak.forwardappmobile.core.data.models.entities.Context
import com.romankozak.forwardappmobile.core.data.models.entities.tactical.TacticalActivitySlot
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
class WifiActivitySlotRecoveryRoomTest : WifiDayCheckpointFixture() {
    private val target = Context(
        id = "ordinary-slot-target", name = "Activity", description = null, parentId = null,
        createdAt = 1000L, updatedAt = 1000L, version = 1L,
    )
    private val slot = TacticalActivitySlot(
        id = "slot-one", contextId = target.id, slotOrder = 1L,
        createdAt = 1000L, updatedAt = 1000L, version = 1L,
    )

    @Test fun isolatedInsertReorderAndMetadataAckPreserveSlotIdentity() = runBlocking {
        peers { a, b ->
            seedTarget(a, b)
            val baseline = delivered(a, b)
            a.db.tacticalActivitySlotDao().insertSlot(slot)
            val inserted = fullAfter(a, b, baseline)
            assertEquals(slot, b.slot())
            val reordered = slot.copy(slotOrder = 8L, updatedAt = 2000L, version = 2L)
            a.db.tacticalActivitySlotDao().updateSlot(reordered)
            fullAfter(a, b, inserted)
            assertEquals(reordered, b.slot())
            assertOrdinaryParity(a, b)
            val window = WorkspaceOwnerJournal(a.sql).window()
            assertEquals(0, a.db.tacticalActivitySlotDao().markSyncedIfVersionMatches(slot.id, 1L, 2500L))
            assertEquals(1, a.db.tacticalActivitySlotDao().markSyncedIfVersionMatches(slot.id, 2L, 2500L))
            assertEquals(window, WorkspaceOwnerJournal(a.sql).window())
            assertEquals(reordered.copy(syncedAt = 2500L), a.slot())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            assertEquals(reordered, b.slot())
        }
    }

    @Test fun tombstoneAndHigherVersionReactivationDeliverWithoutLosingContext() = runBlocking {
        peers { a, b ->
            seedTarget(a, b)
            a.db.tacticalActivitySlotDao().insertSlot(slot)
            val baseline = delivered(a, b)
            val retired = slot.copy(isDeleted = true, updatedAt = 2000L, version = 2L)
            a.db.tacticalActivitySlotDao().updateSlot(retired)
            val tombstone = fullAfter(a, b, baseline)
            assertEquals(retired, b.slot())
            val active = retired.copy(isDeleted = false, slotOrder = 4L, updatedAt = 3000L, version = 3L)
            a.db.tacticalActivitySlotDao().updateSlot(active)
            fullAfter(a, b, tombstone)
            assertEquals(active, b.slot())
            assertEquals(target, b.db.contextDao().getContextById(target.id))
            assertOrdinaryParity(a, b)
        }
    }

    @Test fun staleIncomingCannotReplaceNewerReceiverAndEchoSettles() = runBlocking {
        peers { a, b ->
            seedTarget(a, b)
            a.db.tacticalActivitySlotDao().insertSlot(slot)
            val baseline = delivered(a, b)
            round(b, a, reverse = true)
            val local = slot.copy(slotOrder = 9L, updatedAt = 4000L, version = 3L)
            b.db.tacticalActivitySlotDao().updateSlot(local)
            a.db.tacticalActivitySlotDao().updateSlot(slot.copy(slotOrder = 2L, updatedAt = 5000L, version = 2L))
            val stale = fullAfter(a, b, baseline)
            assertEquals(local, b.slot())
            round(b, a, reverse = true)
            assertEquals(local, a.slot())
            assertOrdinaryParity(b, a)
            val window = WorkspaceOwnerJournal(b.sql).window()
            fullAfter(a, b, stale)
            assertEquals(window, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
        }
    }

    @Test fun physicalParentCascadeCannotSilentlyAcknowledgeSlotRemoval() = runBlocking {
        peers { a, b ->
            seedTarget(a, b)
            a.db.tacticalActivitySlotDao().insertSlot(slot)
            val baseline = delivered(a, b)
            a.db.contextDao().delete(target.id)
            assertNull(a.slot())
            assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
            assertEquals(baseline.throughInclusive, a.store.sender(baseline.direction).acknowledgedThrough)
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertEquals(slot, b.slot())
        }
    }

    @Test fun failedMixedDayAndSlotReceiptRetriesFrozenImageThenDelta() = runBlocking {
        peers { a, b ->
            seedTarget(a, b)
            a.seed(1)
            val baseline = delivered(a, b)
            val oldTask = b.db.dayTaskDao().getTaskById("t0")
            val oldWindow = WorkspaceOwnerJournal(b.sql).window()
            a.db.withTransaction {
                a.db.tacticalActivitySlotDao().insertSlot(slot)
                a.db.dayTaskDao().updateNotesIfLive("t0", "Frozen notes", 2000L)
            }
            b.sql.execSQL("""CREATE TRIGGER fail_slot_receipt BEFORE UPDATE ON wifi_delivery
                WHEN NEW.role='RECEIVE' BEGIN SELECT RAISE(ABORT, 'test slot receipt failure'); END""")
            val failure = requireNotNull(runCatching { round(a, b) }.exceptionOrNull()).stackTraceToString()
            assertTrue(failure, failure.contains("test slot receipt failure"))
            val frozen = requireNotNull(a.store.sender(baseline.direction).pending)
            assertTrue(frozen.isFullRoomImage)
            assertEquals(baseline.throughInclusive, frozen.fromExclusive)
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertEquals(oldWindow, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(oldTask, b.db.dayTaskDao().getTaskById("t0"))
            assertNull(b.slot())

            b.sql.execSQL("DROP TRIGGER fail_slot_receipt")
            a.db.dayTaskDao().updateNotesIfLive("t0", "Later notes", 3000L)
            assertEquals(frozen, delivered(a, b))
            assertEquals("Frozen notes", b.db.dayTaskDao().getTaskById("t0")?.notes)
            assertEquals(slot, b.slot())
            val delta = delivered(a, b)
            assertFalse(delta.isFullRoomImage)
            assertEquals(frozen.throughInclusive, delta.fromExclusive)
            assertEquals("Later notes", b.db.dayTaskDao().getTaskById("t0")?.notes)
            assertEquals(slot, b.slot())
            assertOrdinaryParity(a, b)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    private suspend fun seedTarget(a: WifiTestNode, b: WifiTestNode) {
        a.db.contextDao().insert(target)
        b.db.contextDao().insert(target)
    }

    private suspend fun WifiTestNode.slot() =
        db.tacticalActivitySlotDao().getAllSync().singleOrNull { it.id == slot.id }

    private suspend fun assertOrdinaryParity(source: WifiTestNode, receiver: WifiTestNode) {
        WifiTestNode.open(context, prefix + "reference", true).use { reference ->
            reference.db.contextDao().insert(target)
            reference.mergeFullFrom(source)
            assertEquals(reference.db.dayTaskDao().getAllTasksSync().toSet(),
                receiver.db.dayTaskDao().getAllTasksSync().toSet())
            val before = WorkspaceOwnerJournal(reference.sql).window()
            reference.mergeFullFrom(source)
            assertEquals(before, WorkspaceOwnerJournal(reference.sql).window())
            assertEquals(reference.db.tacticalActivitySlotDao().getAllSync().associateBy { it.id },
                receiver.db.tacticalActivitySlotDao().getAllSync().associateBy { it.id })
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
