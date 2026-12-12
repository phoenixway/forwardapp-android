package com.romankozak.forwardappmobile.core.sync

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceInboxRecordEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceTagRefEntity
import com.romankozak.forwardappmobile.data.hierarchy.HierarchyPlacementLifecycleCoordinator
import com.romankozak.forwardappmobile.data.hierarchy.container.H1StructuralMutationCoordinator
import com.romankozak.forwardappmobile.data.hierarchy.container.H1StructuralParent
import com.romankozak.forwardappmobile.shared.core.domain.hierarchy.HierarchyTargetRef
import com.romankozak.forwardappmobile.shared.core.domain.hierarchy.HierarchyTargetType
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
        a.workspaceTagRefDao().upsert(listOf(WorkspaceTagRefEntity("w", "offline", 1, 2, null, true, 2)))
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

    private val capability = WorkspaceCapabilityInstanceEntity(
        "inbox", "w", "INBOX", "default", 0, "ACTIVE", 1, "{}", 1, 2, null, false, 1,
    )
    private val note = WorkspaceInboxRecordEntity("note", "w", "inbox", "Initial", 0, 1, 2, null, false, 1)

    private suspend fun seed() = a.withTransaction {
        a.workspaceDao().upsert(listOf(owner, owner.copy(id = "unrelated")))
        a.orientationDao().upsertWorkspaceCapabilities(listOf(capability))
        a.workspaceInboxRecordDao().upsert(listOf(note))
        H1StructuralMutationCoordinator(a).addAppearance(
            HierarchyTargetRef(HierarchyTargetType.WORKSPACE, owner.id), H1StructuralParent.Root, now = 10)
    }

    @Test fun invalidFinalHierarchyRollsBackAllDependencyWritesAndReceipt() = runBlocking {
        start()
        seed()
        val manifest = ready()
        val before = journal(b).window()
        sender.withFrozenBody(manifest, tmp.root) { valid ->
            val body = JsonParser.parseString(valid.readText()).asJsonObject
            val branch = body.getAsJsonArray("workspaces").single { it.asJsonObject["id"].asString == "w" }.asJsonObject
            val roots = branch.getAsJsonArray("placements")
            val extra = roots.single().asJsonObject.deepCopy()
            extra.addProperty("id", "another-primary")
            roots.add(extra)
            val invalid = tmp.newFile().apply { writeText(body.toString()) }
            val digest = MessageDigest.getInstance("SHA-256").digest(invalid.readBytes()).joinToString("") { "%02x".format(it) }
            assertTrue(runCatching { target.receiveWorkspaceOwners(manifest.copy(sha256 = digest), invalid, tmp.root) }.isFailure)
        }
        assertTrue(b.workspaceDao().getAll().isEmpty())
        assertTrue(b.orientationDao().getAllWorkspaceCapabilities().isEmpty())
        assertTrue(b.workspaceInboxRecordDao().getAll().isEmpty())
        assertTrue(b.hierarchyPlacementDao().getAll().isEmpty())
        assertEquals(before, journal(b).window())
        assertNull(target.receiver(direction).lastReceipt)
        assertTrue(sender.acknowledge(deliver(manifest)))
    }

    @Test fun dependencyAloneFreezesOnlyItsOwnerAndRetryPreservesTheCut() = runBlocking {
        start()
        seed()
        assertTrue(sender.acknowledge(deliver(ready())))
        val initial = journal(a).window()
        a.workspaceInboxRecordDao().markSyncedIfVersionMatches("note", 1, 8)
        assertEquals(initial, journal(a).window())
        val edited = note.copy(text = "first", version = 2)
        a.workspaceInboxRecordDao().upsert(listOf(edited))
        val delta = ready()
        assertEquals(initial.head, delta.fromExclusive)
        assertEquals(initial.head + 1, delta.throughInclusive)
        a.workspaceInboxRecordDao().upsert(listOf(edited.copy(text = "second", version = 3)))
        sender.withFrozenBody(delta, tmp.root) { frozen ->
            val owners = JsonParser.parseString(frozen.readText()).asJsonObject.getAsJsonArray("workspaces")
            assertEquals("w", owners.single().asJsonObject["id"].asString)
        }
        val receipt = deliver(delta)
        val cut = journal(b).window()
        assertEquals(receipt, deliver(delta))
        assertEquals(cut, journal(b).window())
        assertEquals(edited, b.workspaceInboxRecordDao().getById("note"))
        assertTrue(sender.acknowledge(receipt))
        assertTrue(sender.acknowledge(deliver(ready())))
        assertEquals("second", b.workspaceInboxRecordDao().getById("note")?.text)
        a.workspaceInboxRecordDao().deleteAll()
        assertEquals(WifiPreferencePreparation.DeletionEvidenceRequired, sender.prepareWorkspaceOwners(direction, tmp.root))
    }

    @Test fun offlineInboxAndPlacementSurviveKeep() = runBlocking { exerciseBranch(false) }
    @Test fun explicitDeletionRelaysOfflineInboxAndPlacementTombstones() = runBlocking { exerciseBranch(true) }

    private suspend fun exerciseBranch(delete: Boolean) {
        start()
        seed()
        val baseline = deliver(ready())
        assertTrue(sender.acknowledge(baseline))
        b.workspaceInboxRecordDao().upsert(listOf(note.copy(id = "offline", text = "Offline", recordOrder = 1)))
        val c = database()
        try {
            val third = store(c)
            third.install()
            val bc = WifiDeliveryDirection("b-c", journal(b).window().generation, journal(c).window().generation,
                WorkspaceOwnerJournal.COVERAGE, "relay")
            target.register(bc, WifiDeliveryStore.Role.SEND)
            third.register(bc, WifiDeliveryStore.Role.RECEIVE)
            suspend fun relay() {
                val body = (target.prepareWorkspaceOwners(bc, tmp.root) as WifiPreferencePreparation.Ready).manifest
                val receipt = target.withFrozenBody(body, tmp.root) { third.receiveWorkspaceOwners(body, it, tmp.root) }
                assertTrue(target.acknowledge(receipt))
            }
            relay()
            a.withTransaction {
                HierarchyPlacementLifecycleCoordinator(a).retireWorkspaceTargetAppearances("w", 20)
                a.workspaceInboxRecordDao().upsert(listOf(note.copy(isDeleted = true, version = 2)))
                a.orientationDao().upsertWorkspaceCapabilities(listOf(capability.copy(isDeleted = true, version = 2)))
                a.workspaceDao().upsert(listOf(owner.copy(isDeleted = true, version = 2)))
            }
            val delta = ready()
            val before = journal(b).window()
            assertTrue(runCatching { deliver(delta) }.exceptionOrNull() is WorkspaceReviewRequired)
            assertEquals(before, journal(b).window())
            assertEquals(baseline, target.receiver(direction).lastReceipt)
            val choices = WorkspaceLifecycleChoices(b)
            val review = choices.pending().single()
            assertEquals(2, review.records)
            assertEquals(1, review.placements)
            assertTrue(choices.choose(review, delete))
            assertTrue(sender.acknowledge(deliver(delta)))
            relay()
            for (db in listOf(b, c)) {
                assertEquals(delete, db.workspaceDao().getById("w")?.isDeleted)
                assertEquals(delete, db.orientationDao().getAllWorkspaceCapabilities().single().isDeleted)
                assertEquals(delete, db.hierarchyPlacementDao().getAll().single().isDeleted)
                assertEquals(delete, db.workspaceInboxRecordDao().getById("offline")?.isDeleted)
                assertEquals(delete, db.workspaceInboxRecordDao().getById("note")?.isDeleted)
                assertTrue(WorkspaceLifecycleChoices(db).pending().isEmpty())
                assertNotNull(WorkspaceLifecycleChoices(db).resolutions()["w"])
            }
            assertEquals(WifiPreferencePreparation.NoChanges, target.prepareWorkspaceOwners(bc, tmp.root))
        } finally {
            c.close()
        }
    }
}
