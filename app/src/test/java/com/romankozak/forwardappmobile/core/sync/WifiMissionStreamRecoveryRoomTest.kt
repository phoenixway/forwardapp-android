package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.romankozak.forwardappmobile.core.data.models.entities.tactical.MissionStream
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
class WifiMissionStreamRecoveryRoomTest : WifiDayCheckpointFixture() {
    private val stream = MissionStream(
        id = "focus", title = "Focus", description = "First", budgetPercent = 40,
        streamOrder = 1L, createdAt = 1000L, updatedAt = 1000L, version = 1L,
    )

    @Test fun detailOrderAndArchiveWritesDeliverWholeStreamRows() = runBlocking {
        peers { a, b ->
            val baseline = delivered(a, b)
            val dao = a.db.missionStreamDao()
            dao.insert(stream)
            var previous = fullAfter(a, b, baseline)
            assertEquals(stream, b.readStream(stream.id))

            dao.updateDetails(stream.id, "Deep focus", "Revised", 60, 2000L)
            previous = fullAfter(a, b, previous)
            assertEquals(stream.copy(title = "Deep focus", description = "Revised",
                budgetPercent = 60, updatedAt = 2000L, version = 2L), b.readStream(stream.id))

            dao.updateOrder(stream.id, 7L, 3000L)
            previous = fullAfter(a, b, previous)
            assertEquals(7L, b.readStream(stream.id)?.streamOrder)
            dao.archiveNonDefault(stream.id, 4000L)
            fullAfter(a, b, previous)
            assertEquals(a.readStream(stream.id), b.readStream(stream.id))
            assertTrue(requireNotNull(b.readStream(stream.id)).isArchived)
            assertTrue(b.db.planningDao().getAllCommitments().isEmpty())
            assertTrue(b.db.tacticalMissionDao().getAllMissionsSync().isEmpty())
            assertOrdinaryParity(a, b)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun versionedTombstoneDeliversButPhysicalRemovalRequiresEvidence() = runBlocking {
        peers { a, b ->
            a.db.missionStreamDao().insert(stream)
            val baseline = delivered(a, b)
            val tombstone = stream.copy(isDeleted = true, version = 2L, updatedAt = 2000L)
            a.db.missionStreamDao().update(tombstone)
            val retirement = fullAfter(a, b, baseline)
            assertEquals(tombstone, b.readStream(stream.id))
            assertOrdinaryParity(a, b)

            a.sql.execSQL("DELETE FROM mission_streams WHERE id = ?", arrayOf<Any>(stream.id))
            assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
            assertNull(a.store.sender(retirement.direction).pending)
            assertEquals(retirement.throughInclusive, a.store.sender(retirement.direction).acknowledgedThrough)
            assertEquals(tombstone, b.readStream(stream.id))
        }
    }

    @Test fun independentlyCreatedDefaultRowsConvergeByVersionThenUpdateTime() = runBlocking {
        peers { a, b ->
            val baseline = delivered(a, b)
            val generalA = MissionStream(id = "general", title = "General A", isDefault = true, streamOrder = Long.MIN_VALUE,
                createdAt = 1000L, updatedAt = 2000L, version = 1L)
            val generalB = generalA.copy(title = "General B", createdAt = 1500L, updatedAt = 3000L)
            a.db.missionStreamDao().insert(generalA)
            b.db.missionStreamDao().insert(generalB)
            fullAfter(a, b, baseline)
            assertEquals(generalB, b.readStream("general"))
            val reverse = (round(b, a, reverse = true) as WifiPreferenceRound.Delivered).receipt.manifest
            assertTrue(reverse.isFullRoomImage)
            assertEquals(generalB, a.readStream("general"))

            val before = WorkspaceOwnerJournal(a.sql).window()
            a.db.missionStreamDao().archiveNonDefault("general", 4500L)
            assertEquals(before, WorkspaceOwnerJournal(a.sql).window())
            assertEquals(generalB, a.readStream("general"))
            val higherVersion = generalA.copy(title = "General version two", version = 2L,
                updatedAt = 2500L)
            a.db.missionStreamDao().update(higherVersion)
            delivered(a, b)
            assertEquals(higherVersion, b.readStream("general"))
            assertOrdinaryParity(a, b)
            val echo = round(b, a, reverse = true) as WifiPreferenceRound.Delivered
            assertTrue(echo.receipt.manifest.isFullRoomImage)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
        }
    }

    @Test fun staleIncomingKeepsNewerLocalRevisionAndEchoSettles() = runBlocking {
        peers { a, b ->
            a.db.missionStreamDao().insert(stream)
            val baseline = delivered(a, b)
            round(b, a, reverse = true)
            val local = stream.copy(title = "Local", version = 3L, updatedAt = 4000L)
            b.db.missionStreamDao().update(local)
            a.db.missionStreamDao().update(stream.copy(title = "Stale", version = 2L, updatedAt = 5000L))
            val stale = fullAfter(a, b, baseline)
            assertEquals(local, b.readStream(stream.id))
            round(b, a, reverse = true)
            assertEquals(local, a.readStream(stream.id))
            assertOrdinaryParity(b, a)
            val before = WorkspaceOwnerJournal(b.sql).window()
            fullAfter(a, b, stale)
            assertEquals(before, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
        }
    }

    @Test fun conflictingBudgetAtOneRevisionBlocksTheEntireReceipt() = runBlocking {
        peers { a, b ->
            a.db.missionStreamDao().insert(stream)
            val baseline = delivered(a, b)
            val revised = stream.copy(updatedAt = 2000L, version = 2L)
            val local = revised.copy(budgetPercent = 60)
            b.db.missionStreamDao().update(local)
            a.db.missionStreamDao().insertAll(listOf(stream.copy(id = "other"), revised))
            val before = WorkspaceOwnerJournal(b.sql).window()
            val failure = requireNotNull(runCatching { round(a, b) }.exceptionOrNull()).stackTraceToString()
            assertTrue(failure, failure.contains("Conflicting mission stream revision"))
            assertEquals(local, b.readStream(stream.id))
            assertNull(b.readStream("other"))
            assertEquals(before, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertEquals(baseline.throughInclusive, a.store.sender(baseline.direction).acknowledgedThrough)
        }
    }

    @Test fun failedMixedDayAndStreamReceiptRetriesFrozenImageBeforeDelta() = runBlocking {
        peers { a, b ->
            a.seed(1)
            val baseline = delivered(a, b)
            val originalTask = b.db.dayTaskDao().getTaskById("t0")
            val beforeJournal = WorkspaceOwnerJournal(b.sql).window()
            a.db.withTransaction {
                a.db.missionStreamDao().insert(stream)
                a.db.dayTaskDao().updateNotesIfLive("t0", "Frozen notes", 2000L)
            }
            b.sql.execSQL("""CREATE TRIGGER fail_stream_receipt BEFORE UPDATE ON wifi_delivery
                WHEN NEW.role='RECEIVE' BEGIN SELECT RAISE(ABORT, 'test stream receipt failure'); END""")
            val failure = requireNotNull(runCatching { round(a, b) }.exceptionOrNull()).stackTraceToString()
            assertTrue(failure, failure.contains("test stream receipt failure"))
            val frozen = requireNotNull(a.store.sender(baseline.direction).pending)
            assertTrue(frozen.isFullRoomImage)
            assertEquals(baseline.throughInclusive, frozen.fromExclusive)
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertEquals(beforeJournal, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(originalTask, b.db.dayTaskDao().getTaskById("t0"))
            assertNull(b.readStream(stream.id))

            b.sql.execSQL("DROP TRIGGER fail_stream_receipt")
            a.db.dayTaskDao().updateNotesIfLive("t0", "Later notes", 3000L)
            assertEquals(frozen, delivered(a, b))
            assertEquals("Frozen notes", b.db.dayTaskDao().getTaskById("t0")?.notes)
            assertEquals(stream, b.readStream(stream.id))
            val delta = delivered(a, b)
            assertFalse(delta.isFullRoomImage)
            assertEquals(frozen.throughInclusive, delta.fromExclusive)
            assertEquals("Later notes", b.db.dayTaskDao().getTaskById("t0")?.notes)
            assertEquals(stream, b.readStream(stream.id))
            compareFullMerge(a, b)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    private suspend fun WifiTestNode.readStream(id: String) = db.missionStreamDao().getById(id)

    private suspend fun assertOrdinaryParity(source: WifiTestNode, delivered: WifiTestNode) {
        WifiTestNode.open(context, prefix + "reference", true).use { reference ->
            reference.mergeFullFrom(source)
            val before = WorkspaceOwnerJournal(reference.sql).window()
            reference.mergeFullFrom(source)
            assertEquals(before, WorkspaceOwnerJournal(reference.sql).window())
            assertEquals(reference.db.missionStreamDao().getAllSync().associateBy { it.id },
                delivered.db.missionStreamDao().getAllSync().associateBy { it.id })
        }
    }

    private suspend fun fullAfter(a: WifiTestNode, b: WifiTestNode, previous: WifiDeliveryManifest) =
        delivered(a, b).also {
            assertTrue(it.isFullRoomImage)
            assertEquals(previous.direction, it.direction)
            assertEquals(previous.throughInclusive, it.fromExclusive)
            assertTrue(it.throughInclusive > previous.throughInclusive)
        }
}
