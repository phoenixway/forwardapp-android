package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.romankozak.forwardappmobile.core.data.models.entities.AttachmentEntity
import com.romankozak.forwardappmobile.core.data.models.entities.LinkItemEntity
import com.romankozak.forwardappmobile.core.data.models.entities.LinkType
import com.romankozak.forwardappmobile.core.data.models.entities.RelatedLink
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceCapabilityInstanceEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceConnectionEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.sync.bumpSync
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
class WifiAttachmentRecoveryRoomTest : WifiDayCheckpointFixture() {
    private val workspace = WorkspaceEntity(
        id = "owner", nameOverride = "Workspace", descriptionOverride = null, roleCode = null,
        createdAt = 1000L, updatedAt = 1000L, syncedAt = null, isDeleted = false, version = 1L,
        provenance = "CANONICAL_ONLY", sourceContextId = null,
    )
    private val capability = WorkspaceCapabilityInstanceEntity(
        id = "connections", workspaceId = workspace.id, capabilityType = "CONNECTIONS",
        instanceKey = "default", capabilityOrder = 0L, state = "ACTIVE", configurationVersion = 1,
        configuration = "{}", createdAt = 1000L, updatedAt = 1000L,
        syncedAt = null, isDeleted = false, version = 1L,
    )
    private val link = LinkItemEntity(
        id = "link", linkData = RelatedLink(LinkType.URL, "https://example.org/original", "Original"),
        createdAt = 1000L, updatedAt = 1000L, version = 1L,
    )
    private val alternateLink = link.copy(
        id = "alternate", linkData = RelatedLink(LinkType.URL, "https://example.org/alternate", "Alternate"),
    )
    // The Attachment snapshot represents an absent Context owner with an empty string.
    private val attachment = AttachmentEntity(
        id = "attachment", attachmentType = "LINK_ITEM", entityId = link.id, ownerContextId = "",
        createdAt = 1000L, updatedAt = 1000L, version = 1L,
    )
    private val connection = WorkspaceConnectionEntity(
        id = "connection", workspaceId = workspace.id, capabilityInstanceId = capability.id,
        attachmentId = attachment.id, connectionOrder = 0L, createdAt = 1000L, updatedAt = 1000L,
        syncedAt = null, isDeleted = false, version = 1L,
    )

    @Test
    fun isolatedLinkAndAttachmentEditsRecoverWithoutEditingTheConnection() = runBlocking {
        peers { a, b ->
            a.seedConnectedLink()
            val baseline = delivered(a, b)
            assertTrue(baseline.isFullRoomImage)
            assertEquals(link, b.readLink())
            assertEquals(attachment, b.readAttachment())
            b.assertWorkspaceAndConnection()

            val revisedLink = link.copy(
                linkData = RelatedLink(LinkType.URL, "https://example.org/revised", "Revised"),
            ).bumpSync(2000L)
            a.db.linkItemDao().insert(revisedLink)
            val linkRecovery = fullAfter(a, b, baseline)
            assertEquals(revisedLink, b.readLink())
            assertEquals(attachment, b.readAttachment())
            assertEquals(alternateLink, b.db.linkItemDao().getLinkItemById(alternateLink.id))

            val retargeted = attachment.copy(entityId = alternateLink.id).bumpSync(3000L)
            a.db.attachmentDao().insertAttachment(retargeted)
            fullAfter(a, b, linkRecovery)
            assertEquals(retargeted, b.readAttachment())
            assertEquals(revisedLink, b.readLink())
            compareWithFullMerge(a, b)

            val window = WorkspaceOwnerJournal(a.sql).window()
            a.db.linkItemDao().insertAll(listOf(revisedLink.copy(syncedAt = 4000L)))
            a.db.attachmentDao().insertAttachments(listOf(retargeted.copy(syncedAt = 4000L)))
            assertEquals(4000L, a.readLink()?.syncedAt)
            assertEquals(4000L, a.readAttachment()?.syncedAt)
            assertEquals(window, WorkspaceOwnerJournal(a.sql).window())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            assertEquals(revisedLink, b.readLink())
            assertEquals(retargeted, b.readAttachment())
        }
    }

    @Test
    fun importingTheSameFullImageKeepsReceiverOnlyLinksAndDoesNotAdvanceTheJournal() = runBlocking {
        peers { a, b ->
            a.seedConnectedLink()
            val baseline = delivered(a, b)
            val reverseBaseline = (round(b, a, reverse = true) as WifiPreferenceRound.Delivered).receipt.manifest
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))

