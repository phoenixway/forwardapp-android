package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.romankozak.forwardappmobile.core.data.models.entities.LegacyNoteEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceBacklogEntryEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceCapabilityInstanceEntity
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
class WifiNoteRecoveryRoomTest : WifiDayCheckpointFixture() {
    private val note = LegacyNoteEntity(
        id = "note", title = "Field notes", content = "First draft",
        createdAt = 1000L, updatedAt = 1000L, version = 1L,
    )
    private val standalone = note.copy(id = "standalone")
    private val owner = WorkspaceEntity(
        id = "owner", nameOverride = "Workspace", descriptionOverride = null, roleCode = null,
        createdAt = 1000L, updatedAt = 1000L, syncedAt = null, isDeleted = false, version = 1L,
        provenance = "CANONICAL_ONLY", sourceContextId = null,
    )
    private val placement = WorkspaceBacklogEntryEntity(
        id = "entry", workspaceId = owner.id, capabilityInstanceId = "backlog", targetKind = "LEGACY_NOTE",
        targetId = note.id, entryOrder = 10L, createdAt = 1000L, updatedAt = 1000L,
        syncedAt = null, isDeleted = false, version = 1L,
    )

    @Test
    fun noteEditAndStandaloneTombstoneRecoverWithoutRewritingLivePlacement() = runBlocking {
        peers { a, b ->
            val source = a.db.legacyNoteDao()
            val receiver = b.db.legacyNoteDao()
            source.insertAll(listOf(note, standalone))
            a.placeNote()
            val baseline = delivered(a, b)
            assertEquals(standalone, receiver.getNoteById(standalone.id))

            WifiTestNode.open(context, prefix + "reference", true).use { reference ->
                reference.mergeFullFrom(a)
                val edited = note.copy(content = "Revised draft", updatedAt = 2000L, version = 2L)
                source.insert(edited)
                val edit = fullAfter(a, b, baseline)
                assertEquals(edited, receiver.getNoteById(note.id))
                assertEquals(listOf(placement), b.db.workspaceBacklogEntryDao().getLive(owner.id))
                assertEquals(owner, b.db.workspaceDao().getById(owner.id))

                val tombstone = standalone.copy(isDeleted = true, updatedAt = 3000L, version = 2L)
                source.insertAll(listOf(tombstone))
                val retirement = fullAfter(a, b, edit)
                assertEquals(tombstone, receiver.getNoteById(standalone.id))
                assertTrue(b.db.workspaceBacklogEntryDao().getByTarget("LEGACY_NOTE", standalone.id).isEmpty())
                reference.mergeFullFrom(a)
                assertEquals(reference.db.legacyNoteDao().getAllRaw().toSet(), receiver.getAllRaw().toSet())
                assertEquals(reference.db.workspaceBacklogEntryDao().getAll(), b.db.workspaceBacklogEntryDao().getAll())

                val head = WorkspaceOwnerJournal(a.sql).window()
                assertEquals(1, source.markSyncedIfVersionMatches(tombstone.id, tombstone.version, 4000L))
                val acknowledged = tombstone.copy(syncedAt = 4000L)
                assertEquals(acknowledged, source.getNoteById(tombstone.id))
                source.insert(acknowledged)
                assertEquals(head, WorkspaceOwnerJournal(a.sql).window())
                assertEquals(WifiPreferenceRound.Idle, round(a, b))
                assertEquals(retirement, b.store.receiver(retirement.direction).lastReceipt?.manifest)
            }
        }
    }

