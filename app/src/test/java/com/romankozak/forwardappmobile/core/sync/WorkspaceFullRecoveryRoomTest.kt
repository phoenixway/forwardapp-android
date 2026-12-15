package com.romankozak.forwardappmobile.core.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.*
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.toWorkspaceSnapshot
import com.romankozak.forwardappmobile.data.orientation.storeCanonicalPayload
import com.romankozak.forwardappmobile.data.workspace.CanonicalWorkspaceInboxSyncStore
import com.romankozak.forwardappmobile.sync.*
import com.romankozak.forwardappmobile.sync.datasource.FullBackupLocalDataSource
import com.romankozak.forwardappmobile.sync.datasource.MergeLocalDataSource
import com.romankozak.forwardappmobile.sync.datasource.WifiDaySnapshotRows
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class WorkspaceFullRecoveryRoomTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefix = UUID.randomUUID().toString()
    private val owner = WorkspaceEntity("w", "Original", null, null, 1, 1, null, false, 1, "STANDALONE", null)
    private val aId by lazy { wifiTestIdentity(tmp.root, "a") }
    private val bId by lazy { wifiTestIdentity(tmp.root, "b") }
    private val ab by lazy { aId.confirm(bId.certificate) }
    private val ba by lazy { bId.confirm(aId.certificate) }
    private var failMerge = false
    private var failExport = false
    private var exports = 0
    private var merges = 0

    @After fun cleanup() { listOf("A", "B").forEach { context.deleteDatabase(prefix + it) } }

    private suspend fun peers(block: suspend (WifiTestNode, WifiTestNode) -> Unit) {
        WifiTestNode.open(context, prefix + "A", true).use { a ->
            WifiTestNode.open(context, prefix + "B", true).use { b -> block(a, b) }
        }
    }

    private val WifiTestNode.inbox get() =
        CanonicalWorkspaceInboxSyncStore(db, db.workspaceInboxRecordDao(), db.workspaceDao(), db.orientationDao())

    private suspend fun WifiTestNode.image(): SnapshotBundle = workspaceHierarchySnapshot(db).copy(
        planningFormatVersion = com.romankozak.forwardappmobile.core.data.models.sync.COMPOSITION_PLANNING_FORMAT_VERSION,
        planningScopes = emptyList(), planningCommitments = emptyList(), planningReferences = emptyList(),
        planningCommitmentRelations = emptyList(), dayPlanningScopeExtensions = emptyList(),
        tacticalPlanningScopeExtensions = emptyList(), strategicPlanningScopeExtensions = emptyList(),
        themeDefinitions = emptyList(), dayThemes = emptyList(), dayThemeAssignmentDocuments = emptyList(),
        workspaces = db.workspaceDao().getAll().map { it.toWorkspaceSnapshot() },
        workspacePresentationPreferences = emptyList(), workspaceTagRefs = emptyList(),
        workspaceDirectionEntries = emptyList(), workspaceInboxRecords = inbox.loadAll(),
        canonicalExecutionLogs = emptyList(), workspaceConnections = emptyList(), workspaceBacklogEntries = emptyList(),
        workspaceProblems = emptyList(), workspaceProblemWorkspaceRefs = emptyList(), workspaceProblemAttachmentRefs = emptyList(),
        workspaceBindings = db.orientationDao().getAllWorkspaceBindings(),
        workspaceCapabilityInstances = db.orientationDao().getAllWorkspaceCapabilities(),
        managedSubjects = db.orientationDao().getAllManagedSubjects(), aspects = db.orientationDao().getAllAspects(),
        orientations = emptyList(), managedSubjectConversions = emptyList(), savedOrientationViews = emptyList(),
        orientationAssessments = emptyList(), orientationAssessmentRevisions = emptyList(),
        orientationScoringOverrides = emptyList(), managedSubjectTagRefs = emptyList(),
        legacySubjectMappings = emptyList(), orientationRelations = emptyList(), aspectOrientationRefs = emptyList(),
    )

    // Exercise the production paged writer, index, Room transaction and canonical stores for these families.
    private fun WifiTestNode.full(): WifiRoomCheckpointSnapshot {
        val source = mockk<FullBackupLocalDataSource>()
        val target = mockk<MergeLocalDataSource>()
        coEvery { source.withFullWifiSnapshot(any()) } coAnswers {
            check(sql.inTransaction())
            exports++
            if (failExport) error("interrupted export")
            firstArg<suspend (SnapshotBundle, WifiDaySnapshotRows) -> Unit>()(
                image(), wifiDaySnapshotRows(db.dayPlanDao(), db.dayFocusItemDao(), db.dayTaskDao()))
        }
        coEvery { target.applyIndexedSnapshot(any(), any()) } coAnswers {
            check(sql.inTransaction())
            merges++
            db.mergeWithWorkspaceReview(firstArg(), { image() }) { incoming ->
                db.orientationDao().storeCanonicalPayload(incoming, true, db.workspaceDao(), false)
                inbox.mergeIncoming(incoming.workspaceInboxRecords)
                if (failMerge) error("late failure")
            }
        }
        return WifiRoomCheckpointSnapshot(source, target)
    }

    private suspend fun exchange(a: WifiTestNode, b: WifiTestNode): Pair<Result<WifiPreferenceRound>, Result<WifiPreferenceRound>> {
        val source = a.full()
        val target = b.full()
        return wifiLoopback(
            { WifiEpochNegotiation(a.store, ab).exchangeRecoverableWorkspaces(it, tmp.root, source) },
            { WifiEpochNegotiation(b.store, ba).acceptRecoverableWorkspaces(it, tmp.root, target) },
        )
    }

    private suspend fun round(a: WifiTestNode, b: WifiTestNode): WifiPreferenceRound {
        val (left, right) = exchange(a, b)
        if (left.isFailure && right.isFailure) left.exceptionOrNull()?.addSuppressed(right.exceptionOrNull()!!)
        return left.getOrThrow().also { assertEquals(it, right.getOrThrow()) }
    }

    private suspend fun delivered(a: WifiTestNode, b: WifiTestNode) =
        (round(a, b) as WifiPreferenceRound.Delivered).receipt.manifest

    @Test fun oversizedBranchUsesFullThenReturnsToDeltasAndIdle() = runBlocking {
        peers { a, b ->
            a.db.workspaceDao().upsert(listOf(owner))
            val initial = delivered(a, b)
            assertTrue(initial.isFullRoomImage)
            assertNull(initial.fromExclusive)
            assertEquals(owner, b.db.workspaceDao().getById("w"))
            a.db.orientationDao().upsertWorkspaceCapabilities(listOf(
                WorkspaceCapabilityInstanceEntity("cap", "w", "INBOX", "default", 0, "ACTIVE", 1, "{}", 1, 1, null, false, 1)))
            val note = WorkspaceInboxRecordEntity("item", "w", "cap", "x".repeat(WORKSPACE_RECORD_CHARS), 0, 1, 2, null, false, 1)
            a.db.workspaceInboxRecordDao().upsert(listOf(note))
            val large = delivered(a, b)
            assertTrue(large.isFullRoomImage)
            assertEquals(initial.throughInclusive, large.fromExclusive)
            assertEquals(note.text.length, b.db.workspaceInboxRecordDao().getById("item")?.text?.length)
            a.db.workspaceInboxRecordDao().upsert(listOf(note.copy(text = "small", version = 2)))
            val delta = delivered(a, b)
            assertFalse(delta.isFullRoomImage)
            assertEquals(large.throughInclusive, delta.fromExclusive)
            assertEquals("small", b.db.workspaceInboxRecordDao().getById("item")?.text)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            assertEquals(2, exports)
            assertEquals(2, merges)
        }
    }

    @Test fun receiverRejectionSurvivesRestartAndLateMergeFailureKeepsFrozenReplacement() = runBlocking {
        lateinit var rejected: WifiDeliveryManifest
        lateinit var replacement: WifiDeliveryManifest
        peers { a, b ->
            a.db.workspaceDao().upsert(listOf(owner))
            val initial = delivered(a, b)
            val subject = ManagedSubjectEntity("s", "ASPECT", "Area", null, 1, 1, null, false, 1)
            val aspect = AspectEntity("s", null, 1, false)
            a.db.orientationDao().upsertManagedSubjects(listOf(subject))
            a.db.orientationDao().upsertAspects(listOf(aspect))
            a.db.orientationDao().upsertWorkspaceBindings(listOf(
                WorkspaceBindingEntity("bind", "w", "s", "SUPPORTS", false, 0, 1, 1, null, false, 1)))
            b.db.orientationDao().upsertManagedSubjects(listOf(subject.copy(id = "parent"), subject.copy(version = 2)))
            b.db.orientationDao().upsertAspects(listOf(aspect.copy(subjectId = "parent"), aspect.copy(parentAspectId = "parent")))
            a.db.workspaceDao().upsert(listOf(owner.copy(nameOverride = "second", version = 2)))
            failExport = true
            val interrupted = exchange(a, b)
            assertEquals("interrupted export", interrupted.first.exceptionOrNull()?.message)
            rejected = requireNotNull(a.store.sender(initial.direction).pending)
            assertFalse(rejected.isFullRoomImage)
            assertEquals(initial, b.store.receiver(initial.direction).lastReceipt?.manifest)
            assertEquals(owner, b.db.workspaceDao().getById("w"))
        }
        peers { a, b ->
            // A delayed request must still be refused even though B's earlier blocker was removed.
            b.db.orientationDao().upsertAspects(listOf(AspectEntity("s", null, 1, false)))
            a.store.withFrozenBody(rejected, tmp.root) { file ->
                assertTrue(runCatching {
                    b.store.receive(rejected, file, tmp.root, b.store::applyWorkspaceOwners)
                }.exceptionOrNull() is WorkspaceFullRequired)
            }
            failExport = false
            failMerge = true
            val failed = exchange(a, b)
            assertEquals("late failure", failed.second.exceptionOrNull()?.message)
            replacement = requireNotNull(a.store.sender(rejected.direction).pending)
            assertTrue(replacement.isFullRoomImage)
            assertNotEquals(rejected.transferId, replacement.transferId)
            assertEquals(rejected.fromExclusive, b.store.receiver(rejected.direction).appliedThrough)
            assertEquals(owner, b.db.workspaceDao().getById("w"))
            assertFalse(a.store.acknowledge(WifiDeliveryReceipt(rejected)))
            a.db.workspaceDao().upsert(listOf(owner.copy(nameOverride = "later", version = 3)))
        }
        peers { a, b ->
            failMerge = false
            val count = exports
            assertEquals(replacement, delivered(a, b))
            assertEquals(count, exports)
            assertEquals("second", b.db.workspaceDao().getById("w")?.nameOverride)
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals("later", b.db.workspaceDao().getById("w")?.nameOverride)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun lostBaselineReplyRecoversWithoutExportAndKeepsLaterChanges() = runBlocking {
        lateinit var received: WifiDeliveryReceipt
        peers { a, b ->
            val direction = WifiDeliveryDirection(ab.bindingId, WorkspaceOwnerJournal(a.sql).window().generation,
                WorkspaceOwnerJournal(b.sql).window().generation, RECOVERABLE_WORKSPACE_COVERAGE, "initial")
            a.store.register(direction, WifiDeliveryStore.Role.SEND)
            b.store.register(direction, WifiDeliveryStore.Role.RECEIVE)
            a.db.workspaceDao().upsert(listOf(owner))
            val first = a.store.prepareRecoverable(direction, tmp.root, b.store.receiver(direction), a.full())
                as WifiPreferencePreparation.Ready
            val receiver = b.full()
            received = a.store.withFrozenBody(first.manifest, tmp.root) { file ->
                b.store.receiveStream(first.manifest, tmp.root, stage = { file.copyTo(it, overwrite = true) },
                    apply = null, full = receiver)
            }
            a.db.workspaceDao().upsert(listOf(owner.copy(nameOverride = "later", version = 2)))
            assertEquals(first.manifest, a.store.sender(direction).pending)
        }
        peers { a, b ->
            assertEquals(WifiPreferenceRound.Recovered(received), round(a, b))
            assertEquals(1, exports)
            assertEquals(1, merges)
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals("later", b.db.workspaceDao().getById("w")?.nameOverride)
        }
    }

    @Test fun capabilityOnlyChangeOnExternalOwnerCannotBeAcknowledgedAsEmpty() = runBlocking {
        peers { a, b ->
            a.db.workspaceDao().upsert(listOf(owner.copy(provenance = "CANONICAL_ONLY")))
            delivered(a, b)
            val cap = WorkspaceCapabilityInstanceEntity("cap", "w", "INBOX", "default", 0, "ACTIVE", 1, "{}", 1, 1, null, false, 1)
            a.db.orientationDao().upsertWorkspaceCapabilities(listOf(cap))
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals(cap, b.db.orientationDao().getAllWorkspaceCapabilities().single())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun unprovenPhysicalDeletionDoesNotBecomeAFullSnapshot() = runBlocking {
        peers { a, b ->
            a.db.workspaceDao().upsert(listOf(owner))
            delivered(a, b)
            a.sql.execSQL("DELETE FROM workspaces")
            assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
            assertEquals(owner, b.db.workspaceDao().getById("w"))
            assertEquals(1, exports)
        }
    }
}
