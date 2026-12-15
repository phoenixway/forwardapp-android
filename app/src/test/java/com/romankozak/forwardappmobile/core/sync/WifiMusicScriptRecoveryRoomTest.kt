package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.core.data.models.entities.AttachmentEntity
import com.romankozak.forwardappmobile.core.data.models.entities.MusicNoteEntity
import com.romankozak.forwardappmobile.core.data.models.entities.ScriptEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceCapabilityInstanceEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceConnectionEntity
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
class WifiMusicScriptRecoveryRoomTest : WifiDayCheckpointFixture() {
    private val music = MusicNoteEntity(
        id = "music", contextId = "music-legacy", name = "Prelude", content = "C D E",
        createdAt = 1000L, updatedAt = 1000L, version = 1L,
    )
    private val script = ScriptEntity(
        id = "script", contextId = "script-sender-legacy", name = "Score", description = "Original",
        content = "return 1", createdAt = 1000L, updatedAt = 1000L, version = 1L,
    )
    private val workspace = WorkspaceEntity(
        id = "owner", nameOverride = "Workspace", descriptionOverride = null, roleCode = null,
        createdAt = 1000L, updatedAt = 1000L, syncedAt = null, isDeleted = false, version = 1L,
        provenance = "CANONICAL_ONLY", sourceContextId = null,
    )
    private val capability = WorkspaceCapabilityInstanceEntity(
        id = "connections", workspaceId = workspace.id, capabilityType = "CONNECTIONS",
        instanceKey = "default", capabilityOrder = 0L, state = "ACTIVE", configurationVersion = 1,
        configuration = "{}", createdAt = 1000L, updatedAt = 1000L, syncedAt = null, isDeleted = false, version = 1L,
    )
    private val attachments = listOf(
        AttachmentEntity(id = "music-edge", attachmentType = "MUSIC_NOTE", entityId = music.id,
            ownerContextId = "", createdAt = 1000L, updatedAt = 1000L, version = 1L),
        AttachmentEntity(id = "script-edge", attachmentType = "SCRIPT", entityId = script.id,
            ownerContextId = "", createdAt = 1000L, updatedAt = 1000L, version = 1L),
    )
    private val connections = attachments.mapIndexed { index, attachment ->
        WorkspaceConnectionEntity(
            id = "connection-$index", workspaceId = workspace.id, capabilityInstanceId = capability.id,
            attachmentId = attachment.id, connectionOrder = index.toLong(), createdAt = 1000L, updatedAt = 1000L,
            syncedAt = null, isDeleted = false, version = 1L,
        )
    }

    @Test
    fun isolatedMusicContentAndTombstoneRecoverWithoutChangingPlacements() = runBlocking {
        peers { sender, receiver ->
            sender.seedAssets()
            val baseline = delivered(sender, receiver)
            assertTrue(baseline.isFullRoomImage)
            assertEquals(music, receiver.readMusic())

            val edited = music.copy(content = "𝄞 C D E\n".repeat(8192), updatedAt = 2000L, version = 2L)
            sender.db.musicNoteDao().update(edited)
            val recovery = fullAfter(sender, receiver, baseline)
            assertEquals(edited, receiver.readMusic())

            val tombstone = edited.copy(isDeleted = true, updatedAt = 3000L, version = 3L)
            sender.db.musicNoteDao().insert(tombstone)
            fullAfter(sender, receiver, recovery)
            assertEquals(tombstone, receiver.readMusic())
            compareFullAssets(sender, receiver)

            val window = WorkspaceOwnerJournal(sender.sql).window()
            sender.db.musicNoteDao().insertAll(listOf(tombstone, tombstone.copy(syncedAt = 4000L)))
            assertEquals(4000L, sender.readMusic()?.syncedAt)
            assertEquals(window, WorkspaceOwnerJournal(sender.sql).window())
            assertEquals(WifiPreferenceRound.Idle, round(sender, receiver))
            assertEquals(tombstone, receiver.readMusic())
        }
    }

