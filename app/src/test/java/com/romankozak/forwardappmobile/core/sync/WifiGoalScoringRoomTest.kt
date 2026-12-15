package com.romankozak.forwardappmobile.core.sync

import com.google.gson.Gson
import com.romankozak.forwardappmobile.core.data.models.entities.Goal
import com.romankozak.forwardappmobile.core.data.models.entities.ScoringStatusValues
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceBacklogEntryEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceCapabilityInstanceEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.sync.bumpSync
import com.romankozak.forwardappmobile.core.data.models.sync.decodeOrientationAssessmentJson
import com.romankozak.forwardappmobile.data.hierarchy.HierarchyPlacementLifecycleCoordinator
import com.romankozak.forwardappmobile.data.orientation.GoalOrientationBridge
import com.romankozak.forwardappmobile.data.orientation.CanonicalOrientationBootstrapper
import com.romankozak.forwardappmobile.data.orientation.CanonicalScoringAuthorityActivator
import com.romankozak.forwardappmobile.data.orientation.LegacySubjectUuid
import com.romankozak.forwardappmobile.data.orientation.toCanonicalRows
import com.romankozak.forwardappmobile.data.orientation.toEffectiveOrientation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class WifiGoalScoringRoomTest : WifiDayCheckpointFixture() {
    override val useCanonicalScoring = true
    private val goal = Goal(
        id = "source", text = "Goal", completed = false, tags = emptyList(),
        createdAt = 100L, updatedAt = 100L, version = 1L,
        valueImportance = 2f, valueImpact = 5f, effort = 3f, cost = 2f, risk = 1f,
        scoringStatus = ScoringStatusValues.ASSESSED,
    )
    private val rows = goal.toEffectiveOrientation(LegacySubjectUuid)
        .toCanonicalRows(Gson(), CanonicalOrientationBootstrapper.CURRENT_BOOTSTRAP_VERSION)
    private val placement = WorkspaceBacklogEntryEntity(
        id = "entry", workspaceId = "owner", capabilityInstanceId = "backlog",
        targetKind = "ORIENTATION", targetId = rows.subject.id, entryOrder = 0L,
        createdAt = 1000L, updatedAt = 1000L, syncedAt = null, isDeleted = false, version = 1L,
    )

    @Test fun goalOnlyAndCanonicalScoreChangesUseIndependentRevisions() = runBlocking {
        peers { a, b ->
            a.seedMappedGoal()
            val baseline = delivered(a, b)
            val original = a.currentGoal()
            assertEquals(original, b.currentGoal())
            val subject = b.db.orientationDao().getManagedSubject(rows.subject.id)
            val sized = original.copy(relativeSize = 8).bumpSync(1500L)
            a.db.goalDao().updateGoal(sized)
            val edit = delivered(a, b)
            assertTrue(edit.isFullRoomImage)
            assertEquals(baseline.throughInclusive, edit.fromExclusive)
            assertEquals(sized, b.currentGoal())
            assertEquals(subject, b.db.orientationDao().getManagedSubject(rows.subject.id))

            val dao = a.db.orientationDao()
            val previous = requireNotNull(dao.getScoringOverride(rows.subject.id))
            val override = previous.copy(importanceCoordinate = 3.5f,
                version = previous.version + 1, updatedAt = previous.updatedAt + 1)
            dao.upsertScoringOverrides(listOf(override))
            a.scoring().admitMergedState(2000L)
            val projected = a.currentGoal()
            assertEquals(3.5f, projected.valueImportance, 0f)
            assertEquals(sized.version, projected.version)
            assertEquals(sized.updatedAt, projected.updatedAt)

            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals(projected, b.currentGoal())
            assertEquals(override, b.db.orientationDao().getScoringOverride(rows.subject.id))
            assertEquals(placement, b.db.workspaceBacklogEntryDao().getById(placement.id))
            val head = WorkspaceOwnerJournal(a.sql).window()
            assertTrue(round(b, a, reverse = true) is WifiPreferenceRound.Delivered)
            assertEquals(head, WorkspaceOwnerJournal(a.sql).window())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
        }
    }

    @Test fun receiverCanEditOneScoringAxisWithoutErasingTheOtherAxesOrTheirProvenance() = runBlocking {
        peers { a, b ->
            a.seedMappedGoal()
            delivered(a, b)
            val initial = b.assessment()
            assertTrue(initial.importance.provenance != null)
            val writer = GoalOrientationBridge(b.db, b.db.goalDao(), b.db.orientationDao(),
                HierarchyPlacementLifecycleCoordinator(b.db))
            writer.updateGoal(b.currentGoal().copy(effort = 5f).bumpSync(2000L))
            val edited = b.assessment()
            assertEquals("HIGH", edited.effort.valueCode)
            assertEquals(initial.copy(effort = edited.effort), edited)
            val revision = b.currentRevisionId()
            writer.updateGoal(b.currentGoal().copy(relativeSize = 4).bumpSync(3000L))
            assertEquals(revision, b.currentRevisionId())
            assertTrue(round(b, a, reverse = true) is WifiPreferenceRound.Delivered)
            assertEquals(edited, a.assessment())
            assertEquals(b.currentGoal(), a.currentGoal())
            assertEquals(4, a.currentGoal().relativeSize)
            assertEquals(5f, a.currentGoal().effort, 0f)
        }
    }

    private suspend fun WifiTestNode.currentRevisionId() =
        db.orientationDao().getAllAssessments().single { it.orientationId == rows.subject.id }.revisionId

    private suspend fun WifiTestNode.assessment() =
        decodeOrientationAssessmentJson(Gson(), db.orientationDao()
            .getAssessmentRevisionsByIds(listOf(currentRevisionId())).single().assessmentJson)

    @Test fun activeScoringCannotMaskAConflictInGoalOwnedFields() = runBlocking {
        peers { a, b ->
            a.seedMappedGoal()
            val baseline = delivered(a, b)
            val original = b.currentGoal()
            a.db.goalDao().updateGoal(original.copy(relativeSize = 12))
            val failure = requireNotNull(runCatching { round(a, b) }.exceptionOrNull()).stackTraceToString()
            assertTrue(failure, failure.contains("Conflicting Goal revision"))
            assertEquals(original, b.currentGoal())
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertEquals(baseline.throughInclusive, a.store.sender(baseline.direction).acknowledgedThrough)
        }
    }

    private fun WifiTestNode.scoring() = CanonicalScoringAuthorityActivator(
        db, db.orientationDao(), db.goalDao(), db.contextDao(), db.canonicalScoringAuthorityStateDao())

    private suspend fun WifiTestNode.currentGoal() = requireNotNull(db.goalDao().getGoalById(goal.id))

    private suspend fun WifiTestNode.seedMappedGoal() {
        db.goalDao().insertGoal(goal)
        db.orientationDao().apply {
            upsertManagedSubjects(listOf(rows.subject))
            upsertOrientations(listOf(rows.orientation))
            upsertAssessmentRevisions(listOf(rows.revision))
            upsertAssessments(listOf(rows.assessment))
            upsertLegacyMappings(listOf(rows.mapping.copy(state = "CUT_OVER")))
        }
        scoring().ensureActivated(500L)
        db.workspaceDao().upsert(listOf(WorkspaceEntity(
            id = placement.workspaceId, nameOverride = "Workspace", descriptionOverride = null, roleCode = null,
            createdAt = 1000L, updatedAt = 1000L, syncedAt = null, isDeleted = false, version = 1L,
            provenance = "CANONICAL_ONLY", sourceContextId = null,
        )))
        db.orientationDao().upsertWorkspaceCapabilities(listOf(WorkspaceCapabilityInstanceEntity(
            id = placement.capabilityInstanceId, workspaceId = placement.workspaceId, capabilityType = "BACKLOG",
            instanceKey = "default", capabilityOrder = 0L, state = "ACTIVE", configurationVersion = 1,
            configuration = "{}", createdAt = 1000L, updatedAt = 1000L, syncedAt = null, isDeleted = false, version = 1L,
        )))
        db.workspaceBacklogEntryDao().upsert(listOf(placement))
    }
}
