package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.toWorkspaceSnapshot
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
class WifiResolutionCaptureRoomTest : WifiDayCheckpointFixture() {
    private val workspace = WorkspaceEntity("work", "Work", null, null, 100, 300, null, false, 3, "STANDALONE")
    private fun fingerprint(owner: WorkspaceEntity) =
        WorkspaceLifecycleBranch(SnapshotBundle(), owner.toWorkspaceSnapshot()).fingerprint

    private fun proof(deletedName: String): String {
        val live = workspace.copy(version = 1, updatedAt = 100)
        val deleted = workspace.copy(version = 2, updatedAt = 200, nameOverride = deletedName, isDeleted = true)
        return "1:${fingerprint(live)}:${fingerprint(deleted)}:${fingerprint(workspace)}"
    }

    private suspend fun WifiTestNode.remember(value: String, version: Long = workspace.version) =
        db.withTransaction { WorkspaceLifecycleChoices(db).remember(workspace.id, version, false, value) }

    private fun WifiTestNode.resolution() = readWorkspaceResolutions(sql)[workspace.id]

    @Test fun proofOnlyDeltaRelaysOnceAndRepeatedProofIsIdle() = runBlocking {
        peers { a, b ->
            a.db.workspaceDao().upsert(listOf(workspace))
            val baseline = delivered(a, b)
            assertTrue(baseline.isFullRoomImage)
            assertTrue((round(b, a, true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            val first = proof("Retired")
            a.remember(first)
            val delta = delivered(a, b)
            assertFalse(delta.isFullRoomImage)
            assertEquals(baseline.throughInclusive + 1, delta.throughInclusive)
            assertEquals(workspace, b.db.workspaceDao().getById(workspace.id))
            assertEquals(first, b.resolution())
            assertFalse((round(b, a, true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            a.remember(first)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            assertEquals(WifiPreferenceRound.Idle, round(b, a, true))

            val revised = proof("Retired elsewhere")
            a.remember(revised)
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(revised, b.resolution())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun staleAndRolledBackProofsStayLocalAndActiveRemovalRequiresEvidence() = runBlocking {
        peers { a, b ->
            a.db.workspaceDao().upsert(listOf(workspace))
            delivered(a, b)
            val first = proof("Old")
            a.remember(first, version = 2L)
            assertNull(a.resolution())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            val abort = runCatching {
                a.db.withTransaction {
                    a.remember(first)
                    error("rollback proof")
                }
            }
            assertEquals("rollback proof", abort.exceptionOrNull()?.message)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            a.remember(first)
            val confirmed = delivered(a, b)
            assertEquals(first, b.resolution())
            a.sql.execSQL("DELETE FROM workspace_resolutions WHERE id=?", arrayOf(workspace.id))
            assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
            assertEquals(confirmed, b.store.receiver(confirmed.direction).lastReceipt?.manifest)
            assertEquals(first, b.resolution())
        }
    }
}
