package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.entities.AttachmentEntity
import com.romankozak.forwardappmobile.core.data.models.entities.LinkItemEntity
import com.romankozak.forwardappmobile.core.data.models.entities.LinkType
import com.romankozak.forwardappmobile.core.data.models.entities.RelatedLink
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceBacklogEntryEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceCapabilityInstanceEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceConnectionEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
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
class WifiBacklogConnectionRecoveryRoomTest : WifiDayCheckpointFixture() {
    private val owner = WorkspaceEntity(
        id = "owner", nameOverride = "Workspace", descriptionOverride = null, roleCode = null,
        createdAt = 1000L, updatedAt = 1000L, syncedAt = null, isDeleted = false, version = 1L,
        provenance = "CANONICAL_ONLY", sourceContextId = null,
    )
    private val backlog = WorkspaceBacklogEntryEntity(
        id = "entry", workspaceId = owner.id, capabilityInstanceId = "backlog", targetKind = "ORIENTATION",
        targetId = "o", entryOrder = 0L, createdAt = 2000L, updatedAt = 2000L,
        syncedAt = null, isDeleted = false, version = 1L,
    )
    private val attachment = AttachmentEntity(
        id = "attachment", attachmentType = "LINK_ITEM", entityId = "link",
        createdAt = 1000L, updatedAt = 1000L, version = 1L,
    )
    private val connection = WorkspaceConnectionEntity(
        id = "connection", workspaceId = owner.id, capabilityInstanceId = "connections",
        attachmentId = attachment.id, connectionOrder = 0L, createdAt = 2000L, updatedAt = 2000L,
        syncedAt = null, isDeleted = false, version = 1L,
    )

    @Test fun backlogInsertReorderAndRetirementRecoverWithoutAnOwnerEdit() = runBlocking {
        peers { a, b ->
            a.seedBacklog()
            val baseline = delivered(a, b)
            assertTrue(baseline.isFullRoomImage)
            val source = a.db.workspaceBacklogEntryDao()
            val receiver = b.db.workspaceBacklogEntryDao()
            assertNull(receiver.getById(backlog.id))

            source.upsert(listOf(backlog))
            val inserted = assertFullAfter(a, b, baseline)
            assertEquals(backlog, receiver.getById(backlog.id))

            val edited = backlog.copy(entryOrder = 10L, updatedAt = 3000L, version = 2L)
            source.upsert(listOf(edited))
            val updated = assertFullAfter(a, b, inserted)
            assertEquals(edited, receiver.getById(backlog.id))

            val retired = edited.copy(isDeleted = true, updatedAt = 4000L, version = 3L)
            source.upsert(listOf(retired))
            val confirmed = assertFullAfter(a, b, updated)
            assertEquals(retired, receiver.getById(backlog.id))
            assertTrue(receiver.getLive(owner.id).isEmpty())
            compareWithFullMerge(a, b)

            assertEquals(1, source.markSyncedIfVersionMatches(retired.id, retired.version, 5000L))
            assertConfirmedAndIdle(a, b, confirmed)
        }
    }

    @Test fun connectionInsertReorderAndUnlinkRecoverWithoutAnOwnerEdit() = runBlocking {
        peers { a, b ->
            a.seedConnections()
            val baseline = delivered(a, b)
            assertTrue(baseline.isFullRoomImage)
            assertEquals(attachment.id, b.db.attachmentDao().getAll().single().id)
            val source = a.db.workspaceConnectionDao()
            val receiver = b.db.workspaceConnectionDao()
            assertNull(receiver.getById(connection.id))

            source.upsert(listOf(connection))
            val inserted = assertFullAfter(a, b, baseline)
            assertEquals(connection, receiver.getById(connection.id))

            a.db.attachmentDao().insertAttachment(attachment)
            assertEquals(connection, source.getById(connection.id))
            assertEquals(WifiPreferenceRound.Idle, round(a, b))

            val edited = connection.copy(connectionOrder = 10L, updatedAt = 3000L, version = 2L)
            source.upsert(listOf(edited))
            val updated = assertFullAfter(a, b, inserted)
            assertEquals(edited, receiver.getById(connection.id))

            val retired = edited.copy(isDeleted = true, updatedAt = 4000L, version = 3L)
            source.upsert(listOf(retired))
            val confirmed = assertFullAfter(a, b, updated)
            assertEquals(retired, receiver.getById(connection.id))
            assertTrue(receiver.getLive(owner.id).isEmpty())
            compareWithFullMerge(a, b)

            assertEquals(1, source.markSyncedIfVersionMatches(retired.id, retired.version, 5000L))
            assertConfirmedAndIdle(a, b, confirmed)
        }
    }

