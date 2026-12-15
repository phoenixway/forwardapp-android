package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.romankozak.forwardappmobile.core.data.models.entities.AttachmentEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceCapabilityInstanceEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceProblemAttachmentRefEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceProblemEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceProblemWorkspaceRefEntity
import com.romankozak.forwardappmobile.sync.WifiDeliveryManifest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
class WifiProblemRecoveryRoomTest : WifiDayCheckpointFixture() {
    private val owner = workspace("problem-owner")
    private val target = workspace("problem-target")
    private val attachment = AttachmentEntity(
        id = "attachment", attachmentType = "FILE", entityId = "file",
        createdAt = 1000L, updatedAt = 1000L, version = 1L,
    )
    private val capability = WorkspaceCapabilityInstanceEntity(
        id = "key-problems", workspaceId = owner.id, capabilityType = "KEY_PROBLEMS",
        instanceKey = "default", capabilityOrder = 0L, state = "ACTIVE",
        configurationVersion = 1, configuration = "{}",
        createdAt = 1000L, updatedAt = 1000L, syncedAt = null, isDeleted = false, version = 1L,
    )
    private val problem = WorkspaceProblemEntity(
        id = "problem", workspaceId = owner.id, capabilityInstanceId = capability.id,
        title = "Problem", description = "Details", status = "OPEN", problemOrder = 0L,
        createdAt = 2000L, updatedAt = 2000L, syncedAt = null, isDeleted = false, version = 1L,
    )
    private val workspaceRef = WorkspaceProblemWorkspaceRefEntity(
        id = "workspace-ref", problemId = problem.id, targetWorkspaceId = target.id,
        createdAt = 4000L, updatedAt = 4000L, syncedAt = null, isDeleted = false, version = 1L,
    )
    private val attachmentRef = WorkspaceProblemAttachmentRefEntity(
        id = "attachment-ref", problemId = problem.id, attachmentId = attachment.id,
        createdAt = 5000L, updatedAt = 5000L, syncedAt = null, isDeleted = false, version = 1L,
    )

    private fun workspace(id: String) = WorkspaceEntity(
        id = id, nameOverride = id, descriptionOverride = null, roleCode = null,
        createdAt = 1000L, updatedAt = 1000L, syncedAt = null, isDeleted = false, version = 1L,
        provenance = "STANDALONE", sourceContextId = null,
    )

    private suspend fun WifiTestNode.seedDependencies() {
        db.workspaceDao().upsert(listOf(owner, target))
        db.orientationDao().upsertWorkspaceCapabilities(listOf(capability))
        db.attachmentDao().insertAttachment(attachment)
    }

    private suspend fun fullAfter(a: WifiTestNode, b: WifiTestNode, previous: WifiDeliveryManifest) =
        delivered(a, b).also {
            assertTrue(it.isFullRoomImage)
            assertEquals(previous.direction, it.direction)
            assertEquals(previous.throughInclusive, it.fromExclusive)
            assertEquals(previous.throughInclusive + 1L, it.throughInclusive)
            assertEquals(owner, b.db.workspaceDao().getById(owner.id))
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }

    @Test fun independentProblemAndTypedRefWritesRequireFullRecovery() = runBlocking {
        peers { a, b ->
            a.seedDependencies()
            val source = a.db.workspaceProblemDao()
            val targetDao = b.db.workspaceProblemDao()
            val baseline = delivered(a, b)
            assertTrue(baseline.isFullRoomImage)
            assertEquals(owner, b.db.workspaceDao().getById(owner.id))
            assertEquals(target, b.db.workspaceDao().getById(target.id))
            assertEquals(capability, b.db.orientationDao().getAllWorkspaceCapabilities().single())
            assertNotNull(b.db.attachmentDao().getAttachmentById(attachment.id))
            assertTrue(targetDao.getAllProblems().isEmpty())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))

            source.upsertProblems(listOf(problem))
            val inserted = fullAfter(a, b, baseline)
            assertEquals(problem, targetDao.getProblem(problem.id))

