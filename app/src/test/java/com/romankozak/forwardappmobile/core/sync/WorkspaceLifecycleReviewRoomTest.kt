package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.toWorkspaceSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceInboxRecordSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.tactical.tactical.TacticalMissionSnapshot
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceCapabilityInstanceEntity
import com.romankozak.forwardappmobile.data.orientation.SemanticDeletionRoomFixture
import com.romankozak.forwardappmobile.data.orientation.storeCanonicalPayload
import com.romankozak.forwardappmobile.data.hierarchy.container.H1StructuralParent
import com.romankozak.forwardappmobile.shared.core.domain.hierarchy.HierarchyTargetRef
import com.romankozak.forwardappmobile.shared.core.domain.hierarchy.HierarchyTargetType
import com.romankozak.forwardappmobile.shared.core.domain.hierarchy.PlacementId
import com.romankozak.forwardappmobile.data.workspace.CanonicalWorkspaceInboxSyncStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WorkspaceLifecycleReviewRoomTest {
    private val SemanticDeletionRoomFixture.inbox get() =
        CanonicalWorkspaceInboxSyncStore(db, db.workspaceInboxRecordDao(), db.workspaceDao(), dao)
    private val SemanticDeletionRoomFixture.choices get() = WorkspaceLifecycleChoices(db)

    private suspend fun SemanticDeletionRoomFixture.export(): SnapshotBundle = db.withTransaction {
        val proofs = choices.resolutions()
        snapshot().copy(workspaces = db.workspaceDao().getAll().map {
            it.toWorkspaceSnapshot().copy(lifecycleResolution = proofs[it.id])
        }, workspaceInboxRecords = inbox.loadAll())
    }

    private suspend fun SemanticDeletionRoomFixture.receive(bundle: SnapshotBundle, fail: Boolean = false) {
        db.mergeWithWorkspaceReview(bundle, { export() }) {
            dao.storeCanonicalPayload(it, true, db.workspaceDao(), false)
            inbox.mergeIncoming(it.workspaceInboxRecords)
            admitCanonicalHierarchyStreams(db, it, false)
            if (fail) error("late rollback")
        }
    }

    private suspend fun SemanticDeletionRoomFixture.seed(deleted: Boolean) {
        workspace()
        val row = requireNotNull(db.workspaceDao().getById("workspace"))
        db.workspaceDao().upsert(listOf(row.copy(isDeleted = deleted, version = if (deleted) 2 else 4,
            nameOverride = if (deleted) "Before" else "Offline")))
        dao.upsertWorkspaceCapabilities(listOf(WorkspaceCapabilityInstanceEntity(
            "inbox", "workspace", "INBOX", "default", 0, "ACTIVE", 1, "{}", 1, 2, null, deleted, if (deleted) 2 else 1,
        )))
        if (!deleted) inbox.mergeIncoming(listOf(WorkspaceInboxRecordSnapshot(
            "new", "workspace", "inbox", "Only on B", 1, 2, 2, 1, false,
        )))
        if (!deleted) h1.addAppearance(HierarchyTargetRef(HierarchyTargetType.WORKSPACE, "workspace"),
            H1StructuralParent.Root, now = 20, id = PlacementId("appearance"))
    }

    @Test fun keepPublishesLiveBranchAndRestoresIncomingInbox() = runBlocking { exercise(false, true) }
    @Test fun deleteIncludesOfflineContentAndReplaysWithoutResurrection() = runBlocking { exercise(true, false) }
    @Test fun keepLocalAgainstRemoteDeletion() = runBlocking { exercise(false, false) }
    @Test fun confirmLocalDeletionAgainstIncomingEdits() = runBlocking { exercise(true, true) }

    private suspend fun exercise(delete: Boolean, localDeleted: Boolean) {
        SemanticDeletionRoomFixture().use { local ->
            SemanticDeletionRoomFixture().use { remote ->
                local.seed(localDeleted)
                remote.seed(!localDeleted)
                val before = local.export()
                val other = remote.export()
                assertTrue(runCatching { local.receive(other) }.exceptionOrNull() is WorkspaceReviewRequired)
                val review = local.choices.pending().single()
                assertEquals(1, review.records)
                assertEquals(1, review.placements)
                assertEquals("Only on B", review.example)
                assertEquals(before.workspaces, local.export().workspaces)
                assertTrue(local.choices.choose(review, delete))
                assertEquals("late rollback", runCatching { local.receive(other, fail = true) }.exceptionOrNull()?.message)
                assertEquals(before.workspaceInboxRecords, local.export().workspaceInboxRecords)
                assertEquals(delete, local.choices.pending().single().choice)
                local.receive(other)
                val resolved = local.export()
                assertEquals(delete, resolved.workspaces!!.single().isDeleted)
                assertTrue(resolved.workspaces!!.single().version > 4)
                assertNotNull(resolved.workspaces!!.single().lifecycleResolution)
                assertEquals(delete, resolved.workspaceInboxRecords!!.single().isDeleted)
                assertEquals(delete, resolved.hierarchyPlacements!!.single().isDeleted)
                assertTrue(local.choices.pending().isEmpty())
                remote.receive(resolved)
                assertEquals(resolved.workspaces, remote.export().workspaces)
                local.receive(other)
                assertEquals(resolved.workspaceInboxRecords, local.export().workspaceInboxRecords)
                SemanticDeletionRoomFixture().use { third ->
                    third.seed(!delete)
                    third.receive(remote.export())
                    assertEquals(resolved.workspaces, third.export().workspaces)
                    assertEquals(resolved.workspaceInboxRecords, third.export().workspaceInboxRecords)
                    assertEquals(resolved.hierarchyPlacements, third.export().hierarchyPlacements)
                }
            }
        }
    }

    @Test fun newMissionAfterChoiceBlocksDeletionUntilOwnershipIsResolved() = runBlocking {
        SemanticDeletionRoomFixture().use { local ->
            SemanticDeletionRoomFixture().use { remote ->
                local.seed(true)
                remote.seed(false)
                val incoming = remote.export()
                assertTrue(runCatching { local.receive(incoming) }.exceptionOrNull() is WorkspaceReviewRequired)
                val first = local.choices.pending().single()
                assertTrue(local.choices.choose(first, true))
                val mission = TacticalMissionSnapshot(1, "Linked", null, null, 50, "TODO", "HIGH", "workspace", null, null)
                val withMission = incoming.copy(tacticalMissions = listOf(mission))
                assertTrue(runCatching { local.receive(withMission) }.exceptionOrNull() is WorkspaceReviewRequired)
                val updated = local.choices.pending().single()
                assertTrue(updated.blocked)
                assertNull(updated.choice)
                assertFalse(local.choices.choose(updated, true))
                assertTrue(local.choices.choose(updated, false))
                local.receive(withMission)
                assertFalse(local.export().workspaces!!.single().isDeleted)
            }
        }
    }

    @Test fun newOfflineRecordRequiresFreshReview() = runBlocking {
        SemanticDeletionRoomFixture().use { local ->
            SemanticDeletionRoomFixture().use { remote ->
                local.seed(false)
                remote.seed(true)
                val incoming = remote.export()
                assertTrue(runCatching { local.receive(incoming) }.isFailure)
                val first = local.choices.pending().single()
                assertTrue(local.choices.choose(first, true))
                local.inbox.mergeIncoming(listOf(local.inbox.loadAll().single().copy(id = "second", order = 2)))
                assertTrue(runCatching { local.receive(incoming) }.exceptionOrNull() is WorkspaceReviewRequired)
                assertEquals(2, local.choices.pending().single().records)
                assertFalse(local.choices.choose(first, true))
            }
        }
    }
}