            val localLink = link.copy(id = "receiver-only")
            b.db.linkItemDao().insert(localLink)
            assertNull(a.db.linkItemDao().getLinkItemById(localLink.id))
            val beforeImports = WorkspaceOwnerJournal(b.sql).window()

            repeat(2) {
                b.mergeFullFrom(a)
                assertEquals(beforeImports, WorkspaceOwnerJournal(b.sql).window())
                assertEquals(localLink, b.db.linkItemDao().getLinkItemById(localLink.id))
                assertEquals(link, b.readLink())
                assertEquals(attachment, b.readAttachment())
                b.assertWorkspaceAndConnection()
            }
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)

            val relay = (round(b, a, reverse = true) as WifiPreferenceRound.Delivered).receipt.manifest
            assertTrue(relay.isFullRoomImage)
            assertEquals(reverseBaseline.throughInclusive, relay.fromExclusive)
            assertEquals(localLink, a.db.linkItemDao().getLinkItemById(localLink.id))

            // The relay is a new change on A. Its echo is a no-op on B.
            fullAfter(a, b, baseline)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
        }
    }

    @Test
    fun physicalLinkRemovalCannotBeAcknowledgedWithTheConnectionIntact() = runBlocking {
        peers { a, b ->
            a.seedConnectedLink()
            val baseline = delivered(a, b)

            a.db.linkItemDao().deleteById(link.id)

            assertNull(a.readLink())
            a.assertWorkspaceAndConnection()
            assertEquals(attachment, a.readAttachment())
            assertDeletionBlocked(a, b, baseline)
            assertEquals(link, b.readLink())
            assertEquals(attachment, b.readAttachment())
            b.assertWorkspaceAndConnection()
        }
    }

    @Test
    fun attachmentRecoveryKeepsLocalRoleAndDoesNotResurrectNewerLinkTombstones() = runBlocking {
        peers { a, b ->
            a.seedConnectedLink()
            val baseline = delivered(a, b)
            val protected = attachment.copy(roleCode = "local-role", isSystem = true)
            b.db.attachmentDao().insertAttachment(protected)
            val retired = link.copy(isDeleted = true).bumpSync(2500L)
            b.db.linkItemDao().insert(retired)
            val revised = attachment.copy(entityId = alternateLink.id).bumpSync(2000L)
            a.db.attachmentDao().insertAttachment(revised)

            fullAfter(a, b, baseline)
            assertEquals(revised.copy(roleCode = protected.roleCode, isSystem = true), b.readAttachment())
            assertEquals(retired, b.readLink())
            b.assertWorkspaceAndConnection()
        }
    }

    @Test
    fun physicalRemovalOfAnUnplacedAttachmentRequiresDeletionEvidence() = runBlocking {
        peers { a, b ->
            a.seedConnectedLink()
            val unplaced = attachment.copy(id = "unplaced-attachment", entityId = alternateLink.id)
            a.db.attachmentDao().insertAttachment(unplaced)
            val baseline = delivered(a, b)
            assertEquals(unplaced, b.db.attachmentDao().getAttachmentById(unplaced.id))

            a.db.attachmentDao().deleteAttachment(unplaced.id)

            assertNull(a.db.attachmentDao().getAttachmentById(unplaced.id))
            assertEquals(alternateLink, a.db.linkItemDao().getLinkItemById(alternateLink.id))
            a.assertWorkspaceAndConnection()
            assertDeletionBlocked(a, b, baseline)
            assertEquals(unplaced, b.db.attachmentDao().getAttachmentById(unplaced.id))
            b.assertWorkspaceAndConnection()
        }
    }

    @Test
    fun failedMixedRecoveryRollsBackAndRetriesTheFrozenImageBeforeDeltas() = runBlocking {
        peers { a, b ->
            a.seed(1)
            a.seedConnectedLink()
            val baseline = delivered(a, b)
            val originalTask = b.db.dayTaskDao().getTaskById("t0")
            val beforeJournal = WorkspaceOwnerJournal(b.sql).window()
            val revisedLink = link.copy(linkData = link.linkData.copy(displayName = "First revision")).bumpSync(2000L)
            val retargeted = attachment.copy(entityId = alternateLink.id).bumpSync(2000L)
            a.db.withTransaction {
                a.db.linkItemDao().insert(revisedLink)
                a.db.attachmentDao().insertAttachment(retargeted)
                a.db.dayTaskDao().updateNotesIfLive("t0", "First edit", 2000L)
            }

            b.sql.execSQL(
                """CREATE TRIGGER fail_attachment_receipt BEFORE UPDATE ON wifi_delivery
                   WHEN NEW.role='RECEIVE' BEGIN SELECT RAISE(ABORT, 'test attachment receipt failure'); END""",
            )
            val failure = requireNotNull(runCatching { round(a, b) }.exceptionOrNull()).stackTraceToString()
            assertTrue(failure, failure.contains("test attachment receipt failure"))
            val sender = a.store.sender(baseline.direction)
            val frozen = requireNotNull(sender.pending)
            assertTrue(frozen.isFullRoomImage)
            assertEquals(baseline.throughInclusive, frozen.fromExclusive)
            assertEquals(baseline.throughInclusive, sender.acknowledgedThrough)
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertEquals(beforeJournal, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(originalTask, b.db.dayTaskDao().getTaskById("t0"))
            assertEquals(link, b.readLink())
            assertEquals(attachment, b.readAttachment())
            b.assertWorkspaceAndConnection()

            b.sql.execSQL("DROP TRIGGER fail_attachment_receipt")
            a.db.dayTaskDao().updateNotesIfLive("t0", "Second edit", 3000L)
            assertEquals(frozen, delivered(a, b))
            assertEquals("First edit", b.db.dayTaskDao().getTaskById("t0")?.notes)
            assertEquals(revisedLink, b.readLink())
            assertEquals(retargeted, b.readAttachment())
            b.assertWorkspaceAndConnection()

            val delta = delivered(a, b)
            assertFalse(delta.isFullRoomImage)
            assertEquals(frozen.throughInclusive, delta.fromExclusive)
            assertEquals("Second edit", b.db.dayTaskDao().getTaskById("t0")?.notes)
            compareWithFullMerge(a, b)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    private suspend fun WifiTestNode.seedConnectedLink() {
        db.workspaceDao().upsert(listOf(workspace))
        db.orientationDao().upsertWorkspaceCapabilities(listOf(capability))
        db.linkItemDao().insertAll(listOf(link, alternateLink))
        db.attachmentDao().insertAttachment(attachment)
        db.workspaceConnectionDao().upsert(listOf(connection))
    }

    private suspend fun WifiTestNode.readLink() = db.linkItemDao().getLinkItemById(link.id)

    private suspend fun WifiTestNode.readAttachment() = db.attachmentDao().getAttachmentById(attachment.id)

    private suspend fun WifiTestNode.assertWorkspaceAndConnection() {
        assertEquals(workspace, db.workspaceDao().getById(workspace.id))
        assertEquals(connection, db.workspaceConnectionDao().getById(connection.id))
    }

    private suspend fun fullAfter(a: WifiTestNode, b: WifiTestNode, previous: WifiDeliveryManifest) =
        delivered(a, b).also {
            assertTrue(it.isFullRoomImage)
            assertEquals(previous.direction, it.direction)
            assertEquals(previous.throughInclusive, it.fromExclusive)
            assertTrue(it.throughInclusive > previous.throughInclusive)
            a.assertWorkspaceAndConnection()
            b.assertWorkspaceAndConnection()
        }

    private suspend fun compareWithFullMerge(a: WifiTestNode, b: WifiTestNode) {
        WifiTestNode.open(context, prefix + "reference", true).use { reference ->
            reference.mergeFullFrom(a)
            assertEquals(
                reference.db.linkItemDao().getAllEntities().toSet(),
                b.db.linkItemDao().getAllEntities().toSet(),
            )
            assertEquals(reference.readAttachment(), b.readAttachment())
            reference.assertWorkspaceAndConnection()
            b.assertWorkspaceAndConnection()
        }
    }

    private suspend fun assertDeletionBlocked(a: WifiTestNode, b: WifiTestNode, baseline: WifiDeliveryManifest) {
        assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
        val sender = a.store.sender(baseline.direction)
        assertNull(sender.pending)
        assertEquals(baseline.throughInclusive, sender.acknowledgedThrough)
        assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
    }
}