    @Test
    fun higherVersionSurvivesHigherTimestampAndRelaysBackToIdle() = runBlocking {
        peers { a, b ->
            val source = a.db.legacyNoteDao()
            val receiver = b.db.legacyNoteDao()
            source.insert(note)
            val baseline = delivered(a, b)
            val reverseBaseline = (round(b, a, reverse = true) as WifiPreferenceRound.Delivered).receipt.manifest

            val older = note.copy(content = "Later timestamp", updatedAt = 4000L, version = 2L)
            val newer = note.copy(content = "Higher version", updatedAt = 2000L, version = 3L)
            source.update(older)
            receiver.update(newer)
            val forward = fullAfter(a, b, baseline)
            assertEquals(newer, receiver.getNoteById(note.id))
            fullAfter(b, a, reverseBaseline, reverse = true)
            assertEquals(newer, source.getNoteById(note.id))

            val beforeEcho = WorkspaceOwnerJournal(b.sql).window()
            fullAfter(a, b, forward)
            assertEquals(beforeEcho, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test
    fun equalVersionReplayKeepsLocalLocatorAndAckMetadata() = runBlocking {
        peers { a, b ->
            val historical = note.copy(contextId = "missing-source-context")
            a.db.legacyNoteDao().insert(historical)
            val baseline = delivered(a, b)
            val receiver = b.db.legacyNoteDao()
            assertEquals(historical, receiver.getNoteById(note.id))
            val local = historical.copy(contextId = "missing-local-context", syncedAt = 2000L)
            receiver.update(local)
            receiver.insert(standalone)
            val beforeReplay = WorkspaceOwnerJournal(b.sql).window()

            a.db.legacyNoteDao().insert(standalone)
            fullAfter(a, b, baseline)
            assertEquals(local, receiver.getNoteById(note.id))
            assertEquals(standalone, receiver.getNoteById(standalone.id))
            assertEquals(beforeReplay, WorkspaceOwnerJournal(b.sql).window())
        }
    }

    @Test
    fun equalVersionWithDifferentTimestampRejectsTheFullImage() = runBlocking {
        peers { a, b ->
            val source = a.db.legacyNoteDao()
            val receiver = b.db.legacyNoteDao()
            source.insert(note)
            val baseline = delivered(a, b)
            val local = note.copy(content = "Concurrent edit", updatedAt = 2000L, version = 2L)
            receiver.update(local)
            source.update(local.copy(updatedAt = 3000L))
            source.insert(standalone)

            val before = WorkspaceOwnerJournal(b.sql).window()
            val failure = requireNotNull(runCatching { round(a, b) }.exceptionOrNull()).stackTraceToString()
            assertTrue(failure, failure.contains("Canonical Note same-version content conflict"))
            assertEquals(before, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(local, receiver.getNoteById(note.id))
            assertNull(receiver.getNoteById(standalone.id))
            assertTrue(rejectedFull(a, b, baseline).isFullRoomImage)
        }
    }

    @Test
    fun receiverOnlyLivePlacementBlocksTombstoneUntilRetiredThenFrozenImageRetries() = runBlocking {
        peers { a, b ->
            a.seed(1)
            a.db.legacyNoteDao().insert(note)
            val baseline = delivered(a, b)
            b.placeNote()
            val originalTask = b.db.dayTaskDao().getTaskById("t0")
            val before = WorkspaceOwnerJournal(b.sql).window()
            val retired = note.copy(isDeleted = true, updatedAt = 2000L, version = 2L)
            a.db.withTransaction {
                a.db.legacyNoteDao().update(retired)
                a.db.dayTaskDao().updateNotesIfLive("t0", "Frozen edit", 2000L)
            }

            val failure = requireNotNull(runCatching { round(a, b) }.exceptionOrNull()).stackTraceToString()
            assertTrue(failure, failure.contains("Canonical BACKLOG has live placements without a live Note"))
            val frozen = rejectedFull(a, b, baseline)
            assertTrue(frozen.isFullRoomImage)
            assertEquals(before, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(note, b.db.legacyNoteDao().getNoteById(note.id))
            assertEquals(listOf(placement), b.db.workspaceBacklogEntryDao().getLive(owner.id))
            assertEquals(originalTask, b.db.dayTaskDao().getTaskById("t0"))

            val retiredPlacement = placement.copy(isDeleted = true, updatedAt = 3000L, version = 2L)
            b.db.workspaceBacklogEntryDao().upsert(listOf(retiredPlacement))
            a.db.dayTaskDao().updateNotesIfLive("t0", "Later edit", 3000L)
            assertEquals(frozen, delivered(a, b))
            assertEquals(retired, b.db.legacyNoteDao().getNoteById(note.id))
            assertEquals(retiredPlacement, b.db.workspaceBacklogEntryDao().getById(placement.id))
            assertEquals("Frozen edit", b.db.dayTaskDao().getTaskById("t0")?.notes)
            val delta = delivered(a, b)
            assertFalse(delta.isFullRoomImage)
            assertEquals(frozen.throughInclusive, delta.fromExclusive)
            assertEquals("Later edit", b.db.dayTaskDao().getTaskById("t0")?.notes)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test
    fun physicalNoteDeleteRequiresEvidenceAndDoesNotAdvanceReceipt() = runBlocking {
        peers { a, b ->
            a.db.legacyNoteDao().insert(standalone)
            val baseline = delivered(a, b)
            a.db.legacyNoteDao().deleteNoteById(standalone.id)

            assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
            val sender = a.store.sender(baseline.direction)
            assertNull(sender.pending)
            assertEquals(baseline.throughInclusive, sender.acknowledgedThrough)
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertEquals(standalone, b.db.legacyNoteDao().getNoteById(standalone.id))
        }
    }

    private suspend fun WifiTestNode.placeNote() {
        db.workspaceDao().upsert(listOf(owner))
        db.orientationDao().upsertWorkspaceCapabilities(listOf(WorkspaceCapabilityInstanceEntity(
            id = placement.capabilityInstanceId, workspaceId = owner.id, capabilityType = "BACKLOG",
            instanceKey = "default", capabilityOrder = 0L, state = "ACTIVE", configurationVersion = 1,
            configuration = "{}", createdAt = 1000L, updatedAt = 1000L, syncedAt = null, isDeleted = false, version = 1L,
        )))
        db.workspaceBacklogEntryDao().upsert(listOf(placement))
    }

    private suspend fun fullAfter(
        a: WifiTestNode, b: WifiTestNode, previous: WifiDeliveryManifest, reverse: Boolean = false,
    ) = (round(a, b, reverse) as WifiPreferenceRound.Delivered).receipt.manifest.also {
        assertTrue(it.isFullRoomImage)
        assertEquals(previous.direction, it.direction)
        assertEquals(previous.throughInclusive, it.fromExclusive)
        assertTrue(it.throughInclusive > previous.throughInclusive)
    }

    private suspend fun rejectedFull(a: WifiTestNode, b: WifiTestNode, baseline: WifiDeliveryManifest): WifiDeliveryManifest {
        val sender = a.store.sender(baseline.direction)
        val frozen = requireNotNull(sender.pending)
        assertEquals(baseline.throughInclusive, frozen.fromExclusive)
        assertEquals(baseline.throughInclusive, sender.acknowledgedThrough)
        assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
        return frozen
    }
}
