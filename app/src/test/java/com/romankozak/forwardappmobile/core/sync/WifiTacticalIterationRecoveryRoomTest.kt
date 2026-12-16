package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.entities.tactical.TacticalIteration
import com.romankozak.forwardappmobile.core.data.models.entities.tactical.TacticalIterationStatus
import com.romankozak.forwardappmobile.data.planning.tactical.CanonicalTacticalPlanningAdapter
import com.romankozak.forwardappmobile.data.planning.tactical.CanonicalTacticalPlanningAuthorityActivator
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.sync.WifiDeliveryManifest
import io.mockk.mockk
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
class WifiTacticalIterationRecoveryRoomTest : WifiDayCheckpointFixture() {
    private val draft = TacticalIteration(
        id = "cycle", title = "Cycle", startedAt = 1000L, plannedEndAt = 9000L,
        status = TacticalIterationStatus.DRAFT, weekKey = "2026-W40",
        createdAt = 1000L, updatedAt = 1000L, version = 1L,
    )
    private val started = draft.copy(
        startedAt = 2000L, status = TacticalIterationStatus.ACTIVE, updatedAt = 2000L, version = 2L,
    )
    private val closed = started.copy(
        closedAt = 3000L, status = TacticalIterationStatus.CLOSED, updatedAt = 3000L, version = 3L,
    )

    // Real canonical ingress and projection. The two legacy adopters are never used by this format.
    private fun activator(db: AppDatabase) =
        CanonicalTacticalPlanningAuthorityActivator(db, mockk(relaxed = true), mockk(relaxed = true))

    override fun configureTacticalMerge(db: AppDatabase, stores: MutableMap<Class<*>, Any>) {
        stores[CanonicalTacticalPlanningAuthorityActivator::class.java] = activator(db)
    }

