package com.romankozak.forwardappmobile.core.sync

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.AspectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.ManagedSubjectConversionEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.ManagedSubjectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceBindingEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceDirectionEntryEntity
import com.romankozak.forwardappmobile.data.hierarchy.container.H1TypedNode
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceInboxRecordEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceTagRefEntity
import com.romankozak.forwardappmobile.data.hierarchy.HierarchyPlacementLifecycleCoordinator
import com.romankozak.forwardappmobile.data.hierarchy.HierarchyPlacementLinkedAppearanceMutationCoordinator
import com.romankozak.forwardappmobile.data.hierarchy.container.BigPicturePresentationRepository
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

    @Test fun inboundFromOutsideStandaloneScopeRequiresFullExchange() = runBlocking {
        start()
        a.workspaceDao().upsert(listOf(owner.copy(version = 3, isDeleted = true)))
        a.workspaceDao().upsert(listOf(owner.copy(id = "source", provenance = "CONTEXT_BACKED", sourceContextId = "source")))
        a.orientationDao().upsertWorkspaceCapabilities(listOf(directionCapability.copy(workspaceId = "source")))
        a.workspaceDirectionEntryDao().upsert(listOf(link.copy(workspaceId = "source", targetWorkspaceId = "w", isDeleted = true)))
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
    private val directionCapability = capability.copy(id = "direction", capabilityType = "DIRECTION")
    private val link = WorkspaceDirectionEntryEntity(
        "edge", "w", "direction", null, "z", "Target", 1, "CANONICAL_ONLY", 1, 1, null, false, 1,
    )
    private val tag = WorkspaceTagRefEntity("w", "offline", 1, 2, null, false, 1)
    private val subject = ManagedSubjectEntity("s", "ORIENTATION", "Meaning", null, 1, 1, null, false, 1)
    private val binding = WorkspaceBindingEntity("b", "w", "s", "EMBODIES", true, 0, 1, 1, null, false, 1)
    private val note = WorkspaceInboxRecordEntity("note", "w", "inbox", "Initial", 0, 1, 2, null, false, 1)

    private suspend fun seed() = a.withTransaction {
        a.workspaceDao().upsert(listOf(owner, owner.copy(id = "unrelated")))
        a.orientationDao().upsertWorkspaceCapabilities(listOf(capability))
        a.workspaceInboxRecordDao().upsert(listOf(note))
        H1StructuralMutationCoordinator(a).addAppearance(
            HierarchyTargetRef(HierarchyTargetType.WORKSPACE, owner.id), H1StructuralParent.Root, now = 10)
    }

    private suspend fun seedBinding(db: AppDatabase) {
        db.orientationDao().upsertManagedSubjects(listOf(subject))
        db.orientationDao().upsertOrientations(listOf(OrientationEntity("s", "INTENT", null, "UNSET")))
        db.orientationDao().upsertWorkspaceBindings(listOf(binding))
    }

    @Test fun semanticEditAndBindingMoveTravelWithTagsWithoutOwnerEdits() = runBlocking {
        start()
        a.workspaceDao().upsert(listOf(owner, owner.copy(id = "a")))
        seedBinding(a)
        a.workspaceTagRefDao().upsert(listOf(tag))
        assertTrue(sender.acknowledge(deliver(ready())))
        assertEquals(subject, b.orientationDao().getManagedSubject("s"))
        assertEquals("INTENT", b.orientationDao().getOrientation("s")?.kind)
        assertEquals(binding, b.orientationDao().getAllWorkspaceBindings().single())
        assertEquals(tag, b.workspaceTagRefDao().getAll().single())
        val renamed = subject.copy(title = "Edited", version = 2)
        a.orientationDao().upsertManagedSubjects(listOf(renamed))
        val edit = ready()
        assertNotNull(edit.fromExclusive)
        assertTrue(sender.acknowledge(deliver(edit)))
        assertEquals(renamed, b.orientationDao().getManagedSubject("s"))
        a.orientationDao().upsertWorkspaceBindings(listOf(binding.copy(isDeleted = true, version = 2),
            binding.copy(id = "first", workspaceId = "a")))
        assertTrue(sender.acknowledge(deliver(ready())))
        assertEquals("a", b.orientationDao().getLiveEmbodimentBindings().single().workspaceId)
        a.workspaceTagRefDao().upsert(listOf(tag.copy(isDeleted = true, version = 2)))
        assertTrue(sender.acknowledge(deliver(ready())))
        assertTrue(b.workspaceTagRefDao().getAll().single().isDeleted)
        assertEquals(WifiPreferencePreparation.NoChanges, sender.prepareWorkspaceOwners(direction, tmp.root))
    }

    @Test fun localConversionBlocksAnOtherwiseNewerDeltaAndPreservesTheReceipt() = runBlocking {
        start()
        a.workspaceDao().upsert(listOf(owner))
        seedBinding(a)
        val receipt = deliver(ready())
        assertTrue(sender.acknowledge(receipt))
        val converted = subject.copy(version = 2, updatedAt = 2)
        b.orientationDao().upsertManagedSubjects(listOf(converted))
        b.managedSubjectConversionDao().insert(ManagedSubjectConversionEntity(
            "s:ASPECT:ORIENTATION:1", "s", 1, "ASPECT", "ORIENTATION", "INTENT",
            1, 2, null, 0, false, 2, 2, 1, null,
        ))
        val before = journal(b).window()
        a.orientationDao().upsertManagedSubjects(listOf(subject.copy(title = "Stale history", version = 3)))
        val delta = ready()
        assertNotNull(delta.fromExclusive)
        assertEquals("Converted semantic endpoint requires full exchange",
            runCatching { deliver(delta) }.exceptionOrNull()?.message)
        assertEquals(converted, b.orientationDao().getManagedSubject("s"))
        assertEquals(before, journal(b).window())
        assertEquals(receipt, target.receiver(direction).lastReceipt)
    }

    @Test fun sharedRootAspectMustHaveOneConsistentImageAcrossOwners() = runBlocking {
        start()
        a.workspaceDao().upsert(listOf(owner, owner.copy(id = "z")))
        val aspect = AspectEntity("s", null, 7, false)
        a.orientationDao().upsertManagedSubjects(listOf(subject.copy(subjectType = "ASPECT")))
        a.orientationDao().upsertAspects(listOf(aspect))
        a.orientationDao().upsertWorkspaceBindings(listOf(binding,
            binding.copy(id = "support", workspaceId = "z", bindingType = "SUPPORTS", isPrimary = false)))
        val manifest = ready()
        val before = journal(b).window()
        sender.withFrozenBody(manifest, tmp.root) { valid ->
            val body = JsonParser.parseString(valid.readText()).asJsonObject
            val second = body.getAsJsonArray("workspaces")[1].asJsonObject.getAsJsonArray("subjects")
            second.single().asJsonObject.addProperty("version", 2)
            val invalid = tmp.newFile().apply { writeText(body.toString()) }
            assertEquals("Inconsistent semantic endpoint within checkpoint", runCatching {
                target.receiveWorkspaceOwners(manifest.copy(sha256 = sha256Hex(invalid.readBytes())), invalid, tmp.root)
            }.exceptionOrNull()?.message)
        }
        assertNull(b.orientationDao().getManagedSubject("s"))
        assertTrue(b.workspaceDao().getAll().isEmpty())
        assertEquals(before, journal(b).window())
        assertNull(target.receiver(direction).lastReceipt)
        assertTrue(sender.acknowledge(deliver(manifest)))
        assertEquals(aspect, b.orientationDao().getAspect("s"))
        assertEquals(2, b.orientationDao().getAllWorkspaceBindings().size)
    }

    @Test fun conflictingEmbodimentRollsBackTheWholePacket() = runBlocking {
        start()
        a.workspaceDao().upsert(listOf(owner))
        seedBinding(a)
        b.workspaceDao().upsert(listOf(owner.copy(id = "existing")))
        b.orientationDao().upsertManagedSubjects(listOf(subject))
        b.orientationDao().upsertOrientations(listOf(OrientationEntity("s", "INTENT", null, "UNSET")))
        b.orientationDao().upsertWorkspaceBindings(listOf(binding.copy(id = "other", workspaceId = "existing")))
        val cut = journal(b).window()
        assertEquals("Conflicting Workspace bindings", runCatching { deliver(ready()) }.exceptionOrNull()?.message)
        assertNull(b.workspaceDao().getById("w"))
        assertEquals(cut, journal(b).window())
        assertNull(target.receiver(direction).lastReceipt)
    }

    @Test fun nestedPlacementAndDirectionCanReferenceALaterOwner() = runBlocking {
        start()
        a.workspaceDao().upsert(listOf(owner, owner.copy(id = "z")))
        val h1 = H1StructuralMutationCoordinator(a)
        val parent = h1.addAppearance(HierarchyTargetRef(HierarchyTargetType.WORKSPACE, "z"), H1StructuralParent.Root)
        val child = h1.addAppearance(HierarchyTargetRef(HierarchyTargetType.WORKSPACE, "w"),
            H1StructuralParent.Node(H1TypedNode.Occurrence(parent.value)))
        a.orientationDao().upsertWorkspaceCapabilities(listOf(directionCapability))
        a.workspaceDirectionEntryDao().upsert(listOf(link))
        assertTrue(sender.acknowledge(deliver(ready())))
        assertEquals(parent.value, b.hierarchyPlacementDao().getById(child.value)?.parentPlacementId)
        assertEquals(link, b.workspaceDirectionEntryDao().getById("edge"))
        a.workspaceDirectionEntryDao().upsert(listOf(link.copy(labelOverride = "Renamed", version = 2)))
        assertTrue(sender.acknowledge(deliver(ready())))
        assertEquals("Renamed", b.workspaceDirectionEntryDao().getById("edge")?.labelOverride)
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

    @Test fun containerRenameAndLinkedAppearanceTravelWithoutOwnerChanges() = runBlocking {
        start()
        a.workspaceDao().upsert(listOf(owner))
        val h1 = H1StructuralMutationCoordinator(a)
        val targetRef = HierarchyTargetRef(HierarchyTargetType.WORKSPACE, "w")
        val container = h1.createContainer("Section", H1StructuralParent.Root, now = 10)
        val section = H1StructuralParent.Node(H1TypedNode.Container(container))
        val primary = h1.addAppearance(targetRef, section, now = 11)
        val second = h1.addAppearance(targetRef, H1StructuralParent.Root, now = 12)
        assertTrue(sender.acknowledge(deliver(ready())))
        val presentation = BigPicturePresentationRepository(b)
        assertEquals(primary.value, presentation.snapshot().memberships.single().placementId)
        assertEquals("LINK", b.hierarchyPlacementDao().getById(second.value)?.placementKind)
        assertTrue(b.hierarchyPlacementLinkedAppearanceDao().getAll().isEmpty())
        h1.renameContainer(container, "Renamed", 14)
        val rename = ready()
        sender.withFrozenBody(rename, tmp.root) { file ->
            val body = JsonParser.parseString(file.readText()).asJsonObject
            assertEquals(0, body.getAsJsonArray("workspaces").size())
            assertEquals(1, body.getAsJsonArray("containers").size())
        }
        assertTrue(sender.acknowledge(deliver(rename)))
        assertEquals("Renamed", presentation.snapshot().containers.single().title)
        a.withTransaction {
            HierarchyPlacementLinkedAppearanceMutationCoordinator(a).setLinkedAppearance(second, 15)
        }
        assertTrue(sender.acknowledge(deliver(ready())))
        assertEquals(second.value, b.hierarchyPlacementLinkedAppearanceDao().getAll().single().placementId)
        h1.moveNode(H1TypedNode.Occurrence(primary.value), H1StructuralParent.Root, now = 16)
        assertTrue(sender.acknowledge(deliver(ready())))
        assertTrue(presentation.snapshot().memberships.single().isDeleted)
        assertEquals(WifiPreferencePreparation.NoChanges, sender.prepareWorkspaceOwners(direction, tmp.root))
    }

    @Test fun historicalMembershipDoesNotReviveARetiredOccurrence() = runBlocking {
        start()
        a.workspaceDao().upsert(listOf(owner))
        val h1 = H1StructuralMutationCoordinator(a)
        val container = h1.createContainer("History", H1StructuralParent.Root)
        h1.addAppearance(HierarchyTargetRef(HierarchyTargetType.WORKSPACE, "w"),
            H1StructuralParent.Node(H1TypedNode.Container(container)))
        val row = a.hierarchyPlacementDao().getAll().single()
        a.hierarchyPlacementDao().upsert(row.copy(isDeleted = true, version = row.version + 1))
        assertTrue(sender.acknowledge(deliver(ready())))
        assertTrue(b.hierarchyPlacementDao().getAll().single().isDeleted)
        assertFalse(BigPicturePresentationRepository(b).snapshot().memberships.single().isDeleted)
    }

    @Test fun localChildInvalidatesSavedDeletionAndStillAllowsKeep() = runBlocking {
        start()
        seed()
        assertTrue(sender.acknowledge(deliver(ready())))
        val parent = b.hierarchyPlacementDao().getAll().single().id
        HierarchyPlacementLifecycleCoordinator(a).retireWorkspaceTargetAppearances("w", 20)
        a.workspaceInboxRecordDao().upsert(listOf(note.copy(isDeleted = true, version = 2)))
        a.orientationDao().upsertWorkspaceCapabilities(listOf(capability.copy(isDeleted = true, version = 2)))
        a.workspaceDao().upsert(listOf(owner.copy(isDeleted = true, version = 2)))
        val delta = ready()
        assertTrue(runCatching { deliver(delta) }.exceptionOrNull() is WorkspaceReviewRequired)
        val choices = WorkspaceLifecycleChoices(b)
        assertTrue(choices.choose(choices.pending().single(), true))
        val child = H1StructuralMutationCoordinator(b).addAppearance(
            HierarchyTargetRef(HierarchyTargetType.WORKSPACE, "unrelated"),
            H1StructuralParent.Node(H1TypedNode.Occurrence(parent)), now = 18)
        assertTrue(runCatching { deliver(delta) }.exceptionOrNull() is WorkspaceReviewRequired)
        val conflict = choices.pending().single()
        assertTrue(conflict.blocked)
        assertFalse(choices.choose(conflict, true))
        assertTrue(choices.choose(conflict, false))
        assertTrue(sender.acknowledge(deliver(delta)))
        assertEquals(parent, b.hierarchyPlacementDao().getById(child.value)?.parentPlacementId)
        assertEquals(false, b.hierarchyPlacementDao().getById(parent)?.isDeleted)
    }

    @Test fun remoteAnchoredContainerPreventsDeletionBeforeContainerRowsArrive() = runBlocking {
        start()
        a.workspaceDao().upsert(listOf(owner))
        b.workspaceDao().upsert(listOf(owner.copy(isDeleted = true, version = 2)))
        val h1 = H1StructuralMutationCoordinator(a)
        val parent = h1.addAppearance(HierarchyTargetRef(HierarchyTargetType.WORKSPACE, "w"), H1StructuralParent.Root)
        h1.createContainer("Child", H1StructuralParent.Node(H1TypedNode.Occurrence(parent.value)))
        val manifest = ready()
        assertTrue(runCatching { deliver(manifest) }.exceptionOrNull() is WorkspaceReviewRequired)
        val choices = WorkspaceLifecycleChoices(b)
        val review = choices.pending().single()
        assertTrue(review.blocked)
        assertFalse(choices.choose(review, true))
        assertTrue(choices.choose(review, false))
        assertTrue(sender.acknowledge(deliver(manifest)))
        assertEquals(parent.value, BigPicturePresentationRepository(b).snapshot().containers.single().anchorPlacementId)
    }

    @Test fun offlineInboxAndPlacementSurviveKeep() = runBlocking { exerciseBranch(false) }
    @Test fun explicitDeletionRelaysOfflineInboxAndPlacementTombstones() = runBlocking { exerciseBranch(true) }

    private suspend fun exerciseBranch(delete: Boolean) {
        start()
        seed()
        val inbound = link.copy(workspaceId = "unrelated", targetWorkspaceId = "w")
        a.orientationDao().upsertWorkspaceCapabilities(listOf(directionCapability.copy(workspaceId = "unrelated")))
        a.workspaceDirectionEntryDao().upsert(listOf(inbound))
        val baseline = deliver(ready())
        assertTrue(sender.acknowledge(baseline))
        b.workspaceInboxRecordDao().upsert(listOf(note.copy(id = "offline", text = "Offline", recordOrder = 1)))
        b.workspaceTagRefDao().upsert(listOf(tag))
        seedBinding(b)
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
                a.workspaceDirectionEntryDao().upsert(listOf(inbound.copy(isDeleted = true, version = 2)))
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
                assertEquals(delete, db.orientationDao().getAllWorkspaceCapabilities().single { it.id == "inbox" }.isDeleted)
                assertEquals(delete, db.workspaceDirectionEntryDao().getById("edge")?.isDeleted)
                assertEquals(false, db.workspaceDao().getById("unrelated")?.isDeleted)
                assertEquals(delete, db.hierarchyPlacementDao().getAll().single().isDeleted)
                assertEquals(delete, db.workspaceTagRefDao().getAll().single().isDeleted)
                assertEquals(delete, db.orientationDao().getAllWorkspaceBindings().single().isDeleted)
                assertEquals(subject, db.orientationDao().getManagedSubject("s"))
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
