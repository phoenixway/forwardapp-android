package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.romankozak.forwardappmobile.core.data.models.entities.AttachmentEntity
import com.romankozak.forwardappmobile.core.data.models.entities.LinkItemEntity
import com.romankozak.forwardappmobile.core.data.models.entities.LinkType
import com.romankozak.forwardappmobile.core.data.models.entities.RelatedLink
import com.romankozak.forwardappmobile.core.data.models.entities.tactical.TacticalMission
import com.romankozak.forwardappmobile.core.data.models.entities.tactical.TacticalMissionAttachmentCrossRef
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
class WifiMissionAttachmentRecoveryRoomTest : WifiDayCheckpointFixture() {
    private val mission = TacticalMission(
        id = 31L, title = "Mission", description = null, deadline = 10000L, projectId = null,
        createdAt = 1000L, updatedAt = 1000L, version = 1L,
    )
    private val otherMission = mission.copy(id = 32L, title = "Other mission")
    private val first = TacticalMissionAttachmentCrossRef(mission.id, "attachment-a")
    private val sameMission = first.copy(attachmentId = "attachment-b")
    private val sameAttachment = first.copy(missionId = otherMission.id)

    @Test
    fun linkOnlyRecoveryPreservesBothPartsOfTheCompositeKey() = runBlocking {
        peers { a, b ->
            a.seedMissionAttachments()
            val baseline = delivered(a, b)
            val baselineMissions = b.db.tacticalMissionDao().getAllMissionsSync().toSet()
            assertEquals(setOf(mission, otherMission), baselineMissions)
            assertTrue(b.missionLinks().isEmpty())

            a.db.withTransaction {
                a.insertLink(first)
                a.insertLink(sameMission)
                a.insertLink(sameAttachment)
            }

            fullAfter(a, b, baseline)
            assertEquals(setOf(first, sameMission, sameAttachment), b.missionLinks())
            assertEquals(baselineMissions, b.db.tacticalMissionDao().getAllMissionsSync().toSet())
            assertTrue(b.db.planningDao().getAllCommitments().isEmpty())
            WifiTestNode.open(context, prefix + "reference", true).use { reference ->
                reference.mergeFullFrom(a)
                assertEquals(reference.missionLinks(), b.missionLinks())
            }
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test
    fun missionRevisionAndOrdinaryFullReplayKeepTheReceiversLinksAndEchoToIdle() = runBlocking {
        peers { a, b ->
            a.seedMissionAttachments()
            a.insertLink(first)
            val baseline = delivered(a, b)
            val reverseBaseline = (round(b, a, reverse = true) as WifiPreferenceRound.Delivered).receipt.manifest

            b.insertLink(sameMission)
            val revised = mission.copy(title = "Revised mission", updatedAt = 2000L, version = 2L)
            a.db.tacticalMissionDao().updateMission(revised)
            val recovery = fullAfter(a, b, baseline)
            assertEquals(revised, b.db.tacticalMissionDao().getMissionById(mission.id))
            assertEquals(setOf(first, sameMission), b.missionLinks())
            assertEquals(setOf(first), a.missionLinks())

            val beforeReplay = WorkspaceOwnerJournal(b.sql).window()
            repeat(2) {
                b.mergeFullFrom(a)
                assertEquals(revised, b.db.tacticalMissionDao().getMissionById(mission.id))
                assertEquals(setOf(first, sameMission), b.missionLinks())
                assertEquals(beforeReplay, WorkspaceOwnerJournal(b.sql).window())
                assertEquals(recovery, b.store.receiver(recovery.direction).lastReceipt?.manifest)
            }

            val relay = (round(b, a, reverse = true) as WifiPreferenceRound.Delivered).receipt.manifest
            assertTrue(relay.isFullRoomImage)
            assertEquals(reverseBaseline.throughInclusive, relay.fromExclusive)
            assertEquals(setOf(first, sameMission), a.missionLinks())
            fullAfter(a, b, recovery)
            assertEquals(setOf(first, sameMission), b.missionLinks())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
        }
    }

    @Test
    fun physicalUnlinkRequiresDeletionEvidence() = runBlocking {
        assertLinkRemovalBlocked(emptySet()) { node ->
            node.db.tacticalMissionDao().deleteMissionAttachmentCrossRef(first.missionId, first.attachmentId)
        }
    }

    @Test
    fun changingMissionIdRequiresDeletionEvidence() = runBlocking {
        assertLinkRemovalBlocked(setOf(sameAttachment)) { node ->
            node.sql.execSQL(
                "UPDATE tactical_mission_attachment_cross_ref SET missionId = ? WHERE missionId = ? AND attachmentId = ?",
                arrayOf<Any>(otherMission.id, first.missionId, first.attachmentId),
            )
        }
    }

    @Test
    fun changingAttachmentIdRequiresDeletionEvidence() = runBlocking {
        assertLinkRemovalBlocked(setOf(sameMission)) { node ->
            node.sql.execSQL(
                "UPDATE tactical_mission_attachment_cross_ref SET attachmentId = ? WHERE missionId = ? AND attachmentId = ?",
                arrayOf<Any>(sameMission.attachmentId, first.missionId, first.attachmentId),
            )
        }
    }

    @Test
    fun failedMixedDayAndLinkRecoveryRetriesTheFrozenImageBeforeSendingDeltas() = runBlocking {
        peers { a, b ->
            a.seed(1)
            a.seedMissionAttachments()
            val baseline = delivered(a, b)
            val originalTask = b.db.dayTaskDao().getTaskById("t0")
            val beforeJournal = WorkspaceOwnerJournal(b.sql).window()
            a.db.withTransaction {
                a.insertLink(first)
                a.db.dayTaskDao().updateNotesIfLive("t0", "Frozen notes", 2000L)
            }

            b.sql.execSQL(
                """CREATE TRIGGER fail_mission_attachment_receipt BEFORE UPDATE ON wifi_delivery
                   WHEN NEW.role='RECEIVE' BEGIN SELECT RAISE(ABORT, 'test mission attachment receipt failure'); END""",
            )
            val failure = requireNotNull(runCatching { round(a, b) }.exceptionOrNull()).stackTraceToString()
            assertTrue(failure, failure.contains("test mission attachment receipt failure"))
            val sender = a.store.sender(baseline.direction)
            val frozen = requireNotNull(sender.pending)
            assertTrue(frozen.isFullRoomImage)
            assertEquals(baseline.throughInclusive, frozen.fromExclusive)
            assertEquals(baseline.throughInclusive, sender.acknowledgedThrough)
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertEquals(beforeJournal, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(originalTask, b.db.dayTaskDao().getTaskById("t0"))
            assertTrue(b.missionLinks().isEmpty())

            b.sql.execSQL("DROP TRIGGER fail_mission_attachment_receipt")
            a.db.dayTaskDao().updateNotesIfLive("t0", "Later notes", 3000L)
            assertEquals(frozen, delivered(a, b))
            assertEquals("Frozen notes", b.db.dayTaskDao().getTaskById("t0")?.notes)
            assertEquals(setOf(first), b.missionLinks())

            val delta = delivered(a, b)
            assertFalse(delta.isFullRoomImage)
            assertEquals(frozen.throughInclusive, delta.fromExclusive)
            assertEquals("Later notes", b.db.dayTaskDao().getTaskById("t0")?.notes)
            assertEquals(setOf(first), b.missionLinks())
            compareFullMerge(a, b)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    private suspend fun WifiTestNode.seedMissionAttachments() {
        db.tacticalMissionDao().insertMissions(listOf(mission, otherMission))
        val link = LinkItemEntity(
            id = "link", linkData = RelatedLink(LinkType.URL, "https://example.org/mission", "Mission link"),
            createdAt = 1000L, updatedAt = 1000L, version = 1L,
        )
        db.linkItemDao().insert(link)
        db.attachmentDao().insertAttachments(listOf(first.attachmentId, sameMission.attachmentId).map { id ->
            AttachmentEntity(
                id = id, attachmentType = "LINK_ITEM", entityId = link.id, ownerContextId = "",
                createdAt = 1000L, updatedAt = 1000L, version = 1L,
            )
        })
    }

    private suspend fun WifiTestNode.insertLink(ref: TacticalMissionAttachmentCrossRef) =
        db.tacticalMissionDao().insertMissionAttachmentCrossRef(ref)

    private suspend fun WifiTestNode.missionLinks() =
        db.tacticalMissionDao().getAllMissionAttachmentCrossRefs().toSet()

    private suspend fun fullAfter(a: WifiTestNode, b: WifiTestNode, previous: WifiDeliveryManifest) =
        delivered(a, b).also {
            assertTrue(it.isFullRoomImage)
            assertEquals(previous.direction, it.direction)
            assertEquals(previous.throughInclusive, it.fromExclusive)
            assertTrue(it.throughInclusive > previous.throughInclusive)
        }

    private suspend fun assertLinkRemovalBlocked(
        remainingLinks: Set<TacticalMissionAttachmentCrossRef>,
        remove: suspend (WifiTestNode) -> Unit,
    ) {
        peers { a, b ->
            a.seedMissionAttachments()
            a.insertLink(first)
            val baseline = delivered(a, b)
            val beforeJournal = WorkspaceOwnerJournal(b.sql).window()
            remove(a)

            assertEquals(remainingLinks, a.missionLinks())
            assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
            val sender = a.store.sender(baseline.direction)
            assertNull(sender.pending)
            assertEquals(baseline.throughInclusive, sender.acknowledgedThrough)
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertEquals(beforeJournal, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(setOf(first), b.missionLinks())
        }
    }
}
