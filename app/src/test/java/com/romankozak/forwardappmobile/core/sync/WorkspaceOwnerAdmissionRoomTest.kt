package com.romankozak.forwardappmobile.core.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceCapabilityInstanceEntity
import com.romankozak.forwardappmobile.data.database.WORKSPACE_PREFERENCE_CAPTURE_FRESH_DATABASE_CALLBACK
import com.romankozak.forwardappmobile.data.workspace.WorkspacePresentationPreferencesRepository
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.sync.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
class WorkspaceOwnerAdmissionRoomTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun database() = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
        .addCallback(WORKSPACE_PREFERENCE_CAPTURE_FRESH_DATABASE_CALLBACK).allowMainThreadQueries().build()
    private val a = database()
    private val b = database()
    private fun journal(db: AppDatabase) = WorkspaceOwnerJournal(db.openHelper.writableDatabase)
    private fun store(db: AppDatabase) = WifiDeliveryStore(db) { journal(db).window().generation }
    private val sender = store(a)
    private val target = store(b)
    private val direction get() = WifiDeliveryDirection("a-b", journal(a).window().generation,
        journal(b).window().generation, WorkspaceOwnerJournal.COVERAGE, "test")
    private val owner = WorkspaceEntity("w", "Initial", null, null, 1, 1, null, false, 1, "STANDALONE", null)
    private val prefs = WorkspacePresentationPreferencesRepository(a, a.workspaceDao(), a.workspacePresentationPreferencesDao())

    @After fun close() { a.close(); b.close() }

    private suspend fun start() {
        sender.install()
        target.install()
        sender.register(direction, WifiDeliveryStore.Role.SEND)
        target.register(direction, WifiDeliveryStore.Role.RECEIVE)
    }

    private suspend fun ready() = (sender.prepareWorkspaceOwners(direction, tmp.root) as WifiPreferencePreparation.Ready).manifest
    private suspend fun deliver(m: WifiDeliveryManifest) = sender.withFrozenBody(m, tmp.root) {
        target.receiveWorkspaceOwners(m, it, tmp.root)
    }

    @Test fun baselineAndDeltaCommitWithReceiptAndReplayWithoutEcho() = runBlocking {
        start()
        a.workspaceDao().upsert(listOf(owner))
        prefs.setDefaultViewMode("w", "LIST", 4)
        val first = ready()
        val receipt = deliver(first)
        assertEquals(owner, b.workspaceDao().getById("w"))
        assertEquals("LIST", b.workspacePresentationPreferencesDao().getRaw("w")?.defaultViewModeName)
        val cut = journal(b).window()
        assertEquals(receipt, deliver(first))
        assertEquals(cut, journal(b).window())
        assertTrue(sender.acknowledge(receipt))
        prefs.setDefaultViewMode("w", "GRID", 5)
        val delta = ready()
        val second = deliver(delta)
        assertEquals(second, target.receiver(direction).lastReceipt)
        assertEquals("GRID", b.workspacePresentationPreferencesDao().getRaw("w")?.defaultViewModeName)
        assertEquals(cut.head + 1, journal(b).window().head)
        assertTrue(sender.acknowledge(second))
    }

    @Test fun lateMalformedOrUncoveredPreferenceRollsBackOwnersJournalAndReceipt() = runBlocking {
        start()
        b.workspaceDao().upsert(listOf(owner.copy(id = "local")))
        val original = journal(b).window()
        a.workspaceDao().upsert(listOf(owner))
        prefs.setDefaultViewMode("w", "LIST", 4)
        val manifest = ready()
        sender.withFrozenBody(manifest, tmp.root) { valid ->
            val json = valid.readText()
            val cases = listOf(json.replace("\"workspaceId\":\"w\"", "\"workspaceId\":\"local\""),
                json.replace("\"showCheckboxes\":false", "\"showCheckboxes\":\"false\""),
                json.replace("\"id\":\"w\"", "\"id\":\"w\",\"id\":\"w\""), json + "{}",
                json.replace("\"LIST\"", "\"" + "x".repeat(1100000) + "\""))
            for (invalid in cases) {
                assertNotEquals(json, invalid)
                val file = tmp.newFile().apply { writeText(invalid) }
                val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
                assertTrue(runCatching { target.receiveWorkspaceOwners(manifest.copy(sha256 = digest), file, tmp.root) }.isFailure)
                assertNull(b.workspaceDao().getById("w"))
                assertNull(target.receiver(direction).lastReceipt)
                assertEquals(original, journal(b).window())
            }
        }
        assertEquals(WifiDeliveryReceipt(manifest), deliver(manifest))
    }

    @Test fun retiredSenderDependenciesRequireFullExchange() = runBlocking {
        start()
        a.workspaceDao().upsert(listOf(owner.copy(version = 3, isDeleted = true)))
        a.orientationDao().upsertWorkspaceCapabilities(listOf(WorkspaceCapabilityInstanceEntity(
            "inbox", "w", "INBOX", "default", 0, "ACTIVE", 1, "{}", 1, 2, null, true, 2,
        )))
        b.workspaceDao().upsert(listOf(owner))
        val manifest = ready()
        val error = runCatching { deliver(manifest) }.exceptionOrNull()
        assertEquals("Workspace lifecycle requires full dependency exchange", error?.message)
        assertEquals(owner, b.workspaceDao().getById("w"))
        assertNull(target.receiver(direction).lastReceipt)
        assertTrue(WorkspaceLifecycleChoices(b).pending().isEmpty())
        assertEquals(manifest, sender.sender(direction).pending)
    }

    @Test fun divergentLifecycleRequiresEvidenceBeforeAcknowledgement() = runBlocking {
        start()
        a.workspaceDao().upsert(listOf(owner.copy(version = 3, isDeleted = true)))
        b.workspaceDao().upsert(listOf(owner))
        val manifest = ready()
        assertTrue(runCatching { deliver(manifest) }.exceptionOrNull() is WorkspaceReviewRequired)
        assertEquals(owner, b.workspaceDao().getById("w"))
        assertNull(target.receiver(direction).lastReceipt)
        val choices = WorkspaceLifecycleChoices(b)
        assertTrue(choices.choose(choices.pending().single(), false))
        val receipt = deliver(manifest)
        assertEquals(receipt, deliver(manifest))
        assertTrue(sender.acknowledge(receipt))
        val result = requireNotNull(b.workspaceDao().getById("w"))
        assertFalse(result.isDeleted)
        assertEquals(4L, result.version)
        assertTrue(choices.pending().isEmpty())
        assertNotNull(choices.resolutions()["w"])
    }
}
