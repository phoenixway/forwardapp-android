package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.AspectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.ManagedSubjectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceBindingEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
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
class WifiSubjectBindingOrderRoomTest : WifiDayCheckpointFixture() {
    private val workspace = WorkspaceEntity(
        id = "workspace",
        nameOverride = "Work",
        descriptionOverride = null,
        roleCode = null,
        createdAt = 2000L,
        updatedAt = 2000L,
        syncedAt = null,
        isDeleted = false,
        version = 1L,
        provenance = "STANDALONE",
    )
    private val bound = ManagedSubjectEntity("bound", "ASPECT", "Bound aspect", "Semantic text", 2000L, 2000L, null, false, 1L)
    private val aspect = AspectEntity(bound.id, null, 0L, false)
    private val binding = WorkspaceBindingEntity(
        id = "binding",
        workspaceId = workspace.id,
        subjectId = bound.id,
        bindingType = "EMBODIES",
        isPrimary = true,
        bindingOrder = 0L,
        createdAt = 2000L,
        updatedAt = 2000L,
        syncedAt = null,
        isDeleted = false,
        version = 1L,
    )

    @Test fun subjectBeforeBindingDeliversAsWorkspaceDelta() = runBlocking {
        verifyBindingOrder(bindingFirst = false)
    }

    @Test fun bindingBeforeSubjectDeliversAsWorkspaceDelta() = runBlocking {
        verifyBindingOrder(bindingFirst = true)
    }

    @Test fun unboundEditInSameTransactionRequiresFullRecoveryBeforeResumingDeltas() = runBlocking {
        peers { a, b ->
            WifiTestNode.open(context, prefix + "reference", true).use { reference ->
                val unbound = bound.copy(id = "unbound", title = "Unbound aspect", createdAt = 1000L, updatedAt = 1000L)
                a.db.withTransaction {
                    a.db.orientationDao().upsertManagedSubjects(listOf(unbound))
                    a.db.orientationDao().upsertAspects(listOf(AspectEntity(unbound.id, null, 1L, false)))
                }
                val baseline = delivered(a, b)
                assertTrue(baseline.isFullRoomImage)
                reference.mergeFullFrom(a)
                assertEquals(unbound, b.db.orientationDao().getManagedSubject(unbound.id))
                assertEquals(WifiPreferenceRound.Idle, round(a, b))

                val edited = unbound.copy(title = "Edited unbound aspect", updatedAt = 2000L, version = 2L)
                a.db.withTransaction {
                    a.db.workspaceDao().upsert(listOf(workspace))
                    a.insertBoundSubject(bindingFirst = false)
                    a.db.orientationDao().upsertManagedSubjects(listOf(edited))
                }

                val recovery = delivered(a, b)
                assertTrue(recovery.isFullRoomImage)
                assertAdvance(a, b, baseline, recovery)
                assertBranch(b, workspace)
                assertEquals(edited, b.db.orientationDao().getManagedSubject(unbound.id))
                reference.mergeFullFrom(a)
                assertBranch(reference, workspace)
                assertEquals(
                    reference.db.orientationDao().getManagedSubject(unbound.id),
                    b.db.orientationDao().getManagedSubject(unbound.id),
                )
                assertEquals(WifiPreferenceRound.Idle, round(a, b))

                val renamed = workspace.copy(nameOverride = "Renamed work", updatedAt = 3000L, version = 2L)
                a.db.workspaceDao().upsert(listOf(renamed))
                val delta = delivered(a, b)
                assertFalse(delta.isFullRoomImage)
                assertAdvance(a, b, recovery, delta)
                assertBranch(b, renamed)
                assertEquals(WifiPreferenceRound.Idle, round(a, b))
            }
        }
    }

    private suspend fun verifyBindingOrder(bindingFirst: Boolean) = peers { a, b ->
        WifiTestNode.open(context, prefix + "reference", true).use { reference ->
            a.db.workspaceDao().upsert(listOf(workspace))
            val baseline = delivered(a, b)
            assertTrue(baseline.isFullRoomImage)
            reference.mergeFullFrom(a)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            assertEquals(workspace, b.db.workspaceDao().getById(workspace.id))
            assertNull(b.db.orientationDao().getManagedSubject(bound.id))
            assertTrue(b.db.orientationDao().getAllWorkspaceBindings().isEmpty())

            a.db.withTransaction { a.insertBoundSubject(bindingFirst) }

            val delta = delivered(a, b)
            assertFalse(delta.isFullRoomImage)
            assertAdvance(a, b, baseline, delta)
            assertBranch(b, workspace)
            reference.mergeFullFrom(a)
            assertBranch(reference, workspace)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    // The binding has no physical endpoint foreign key. Write both orders directly to exercise capture.
    private suspend fun WifiTestNode.insertBoundSubject(bindingFirst: Boolean) {
        val dao = db.orientationDao()
        if (bindingFirst) dao.upsertWorkspaceBindings(listOf(binding))
        dao.upsertManagedSubjects(listOf(bound))
        dao.upsertAspects(listOf(aspect))
        if (!bindingFirst) dao.upsertWorkspaceBindings(listOf(binding))
    }

    private suspend fun assertBranch(node: WifiTestNode, expectedWorkspace: WorkspaceEntity) {
        assertEquals(expectedWorkspace, node.db.workspaceDao().getById(workspace.id))
        val dao = node.db.orientationDao()
        assertEquals(bound, dao.getManagedSubject(bound.id))
        assertEquals(aspect, dao.getAspect(bound.id))
        assertEquals(listOf(binding), dao.getWorkspaceBindingsByIds(listOf(binding.id)))
    }

    private suspend fun assertAdvance(
        a: WifiTestNode,
        b: WifiTestNode,
        previous: WifiDeliveryManifest,
        next: WifiDeliveryManifest,
    ) {
        assertEquals(previous.direction, next.direction)
        assertEquals(previous.throughInclusive, next.fromExclusive)
        assertTrue(next.throughInclusive > previous.throughInclusive)
        assertEquals(next.throughInclusive, a.store.sender(next.direction).acknowledgedThrough)
        assertEquals(next, b.store.receiver(next.direction).lastReceipt?.manifest)
    }
}