    @Test fun standaloneStartCloseAndRetirementNeedNoPlanningOrMissionEdit() = runBlocking {
        peers { a, b ->
            val baseline = delivered(a, b)
            val dao = a.db.tacticalIterationDao()
            dao.insert(draft)
            val created = fullAfter(a, b, baseline)
            assertEquals(draft, b.iteration())
            dao.startIteration(draft.id, started.startedAt)
            val active = fullAfter(a, b, created)
            assertEquals(started, b.iteration())
            dao.closeIteration(draft.id, requireNotNull(closed.closedAt))
            val ended = fullAfter(a, b, active)
            assertEquals(closed, b.iteration())
            assertNull(b.db.planningDao().getScope(draft.id))
            assertNull(b.db.tacticalPlanningScopeExtensionDao().get(draft.id))
            assertTrue(b.db.tacticalMissionDao().getAllMissionsSync().isEmpty())

            val retired = closed.copy(isDeleted = true, version = 4L, updatedAt = 4000L)
            dao.insertAll(listOf(retired))
            val retirement = fullAfter(a, b, ended)
            assertEquals(retired, b.iteration())
            val before = WorkspaceOwnerJournal(b.sql).window()
            repeat(2) { b.mergeFullFrom(a) }
            assertEquals(before, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(retired, b.iteration())
            val sender = WorkspaceOwnerJournal(a.sql).window()
            dao.insert(retired.copy(syncedAt = 5000L))
            assertEquals(sender, WorkspaceOwnerJournal(a.sql).window())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))

            dao.deleteAll()
            assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
            assertNull(a.store.sender(retirement.direction).pending)
            assertUnadvanced(a, b, retirement)
            assertEquals(retired, b.iteration())
        }
    }

    @Test fun newerStandaloneReceiverWinsWithoutInventingCanonicalState() = runBlocking {
        peers { a, b ->
            a.db.tacticalIterationDao().insert(draft)
            val baseline = delivered(a, b)
            b.db.tacticalIterationDao().update(closed)
            a.db.tacticalIterationDao().update(started.copy(updatedAt = 5000L))
            val before = WorkspaceOwnerJournal(b.sql).window()
            fullAfter(a, b, baseline)
            assertEquals(before, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(closed, b.iteration())
            assertNull(b.db.planningDao().getScope(draft.id))
        }
    }

    @Test fun canonicalProjectionUsesWinningScopeAndExtensionWithoutStaleEcho() = runBlocking {
        peers { a, b ->
            val author = a.runtime()
            author.saveIteration(draft)
            val baseline = delivered(a, b)
            assertEquals(draft, b.iteration())
            val reverse = (round(b, a, reverse = true) as WifiPreferenceRound.Delivered).receipt.manifest
            author.saveIteration(started)
            b.runtime().saveIteration(closed)
            val before = WorkspaceOwnerJournal(b.sql).window()
            val forward = fullAfter(a, b, baseline)
            assertEquals(closed, b.iteration())
            assertEquals(before, WorkspaceOwnerJournal(b.sql).window())
            fullAfter(b, a, reverse, reverse = true)
            assertEquals(closed, a.iteration())
            assertEquals(closed, author.getById(draft.id))
            assertEquals("CLOSED", a.db.planningDao().getScope(draft.id)?.lifecycle)
            assertEquals(closed.closedAt, a.db.tacticalPlanningScopeExtensionDao().get(draft.id)?.closedAt)
            fullAfter(a, b, forward)
            assertEquals(before, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
            WifiTestNode.open(context, prefix + "reference", true).use { reference ->
                reference.mergeFullFrom(a)
                assertEquals(closed, reference.iteration())
            }
        }
    }

    @Test fun carrierOnlyStartCannotOverrideCanonicalDraftOrAdvanceReceipt() = runBlocking {
        peers { a, b ->
            a.runtime().saveIteration(draft)
            val baseline = delivered(a, b)
            a.db.tacticalIterationDao().startIteration(draft.id, started.startedAt)
            assertEquals(started, a.iteration())
            assertEquals(draft, a.runtime().getById(draft.id))
            assertBlocked(a, b, baseline, "disagrees with its canonical scope")
            assertEquals(draft, b.iteration())
            assertEquals(draft, b.runtime().getById(draft.id))
        }
    }

    @Test fun unrelatedImageDoesNotEraseReceiverProjectionDrift() = runBlocking {
        peers { a, b ->
            a.runtime().saveIteration(draft)
            val baseline = delivered(a, b)
            b.db.tacticalIterationDao().update(started)
            a.db.tacticalIterationDao().insert(draft.copy(id = "legacy"))
            assertBlocked(a, b, baseline, "disagrees with its canonical scope")
            assertEquals(started, b.iteration())
            assertNull(b.db.tacticalIterationDao().getById("legacy"))
        }
    }

    @Test fun standaloneCarrierCannotOverwriteExistingCanonicalCycle() = runBlocking {
        peers { a, b ->
            val baseline = delivered(a, b)
            b.runtime().saveIteration(draft)
            a.db.tacticalIterationDao().insert(closed)
            assertBlocked(a, b, baseline, "collides with local Tactical scope")
            assertEquals(draft, b.iteration())
        }
    }

    @Test fun canonicalCycleCannotSilentlyAdoptStandaloneReceiverRow() = runBlocking {
        peers { a, b ->
            val baseline = delivered(a, b)
            b.db.tacticalIterationDao().insert(draft)
            a.runtime().saveIteration(started)
            assertBlocked(a, b, baseline, "collides with local standalone iteration")
            assertEquals(draft, b.iteration())
            assertNull(b.db.planningDao().getScope(draft.id))
        }
    }

    private suspend fun WifiTestNode.runtime(): CanonicalTacticalPlanningAdapter {
        val activation = activator(db)
        activation.admitCanonicalIngress()
        return CanonicalTacticalPlanningAdapter(db, activation)
    }

    private suspend fun WifiTestNode.iteration() = db.tacticalIterationDao().getById(draft.id)

    private suspend fun assertBlocked(a: WifiTestNode, b: WifiTestNode, baseline: WifiDeliveryManifest, reason: String) {
        val before = WorkspaceOwnerJournal(b.sql).window()
        val trace = requireNotNull(runCatching { round(a, b) }.exceptionOrNull()).stackTraceToString()
        assertTrue(trace, trace.contains(reason))
        assertTrue(requireNotNull(a.store.sender(baseline.direction).pending).isFullRoomImage)
        assertUnadvanced(a, b, baseline)
        assertEquals(before, WorkspaceOwnerJournal(b.sql).window())
    }

    private suspend fun assertUnadvanced(a: WifiTestNode, b: WifiTestNode, baseline: WifiDeliveryManifest) {
        assertEquals(baseline.throughInclusive, a.store.sender(baseline.direction).acknowledgedThrough)
        assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
    }

    private suspend fun fullAfter(
        a: WifiTestNode, b: WifiTestNode, previous: WifiDeliveryManifest, reverse: Boolean = false,
    ) = (round(a, b, reverse) as WifiPreferenceRound.Delivered).receipt.manifest.also {
        assertTrue(it.isFullRoomImage)
        assertEquals(previous.direction, it.direction)
        assertEquals(previous.throughInclusive, it.fromExclusive)
        assertTrue(it.throughInclusive > previous.throughInclusive)
    }
}
