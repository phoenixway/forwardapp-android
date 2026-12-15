package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.entities.ChecklistEntity
import com.romankozak.forwardappmobile.core.data.models.entities.ChecklistItemEntity
import com.romankozak.forwardappmobile.sync.WifiDeliveryManifest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
class WifiChecklistRecoveryRoomTest : WifiDayCheckpointFixture() {
    private val checklist = ChecklistEntity(
        id = "checklist", name = "Travel", createdAt = 1000L, updatedAt = 1000L, version = 1L,
    )
    private val item = ChecklistItemEntity(
        id = "item", checklistId = checklist.id, content = "Pack", itemOrder = 1L, updatedAt = 1000L, version = 1L,
    )
    private val otherItem = item.copy(id = "other-item", content = "Tickets", itemOrder = 2L)

    @Test fun independentHeaderAndItemEditsRequireFullRecovery() = runBlocking {
        peers { a, b ->
            val source = a.db.checklistDao()
            val receiver = b.db.checklistDao()
            source.insertChecklist(checklist)
            val baseline = delivered(a, b)
            assertEquals(checklist, receiver.getChecklistById(checklist.id))

            val renamed = checklist.copy(name = "Weekend travel", updatedAt = 2000L, version = 2L)
            source.updateChecklist(renamed)
            val rename = assertFullAfter(a, b, baseline)
            assertEquals(renamed, receiver.getChecklistById(checklist.id))

            source.insertItem(item)
            val insertion = assertFullAfter(a, b, rename)
            assertEquals(item, receiver.getItemById(item.id))
            assertEquals(renamed, receiver.getChecklistById(checklist.id))

            val checked = item.copy(isChecked = true, itemOrder = 1_790_000_000_003L, updatedAt = 3000L, version = 2L)
            source.updateItem(checked)
            val edit = assertFullAfter(a, b, insertion)
            assertEquals(checked, receiver.getItemById(item.id))

            val retired = checked.copy(isDeleted = true, updatedAt = 4000L, version = 3L)
            source.insertItems(listOf(retired))
            assertFullAfter(a, b, edit)
            assertEquals(retired, receiver.getItemById(item.id))
            assertEquals(renamed, receiver.getChecklistById(checklist.id))

            WifiTestNode.open(context, prefix + "reference", true).use { reference ->
                reference.mergeFullFrom(a)
                assertSameChecklists(reference, b)
            }
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun parentRewritePreservesReceiverItemsAndIdenticalFullReplayStaysIdle() = runBlocking {
        peers { a, b ->
            val source = a.db.checklistDao()
            val receiver = b.db.checklistDao()
            source.insertChecklist(checklist)
            source.insertItem(item)
            val baseline = delivered(a, b)
            val reverseBaseline = (round(b, a, reverse = true) as WifiPreferenceRound.Delivered).receipt.manifest

            val newerItem = item.copy(content = "Pack lunch", updatedAt = 3000L, version = 2L)
            receiver.updateItem(newerItem)
            receiver.insertItem(otherItem)
            assertNull(source.getItemById(otherItem.id))

            val renamed = checklist.copy(name = "Road trip", updatedAt = 2000L, version = 2L)
            source.insertChecklist(renamed)
            assertEquals(item, source.getItemById(item.id))
            val forward = assertFullAfter(a, b, baseline)
            assertEquals(renamed, receiver.getChecklistById(checklist.id))
            assertEquals(newerItem, receiver.getItemById(item.id))
            assertEquals(otherItem, receiver.getItemById(otherItem.id))

            assertFullAfter(b, a, reverseBaseline, reverse = true)
            assertEquals(newerItem, source.getItemById(item.id))
            assertEquals(otherItem, source.getItemById(otherItem.id))
            assertSameChecklists(a, b)
            // A saw the reverse changes. Their echo must leave B's journal idle.
            assertFullAfter(a, b, forward)

            a.mergeFullFrom(b)
            b.mergeFullFrom(a)
            assertSameChecklists(a, b)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
        }
    }

    @Test fun tiedItemConflictRollsBackHeaderAndLeavesBothReceiptsUnchanged() = runBlocking {
        peers { a, b ->
            val source = a.db.checklistDao()
            val receiver = b.db.checklistDao()
            source.insertChecklist(checklist)
            source.insertItem(item)
            val baseline = delivered(a, b)
            val local = item.copy(content = "Keep this edit", version = 2L, updatedAt = 2000L)
            receiver.updateItem(local)
            source.updateItem(local.copy(content = "Other edit"))
            source.updateChecklist(checklist.copy(name = "Pending", version = 2L, updatedAt = 2000L))

            val before = WorkspaceOwnerJournal(b.sql).window()
            assertTrue(runCatching { round(a, b) }.isFailure)
            assertEquals(before, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(checklist, receiver.getChecklistById(checklist.id))
            assertEquals(local, receiver.getItemById(item.id))
            val sender = a.store.sender(baseline.direction)
            assertTrue(requireNotNull(sender.pending).isFullRoomImage)
            assertEquals(baseline.throughInclusive, sender.acknowledgedThrough)
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
        }
    }

    @Test fun physicalItemSetClearRequiresDeletionEvidence() = runBlocking {
        peers { a, b ->
            val source = a.db.checklistDao()
            val receiver = b.db.checklistDao()
            source.insertChecklist(checklist)
            source.insertItems(listOf(item, otherItem))
            val baseline = delivered(a, b)

            source.deleteItemsByChecklistId(checklist.id)
            assertTrue(source.getItemsForChecklistSync(checklist.id).isEmpty())
            assertEquals(checklist, source.getChecklistById(checklist.id))
            assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))

            val sender = a.store.sender(baseline.direction)
            assertNull(sender.pending)
            assertEquals(baseline.throughInclusive, sender.acknowledgedThrough)
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertEquals(listOf(item, otherItem), receiver.getItemsForChecklistSync(checklist.id))
        }
    }

    private suspend fun assertFullAfter(
        a: WifiTestNode,
        b: WifiTestNode,
        baseline: WifiDeliveryManifest,
        reverse: Boolean = false,
    ): WifiDeliveryManifest =
        (round(a, b, reverse) as WifiPreferenceRound.Delivered).receipt.manifest.also {
            assertTrue(it.isFullRoomImage)
            assertEquals(baseline.direction, it.direction)
            assertEquals(baseline.throughInclusive, it.fromExclusive)
            assertTrue(it.throughInclusive > baseline.throughInclusive)
        }

    private suspend fun assertSameChecklists(expected: WifiTestNode, actual: WifiTestNode) {
        val left = expected.db.checklistDao()
        val right = actual.db.checklistDao()
        assertEquals(left.getAllChecklists().associateBy { it.id }, right.getAllChecklists().associateBy { it.id })
        assertEquals(left.getAllChecklistItems().associateBy { it.id }, right.getAllChecklistItems().associateBy { it.id })
    }
}