            val edited = problem.copy(dateTime = 912345L, updatedAt = 3000L, version = 2L)
            source.upsertProblems(listOf(edited))
            val dated = fullAfter(a, b, inserted)
            assertEquals(edited, targetDao.getProblem(problem.id))

            source.upsertWorkspaceRefs(listOf(workspaceRef))
            val linkedWorkspace = fullAfter(a, b, dated)
            assertEquals(listOf(workspaceRef), targetDao.getWorkspaceRefs(problem.id))
            assertTrue(targetDao.getAttachmentRefs(problem.id).isEmpty())

            source.upsertAttachmentRefs(listOf(attachmentRef))
            val linkedAttachment = fullAfter(a, b, linkedWorkspace)
            assertEquals(listOf(attachmentRef), targetDao.getAttachmentRefs(problem.id))
            assertEquals(edited, targetDao.getProblem(problem.id))

            assertEquals(1, source.markProblemSyncedIfVersionMatches(problem.id, edited.version, 5500L))
            assertEquals(1, source.markWorkspaceRefSyncedIfVersionMatches(workspaceRef.id, workspaceRef.version, 5500L))
            assertEquals(1, source.markAttachmentRefSyncedIfVersionMatches(attachmentRef.id, attachmentRef.version, 5500L))
            assertEquals(WifiPreferenceRound.Idle, round(a, b))

            val retiredWorkspaceRef = workspaceRef.copy(isDeleted = true, updatedAt = 6000L, version = 2L)
            source.upsertWorkspaceRefs(listOf(retiredWorkspaceRef))
            val unlinkedWorkspace = fullAfter(a, b, linkedAttachment)
            assertEquals(listOf(retiredWorkspaceRef), targetDao.getWorkspaceRefs(problem.id))
            assertEquals(listOf(attachmentRef), targetDao.getAttachmentRefs(problem.id))

            val retiredAttachmentRef = attachmentRef.copy(isDeleted = true, updatedAt = 7000L, version = 2L)
            source.upsertAttachmentRefs(listOf(retiredAttachmentRef))
            val unlinkedAttachment = fullAfter(a, b, unlinkedWorkspace)
            assertEquals(listOf(retiredAttachmentRef), targetDao.getAttachmentRefs(problem.id))
            assertEquals(edited, targetDao.getProblem(problem.id))