    @Test
    fun reverseScriptDescriptionEditsAndTombstonePreserveReceiverContext() = runBlocking {
        peers { receiver, sender ->
            sender.seedAssets()
            val baseline = delivered(sender, receiver, reverse = true)
            assertEquals(script.copy(contextId = null), receiver.readScript())

            val receiverContext = "script-receiver-legacy"
            val receiverWindow = WorkspaceOwnerJournal(receiver.sql).window()
            receiver.db.scriptDao().update(script.copy(contextId = receiverContext))
            assertEquals(receiverWindow, WorkspaceOwnerJournal(receiver.sql).window())

            val revised = script.copy(description = "New description", updatedAt = 2000L, version = 2L)
            sender.db.scriptDao().update(revised)
            val revision = fullAfter(sender, receiver, baseline, reverse = true)
            assertEquals(revised.copy(contextId = receiverContext), receiver.readScript())
            compareFullAssets(sender, receiver)

            val cleared = revised.copy(description = null, updatedAt = 3000L, version = 3L)
            sender.db.scriptDao().insert(cleared)
            val clear = fullAfter(sender, receiver, revision, reverse = true)
            assertEquals(cleared.copy(contextId = receiverContext), receiver.readScript())

            val tombstone = cleared.copy(isDeleted = true, updatedAt = 4000L, version = 4L)
            sender.db.scriptDao().insertAll(listOf(tombstone))
            fullAfter(sender, receiver, clear, reverse = true)
            assertEquals(tombstone.copy(contextId = receiverContext), receiver.readScript())
            compareFullAssets(sender, receiver)

            val image = tmp.newFile()
            sender.full().write(image)
            val exported = image.reader().use { JsonParser.parseReader(it) }.asJsonObject
                .getAsJsonObject("snapshotBundle").getAsJsonArray("scripts").single().asJsonObject
            assertEquals(script.id, exported.get("id").asString)
            assertFalse(exported.has("contextId"))
            assertFalse(exported.has("projectId"))

            val received = WorkspaceOwnerJournal(receiver.sql).window()
            receiver.full().withPreparedMerge(image, {}) { merge -> receiver.db.withTransaction { merge() } }
            assertEquals(received, WorkspaceOwnerJournal(receiver.sql).window())

            val window = WorkspaceOwnerJournal(sender.sql).window()
            sender.db.scriptDao().insertAll(listOf(tombstone.copy(syncedAt = 5000L)))
            assertEquals(5000L, sender.readScript()?.syncedAt)
            assertEquals(window, WorkspaceOwnerJournal(sender.sql).window())
            assertEquals(WifiPreferenceRound.Idle, round(sender, receiver, reverse = true))
            assertEquals(tombstone.copy(contextId = receiverContext), receiver.readScript())
        }
    }

    @Test
    fun physicalMusicRemovalRequiresEvidenceBeforeReceipt() = runBlocking {
        peers { sender, receiver ->
            sender.seedAssets()
            val baseline = delivered(sender, receiver)
            sender.db.musicNoteDao().deleteById(music.id)
            assertNull(sender.readMusic())
            assertDeletionBlocked(sender, receiver, baseline)
            assertEquals(music, receiver.readMusic())
        }
    }

    @Test
    fun physicalScriptRemovalRequiresEvidenceBeforeReceipt() = runBlocking {
        peers { sender, receiver ->
            sender.seedAssets()
            val baseline = delivered(sender, receiver)
            sender.db.scriptDao().delete(script)
            assertNull(sender.readScript())
            assertDeletionBlocked(sender, receiver, baseline)
            assertEquals(script.copy(contextId = null), receiver.readScript())
        }
    }

