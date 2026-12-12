package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.data.orientation.SemanticDeletionRoomFixture
import com.romankozak.forwardappmobile.data.orientation.storeCanonicalPayload
import com.romankozak.forwardappmobile.data.workspace.WorkspacePresentationPreferencesRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WorkspaceOwnerDeliveryContractTest {
    private suspend fun SemanticDeletionRoomFixture.export() = snapshot().copy(
        workspacePresentationPreferences = db.workspacePresentationPreferencesDao().getAll().map { it.toTransportSnapshot() },
    )

    private suspend fun SemanticDeletionRoomFixture.receive(bundle: SnapshotBundle) = db.withTransaction {
        dao.storeCanonicalPayload(bundle, true, db.workspaceDao(), false)
        db.mergeWorkspacePresentationPreferences(bundle.workspacePresentationPreferences)
    }

    @Test fun emptyPeerForwardsOwnerAndPreferenceThenRelaysDeletionToOfflinePeer() = runBlocking {
        SemanticDeletionRoomFixture().use { b ->
            SemanticDeletionRoomFixture().use { c ->
                val stale = SemanticDeletionRoomFixture().use { a ->
                    a.workspace()
                    WorkspacePresentationPreferencesRepository(a.db, a.db.workspaceDao(), a.db.workspacePresentationPreferencesDao())
                        .setShowCheckboxes("workspace", true, 5)
                    val first = a.export()
                    b.receive(first)
                    c.receive(b.export())
                    assertEquals(true, c.db.workspacePresentationPreferencesDao().getForLiveWorkspace("workspace")?.showCheckboxes)
                    val owner = requireNotNull(a.db.workspaceDao().getById("workspace"))
                    a.db.workspaceDao().upsert(listOf(owner.copy(isDeleted = true, version = 2, updatedAt = 10)))
                    b.receive(a.export())
                    first
                }
                val forwarded = b.export()
                c.receive(forwarded)
                c.receive(stale)
                c.receive(forwarded)
                assertEquals(true, c.db.workspaceDao().getById("workspace")?.isDeleted)
                assertNull(c.db.workspacePresentationPreferencesDao().getForLiveWorkspace("workspace"))
                assertEquals(stale.workspacePresentationPreferences, c.export().workspacePresentationPreferences)
            }
        }
    }
}