            val retiredProblem = edited.copy(isDeleted = true, updatedAt = 8000L, version = 3L)
            source.upsertProblems(listOf(retiredProblem))
            fullAfter(a, b, unlinkedAttachment)
            assertEquals(retiredProblem, targetDao.getProblem(problem.id))
            assertTrue(targetDao.getLiveProblems(owner.id).isEmpty())
        }
    }

    @Test fun mixedBatchRollsBackWithReceiptAndRetriesFrozenRowsBeforeResumingDeltas() = runBlocking {
        peers { a, b ->
            a.seedDependencies()
            val other = workspace("other")
            a.db.workspaceDao().upsert(listOf(other))
            val baseline = delivered(a, b)
            val editedOwner = owner.copy(nameOverride = "Mixed", updatedAt = 2000L, version = 2L)
            val laterOwner = other.copy(nameOverride = "Later", updatedAt = 3000L, version = 2L)
            val targetDao = b.db.workspaceProblemDao()
            val receiverWindow = WorkspaceOwnerJournal(b.sql).window()
            WifiTestNode.open(context, prefix + "reference", true).use { reference ->
                reference.mergeFullFrom(a)
                a.db.withTransaction {
                    a.db.workspaceDao().upsert(listOf(editedOwner))
                    val source = a.db.workspaceProblemDao()
                    source.upsertProblems(listOf(problem))
                    source.upsertWorkspaceRefs(listOf(workspaceRef))
                    source.upsertAttachmentRefs(listOf(attachmentRef))
                }
                b.sql.execSQL(
                    """CREATE TRIGGER fail_problem_receipt BEFORE UPDATE ON wifi_delivery
                       WHEN NEW.role='RECEIVE' BEGIN SELECT RAISE(ABORT, 'test problem receipt failure'); END""",
                )
                val failure = requireNotNull(runCatching { round(a, b) }.exceptionOrNull())
                val trace = failure.stackTraceToString()
                assertTrue(trace, trace.contains("test problem receipt failure"))
                val sender = a.store.sender(baseline.direction)
                val frozen = requireNotNull(sender.pending)
                assertTrue(frozen.isFullRoomImage)
                assertEquals(baseline.throughInclusive, sender.acknowledgedThrough)
                assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
                assertEquals(receiverWindow, WorkspaceOwnerJournal(b.sql).window())
                assertEquals(owner, b.db.workspaceDao().getById(owner.id))
                assertNull(targetDao.getProblem(problem.id))
                assertTrue(targetDao.getWorkspaceRefs(problem.id).isEmpty())
                assertTrue(targetDao.getAttachmentRefs(problem.id).isEmpty())

                reference.mergeFullFrom(a)
                b.sql.execSQL("DROP TRIGGER fail_problem_receipt")
                a.db.workspaceDao().upsert(listOf(laterOwner))
                assertEquals(frozen, delivered(a, b))
                assertEquals(editedOwner, b.db.workspaceDao().getById(owner.id))
                assertEquals(other, b.db.workspaceDao().getById(other.id))
                assertEquals(problem, targetDao.getProblem(problem.id))
                assertEquals(listOf(workspaceRef), targetDao.getWorkspaceRefs(problem.id))
                assertEquals(listOf(attachmentRef), targetDao.getAttachmentRefs(problem.id))
                assertEquals(reference.db.workspaceDao().getById(owner.id), b.db.workspaceDao().getById(owner.id))
                val fullMergeDao = reference.db.workspaceProblemDao()
                assertEquals(fullMergeDao.getAllProblems(), targetDao.getAllProblems())
                assertEquals(fullMergeDao.getAllWorkspaceRefs(), targetDao.getAllWorkspaceRefs())
                assertEquals(fullMergeDao.getAllAttachmentRefs(), targetDao.getAllAttachmentRefs())

                val delta = delivered(a, b)
                assertFalse(delta.isFullRoomImage)
                assertEquals(frozen.throughInclusive, delta.fromExclusive)
                assertEquals(laterOwner, b.db.workspaceDao().getById(other.id))
                assertEquals(problem, targetDao.getProblem(problem.id))
                assertEquals(WifiPreferenceRound.Idle, round(a, b))
            }
        }
    }

    private suspend fun unprovenRemovalIsBlocked(table: String) {
        peers { a, b ->
            a.seedDependencies()
            val source = a.db.workspaceProblemDao()
            source.upsertProblems(listOf(problem))
            source.upsertWorkspaceRefs(listOf(workspaceRef))
            source.upsertAttachmentRefs(listOf(attachmentRef))
            val baseline = delivered(a, b)
            val targetDao = b.db.workspaceProblemDao()
            a.sql.execSQL("DELETE FROM $table")

            assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
            val sender = a.store.sender(baseline.direction)
            assertEquals(baseline.throughInclusive, sender.acknowledgedThrough)
            assertNull(sender.pending)
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertEquals(problem, targetDao.getProblem(problem.id))
            assertEquals(listOf(workspaceRef), targetDao.getWorkspaceRefs(problem.id))
            assertEquals(listOf(attachmentRef), targetDao.getAttachmentRefs(problem.id))
        }
    }

    @Test fun physicalProblemRemovalCannotAdvanceTheCheckpoint() = runBlocking {
        unprovenRemovalIsBlocked("workspace_problems")
    }

    @Test fun physicalWorkspaceRefRemovalCannotAdvanceTheCheckpoint() = runBlocking {
        unprovenRemovalIsBlocked("workspace_problem_workspace_refs")
    }

    @Test fun physicalAttachmentRefRemovalCannotAdvanceTheCheckpoint() = runBlocking {
        unprovenRemovalIsBlocked("workspace_problem_attachment_refs")
    }
}
