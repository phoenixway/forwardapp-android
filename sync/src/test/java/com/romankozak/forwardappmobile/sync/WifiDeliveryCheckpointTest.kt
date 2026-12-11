package com.romankozak.forwardappmobile.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiDeliveryCheckpointTest {
    private val direction = WifiDeliveryDirection("a-b", "a1", "b1", 1, "first")
    private val baseline = WifiDeliveryManifest(direction, "baseline", null, 0, "0".repeat(64))

    @Test
    fun baselineAtZeroAndAgreedCursorFinishAnIdleRound() {
        val sender = WifiDeliverySender(direction)
        val receiver = WifiDeliveryReceiver(direction)
        assertFalse(sender.isCaughtUp(direction, null, 0))

        val pending = sender.freeze(baseline, snapshotHighWater = 0)
        val committed = apply(receiver, baseline)
        val acknowledged = checkNotNull(pending.acknowledge(checkNotNull(committed.lastReceipt)))

        assertTrue(acknowledged.isCaughtUp(direction, committed.appliedThrough, 0))
        assertFalse(acknowledged.isCaughtUp(direction, committed.appliedThrough, 1))
        assertFalse(acknowledged.isCaughtUp(direction, null, 0))
        assertFalse(pending.isCaughtUp(direction, committed.appliedThrough, 0))
    }

    @Test
    fun lostAckReplaysExactlyAndDoesNotAdmitAnotherBodyWithTheSameId() {
        val receiver = apply(WifiDeliveryReceiver(direction), baseline)
        val delta = baseline.copy(transferId = "delta", fromExclusive = 0, throughInclusive = 3)
        val sender = WifiDeliverySender(direction, 0).freeze(delta, snapshotHighWater = 4)
        val committed = apply(receiver, delta)

        val replay = committed.admit(delta) as WifiDeliveryAdmission.Replay
        val acknowledged = checkNotNull(sender.acknowledge(replay.receipt))
        assertEquals(3L, acknowledged.acknowledgedThrough)
        assertNull(acknowledged.pending)
        assertFalse(acknowledged.isCaughtUp(direction, committed.appliedThrough, 4))

        val altered = delta.copy(sha256 = "1".repeat(64))
        assertEquals(WifiDeliveryAdmission.Reject(WifiDeliveryRejection.TRANSFER_ID_CONFLICT), committed.admit(altered))
        assertNull(sender.acknowledge(WifiDeliveryReceipt(altered)))
        assertEquals(sender, sender.freeze(delta, 4))
        assertThrows(IllegalArgumentException::class.java) { sender.freeze(altered, 4) }
    }

    @Test
    fun gapsOverlapsAndMissingBaselineDoNotAdvanceTheReceiver() {
        val empty = WifiDeliveryReceiver(direction)
        val delta = baseline.copy(transferId = "delta", fromExclusive = 0, throughInclusive = 5)
        assertEquals(WifiDeliveryAdmission.Reject(WifiDeliveryRejection.BASELINE_REQUIRED), empty.admit(delta))
        val committed = apply(apply(empty, baseline), delta)
        assertEquals(WifiDeliveryAdmission.Reject(WifiDeliveryRejection.OVERLAP), committed.admit(delta.copy(transferId = "old")))
        val gap = delta.copy(transferId = "gap", fromExclusive = 6, throughInclusive = 7)
        assertEquals(WifiDeliveryAdmission.Reject(WifiDeliveryRejection.GAP), committed.admit(gap))
        assertEquals(WifiDeliveryAdmission.Reject(WifiDeliveryRejection.BASELINE_ALREADY_APPLIED), committed.admit(baseline))
        assertEquals(5L, committed.appliedThrough)
    }

    @Test
    fun restoreAndRebaselineRejectMessagesFromTheOldDirection() {
        val obsolete = WifiDeliveryReceipt(baseline)
        val newDirections = listOf(
            direction.copy(senderGeneration = "a2"),
            direction.copy(receiverGeneration = "b2"),
            direction.copy(epoch = "second"),
            direction.copy(coverageVersion = 2),
            direction.copy(bindingId = "new-pair"),
        )
        for (newDirection in newDirections) {
            val fresh = baseline.copy(direction = newDirection)
            val receiver = WifiDeliveryReceiver(newDirection)
            val sender = WifiDeliverySender(newDirection).freeze(fresh, 0)
            assertNull(sender.acknowledge(obsolete))
            assertEquals(WifiDeliveryAdmission.Reject(WifiDeliveryRejection.WRONG_DIRECTION), receiver.admit(baseline))
            val committed = apply(receiver, fresh)
            assertTrue(checkNotNull(sender.acknowledge(checkNotNull(committed.lastReceipt))).isCaughtUp(newDirection, 0, 0))
        }
    }

    @Test
    fun eachPeerAndDirectionHaveIndependentAcknowledgements() {
        val reverse = direction.copy(senderGeneration = "b1", receiverGeneration = "a1")
        val otherPeer = direction.copy(bindingId = "a-c", receiverGeneration = "c1")
        val relay = direction.copy(bindingId = "b-c", senderGeneration = "b1", receiverGeneration = "c1")
        val receipt = checkNotNull(apply(WifiDeliveryReceiver(direction), baseline).lastReceipt)
        for (independentDirection in listOf(reverse, otherPeer, relay)) {
            val pending = WifiDeliverySender(independentDirection).freeze(baseline.copy(direction = independentDirection), 0)
            assertNull(pending.acknowledge(receipt))
            assertFalse(pending.isCaughtUp(direction, 0, 0))
        }
    }

    @Test
    fun freezeValidatesTheSnapshotCut() {
        val sender = WifiDeliverySender(direction)
        assertThrows(IllegalArgumentException::class.java) { sender.freeze(baseline, 1) }

        val baselined = WifiDeliverySender(direction, 0)
        val delta = baseline.copy(transferId = "delta", fromExclusive = 0, throughInclusive = 2)
        assertThrows(IllegalArgumentException::class.java) { baselined.freeze(delta, 1) }
        assertThrows(IllegalArgumentException::class.java) { baselined.freeze(delta.copy(fromExclusive = 1), 2) }
        assertThrows(IllegalArgumentException::class.java) { delta.copy(throughInclusive = 0) }
    }

    @Test
    fun evictionBoundaryAndConflictingReceipt() {
        val history = WifiJournalWindow(direction.senderGeneration, floor = 3, head = 5)
        val prior = WifiDeliveryReceipt(baseline.copy(throughInclusive = 3))
        val receiver = WifiDeliveryReceiver(direction, prior)
        val sender = WifiDeliverySender(direction, acknowledgedThrough = 3)
        assertEquals(WifiDeliveryAction.FREEZE_DELTA, sender.nextAction(history, receiver, false))
        val delta = baseline.copy(transferId = "delta", fromExclusive = 3, throughInclusive = 5)
        val pending = sender.freeze(delta, history)
        val altered = WifiDeliveryReceipt(delta.copy(sha256 = "2".repeat(64)))
        assertEquals(WifiDeliveryAction.RECEIPT_CONFLICT, pending.nextAction(history, receiver.copy(lastReceipt = altered), true))
        assertThrows(IllegalArgumentException::class.java) { sender.freeze(delta, history.copy(floor = 4)) }
        assertThrows(IllegalArgumentException::class.java) { sender.freeze(delta, history.copy(generation = "restored")) }
    }

    private fun WifiDeliverySender.freeze(manifest: WifiDeliveryManifest, snapshotHighWater: Long) =
        freeze(manifest, WifiJournalWindow(direction.senderGeneration, 0, snapshotHighWater))

    private fun apply(receiver: WifiDeliveryReceiver, manifest: WifiDeliveryManifest): WifiDeliveryReceiver =
        (receiver.admit(manifest) as WifiDeliveryAdmission.Apply).next
}