    @Test fun repeatedFullMergePreservesAndRelaysAReceiverOnlyConnection() = runBlocking {
        peers { a, b ->
            a.seedBacklog()
            a.seedConnections()
            val outgoingBaseline = delivered(a, b)
            val reverseBaseline = (round(b, a, reverse = true) as WifiPreferenceRound.Delivered).receipt.manifest
            b.db.workspaceConnectionDao().upsert(listOf(connection))
            assertNull(a.db.workspaceConnectionDao().getById(connection.id))

            a.db.workspaceBacklogEntryDao().upsert(listOf(backlog))
            assertFullAfter(a, b, outgoingBaseline)
            assertEquals(backlog, b.db.workspaceBacklogEntryDao().getById(backlog.id))
            assertEquals(connection, b.db.workspaceConnectionDao().getById(connection.id))

            val relayed = (round(b, a, reverse = true) as WifiPreferenceRound.Delivered).receipt.manifest
            assertTrue(relayed.isFullRoomImage)
            assertEquals(reverseBaseline.throughInclusive, relayed.fromExclusive)
            assertEquals(connection, a.db.workspaceConnectionDao().getById(connection.id))
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
        }
    }

    @Test fun physicalBacklogRemovalCannotBeAcknowledged() = runBlocking {
        peers { a, b ->
            a.seedBacklog()
            a.db.workspaceBacklogEntryDao().upsert(listOf(backlog))
            val baseline = delivered(a, b)

            a.sql.execSQL("DELETE FROM workspace_backlog_entries WHERE id=?", arrayOf(backlog.id))

            assertNull(a.db.workspaceBacklogEntryDao().getById(backlog.id))
            assertDeletionBlocked(a, b, baseline)
            assertEquals(backlog, b.db.workspaceBacklogEntryDao().getById(backlog.id))
        }
    }

    @Test fun deletingAnAttachmentCascadesConnectionRemovalAndBlocksAcknowledgement() = runBlocking {
        peers { a, b ->
            a.seedConnections()
            a.db.workspaceConnectionDao().upsert(listOf(connection))
            val baseline = delivered(a, b)

            a.sql.execSQL("DELETE FROM attachments WHERE id=?", arrayOf(attachment.id))

            assertNull(a.db.workspaceConnectionDao().getById(connection.id))
            assertDeletionBlocked(a, b, baseline)
            assertEquals(connection, b.db.workspaceConnectionDao().getById(connection.id))
        }
    }

    private suspend fun WifiTestNode.seedBacklog() {
        db.workspaceDao().upsert(listOf(owner))
        db.orientationDao().upsertWorkspaceCapabilities(listOf(capability("backlog", "BACKLOG")))
        orientation()
    }

    private suspend fun WifiTestNode.seedConnections() {
        db.workspaceDao().upsert(listOf(owner))
        db.orientationDao().upsertWorkspaceCapabilities(listOf(capability("connections", "CONNECTIONS")))
        db.linkItemDao().insert(LinkItemEntity(attachment.entityId, RelatedLink(LinkType.URL, "https://example.org"), 1000L))
        db.attachmentDao().insertAttachment(attachment)
    }

    private fun capability(id: String, type: String) = WorkspaceCapabilityInstanceEntity(
        id = id, workspaceId = owner.id, capabilityType = type, instanceKey = "default", capabilityOrder = 0L,
        state = "ACTIVE", configurationVersion = 1, configuration = "{}",
        createdAt = 1000L, updatedAt = 1000L, syncedAt = null, isDeleted = false, version = 1L,
    )

    private suspend fun assertFullAfter(a: WifiTestNode, b: WifiTestNode, previous: WifiDeliveryManifest) =
        delivered(a, b).also {
            assertTrue(it.isFullRoomImage)
            assertEquals(previous.direction, it.direction)
            assertEquals(previous.throughInclusive, it.fromExclusive)
            assertTrue(it.throughInclusive > previous.throughInclusive)
            assertEquals(owner, a.db.workspaceDao().getById(owner.id))
            assertEquals(owner, b.db.workspaceDao().getById(owner.id))
        }

    private suspend fun compareWithFullMerge(a: WifiTestNode, b: WifiTestNode) {
        WifiTestNode.open(context, prefix + "reference", true).use { reference ->
            reference.mergeFullFrom(a)
            assertEquals(reference.db.workspaceBacklogEntryDao().getAll(), b.db.workspaceBacklogEntryDao().getAll())
            assertEquals(reference.db.workspaceConnectionDao().getAll(), b.db.workspaceConnectionDao().getAll())
        }
    }

    private suspend fun assertConfirmedAndIdle(a: WifiTestNode, b: WifiTestNode, confirmed: WifiDeliveryManifest) {
        val sender = a.store.sender(confirmed.direction)
        assertNull(sender.pending)
        assertEquals(confirmed.throughInclusive, sender.acknowledgedThrough)
        assertEquals(WifiPreferenceRound.Idle, round(a, b))
        assertEquals(confirmed, b.store.receiver(confirmed.direction).lastReceipt?.manifest)
    }

    private suspend fun assertDeletionBlocked(a: WifiTestNode, b: WifiTestNode, baseline: WifiDeliveryManifest) {
        assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
        val sender = a.store.sender(baseline.direction)
        assertNull(sender.pending)
        assertEquals(baseline.throughInclusive, sender.acknowledgedThrough)
        assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
    }
}