    @Test
    fun mixedRecoveryRollsBackAndRetriesFrozenAssetsBeforeReturningToDayDeltas() = runBlocking {
        peers { sender, receiver ->
            sender.seed(1)
            sender.seedAssets()
            val baseline = delivered(sender, receiver)
            val originalTask = receiver.db.dayTaskDao().getTaskById("t0")
            val window = WorkspaceOwnerJournal(receiver.sql).window()
            val editedMusic = music.copy(content = "F G A", updatedAt = 2000L, version = 2L)
            val editedScript = script.copy(content = "-- score\n".repeat(8192) + "return 2", updatedAt = 2000L, version = 2L)
            sender.db.withTransaction {
                sender.db.musicNoteDao().insert(editedMusic)
                sender.db.scriptDao().insert(editedScript)
                sender.db.dayTaskDao().updateNotesIfLive("t0", "Frozen edit", 2000L)
            }

            receiver.sql.execSQL(
                """CREATE TRIGGER fail_music_script_receipt BEFORE UPDATE ON wifi_delivery
                   WHEN NEW.role='RECEIVE' BEGIN SELECT RAISE(ABORT, 'test music script receipt failure'); END""",
            )
            val failure = requireNotNull(runCatching { round(sender, receiver) }.exceptionOrNull()).stackTraceToString()
            assertTrue(failure, failure.contains("test music script receipt failure"))
            val pending = sender.store.sender(baseline.direction)
            val frozen = requireNotNull(pending.pending)
            assertTrue(frozen.isFullRoomImage)
            assertEquals(baseline.throughInclusive, frozen.fromExclusive)
            assertEquals(baseline.throughInclusive, pending.acknowledgedThrough)
            assertEquals(baseline, receiver.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertEquals(window, WorkspaceOwnerJournal(receiver.sql).window())
            assertEquals(originalTask, receiver.db.dayTaskDao().getTaskById("t0"))
            assertEquals(music, receiver.readMusic())
            assertEquals(script.copy(contextId = null), receiver.readScript())

            receiver.sql.execSQL("DROP TRIGGER fail_music_script_receipt")
            sender.db.dayTaskDao().updateNotesIfLive("t0", "Later edit", 3000L)
            assertEquals(frozen, delivered(sender, receiver))
            assertEquals("Frozen edit", receiver.db.dayTaskDao().getTaskById("t0")?.notes)
            assertEquals(editedMusic, receiver.readMusic())
            assertEquals(editedScript.copy(contextId = null), receiver.readScript())

            val delta = delivered(sender, receiver)
            assertFalse(delta.isFullRoomImage)
            assertEquals(frozen.throughInclusive, delta.fromExclusive)
            assertEquals("Later edit", receiver.db.dayTaskDao().getTaskById("t0")?.notes)
            compareFullAssets(sender, receiver)
            assertEquals(WifiPreferenceRound.Idle, round(sender, receiver))
        }
    }

    private suspend fun WifiTestNode.seedAssets() {
        db.workspaceDao().upsert(listOf(workspace))
        db.orientationDao().upsertWorkspaceCapabilities(listOf(capability))
        db.musicNoteDao().insert(music)
        db.scriptDao().insert(script)
        db.attachmentDao().insertAttachments(attachments)
        db.workspaceConnectionDao().upsert(connections)
    }

    private suspend fun WifiTestNode.readMusic() = db.musicNoteDao().getById(music.id)

    private suspend fun WifiTestNode.readScript() = db.scriptDao().getById(script.id)

    private suspend fun WifiTestNode.assertPlacements() {
        attachments.forEach { assertEquals(it, db.attachmentDao().getAttachmentById(it.id)) }
        connections.forEach { assertEquals(it, db.workspaceConnectionDao().getById(it.id)) }
    }

    private suspend fun fullAfter(
        sender: WifiTestNode, receiver: WifiTestNode, previous: WifiDeliveryManifest, reverse: Boolean = false,
    ) = delivered(sender, receiver, reverse).also {
        assertTrue(it.isFullRoomImage)
        assertEquals(previous.direction, it.direction)
        assertEquals(previous.throughInclusive, it.fromExclusive)
        assertTrue(it.throughInclusive > previous.throughInclusive)
        sender.assertPlacements()
        receiver.assertPlacements()
    }

    private suspend fun delivered(sender: WifiTestNode, receiver: WifiTestNode, reverse: Boolean) =
        (round(sender, receiver, reverse) as WifiPreferenceRound.Delivered).receipt.manifest

    private suspend fun compareFullAssets(sender: WifiTestNode, receiver: WifiTestNode) {
        WifiTestNode.open(context, prefix + "reference", true).use { reference ->
            reference.mergeFullFrom(sender)
            assertEquals(reference.readMusic(), receiver.readMusic())
            assertEquals(reference.readScript()?.copy(contextId = null), receiver.readScript()?.copy(contextId = null))
            reference.assertPlacements()
            receiver.assertPlacements()
        }
    }

    private suspend fun assertDeletionBlocked(sender: WifiTestNode, receiver: WifiTestNode, baseline: WifiDeliveryManifest) {
        assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(sender, receiver))
        val state = sender.store.sender(baseline.direction)
        assertNull(state.pending)
        assertEquals(baseline.throughInclusive, state.acknowledgedThrough)
        assertEquals(baseline, receiver.store.receiver(baseline.direction).lastReceipt?.manifest)
        sender.assertPlacements()
        receiver.assertPlacements()
    }
}
