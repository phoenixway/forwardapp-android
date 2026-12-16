package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.entities.ArcQuestEntity
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.data.orientation.CanonicalOrientationKindCoordinator
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningSyncStore
import com.romankozak.forwardappmobile.shared.core.models.orientation.OrientationKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class WifiArcQuestRecoveryRoomTest : WifiArcQuestFixture() {
    private val manual = ArcQuestEntity(id = "manual", arcKey = "2030-04", title = "Quest", createdAt = 1000L)

    private suspend fun WifiTestNode.quest() = requireNotNull(db.arcQuestDao().getById(manual.id))
    private suspend fun WifiTestNode.focus() = db.planningDao().getArcQuestCommitments(listOf(manual.id)).single()

    @Test fun operationalLinksDeliverIndependentlyAndProjectionIsIdempotent() = runBlocking {
        peers { a, b ->
            val row = a.seedArcQuest(manual)
            val focus = a.focus()
            val baseline = delivered(a, b)
            val linked = row.copy(linkedMissionId = 7L, linkedContextId = "work", version = row.version + 1)
            a.db.arcQuestDao().update(linked)
            val image = delivered(a, b)
            assertTrue(image.isFullRoomImage)
            assertEquals(baseline.throughInclusive, image.fromExclusive)
            assertEquals(linked, b.quest())
            assertEquals(focus, b.focus())
            val before = WorkspaceOwnerJournal(b.sql).window()
            repeat(2) { b.mergeFullFrom(a) }
            assertEquals(before, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(linked, b.quest())
            a.db.arcQuestDao().insert(linked.copy(syncedAt = 9000L))
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            a.db.arcQuestDao().update(linked.copy(arcKey = "2030-05"))
            assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
        }
    }

    @Test fun independentCanonicalChangesComposeWithNewerReceiverLinksAndRelayBack() = runBlocking {
        peers { a, b ->
            val row = a.seedArcQuest(manual)
            delivered(a, b)
            round(b, a, reverse = true)
            val local = row.copy(linkedMissionId = 42L, version = row.version + 1L)
            b.db.arcQuestDao().update(local)
            val focus = a.focus()
            val subject = requireNotNull(a.db.orientationDao().getManagedSubject(focus.orientationId))
            a.db.orientationDao().upsertManagedSubjects(listOf(subject.copy(title = "New title",
                updatedAt = subject.updatedAt + 1L, version = subject.version + 1L)))
            a.db.planningDao().upsertCommitment(focus.copy(commitmentOrder = 12L,
                updatedAt = (focus.updatedAt ?: focus.createdAt) + 1L, version = focus.version + 1L))
            Strategic(a.db).adapter.projectCompatibilityRows()
            assertEquals(row.version, a.quest().version)
            assertTrue(delivered(a, b).isFullRoomImage)
            val expected = local.copy(title = "New title", order = 12L)
            assertEquals(expected, b.quest())
            round(b, a, reverse = true)
            assertEquals(expected, a.quest())
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
        }
    }

    @Test fun directionKeepsItsIdentityAndRetiringParticipationPreservesTheSubject() = runBlocking {
        peers { a, b ->
            a.seedArcQuest(manual)
            delivered(a, b)
            val focus = a.focus()
            val strategic = Strategic(a.db)
            val coordinator = CanonicalOrientationKindCoordinator(a.db, strategic.orientations)
            coordinator.transform(coordinator.preview(focus.orientationId), OrientationKind.DIRECTION, System.currentTimeMillis())
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals(OrientationKind.DIRECTION.name, b.db.orientationDao().getOrientation(focus.orientationId)?.kind)
            assertEquals(focus, b.focus())
            assertEquals(a.quest(), b.quest())
            strategic.adapter.deleteQuest(a.quest())
            assertTrue(delivered(a, b).isFullRoomImage)
            assertTrue(b.focus().isDeleted)
            assertTrue(b.quest().isDeleted)
            assertFalse(requireNotNull(b.db.orientationDao().getManagedSubject(focus.orientationId)).isDeleted)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun matchingLocalRowsCannotMaskMissingOrContradictoryParticipationInTheImage() = runBlocking {
        peers { a, b ->
            val row = a.seedArcQuest(manual)
            delivered(a, b)
            val focus = CanonicalPlanningSyncStore(a.db).loadAllCommitments().single()
            val valid = SnapshotBundle(arcQuests = listOf(row), planningCommitments = listOf(focus))
            val before = WorkspaceOwnerJournal(b.sql).window()
            b.db.applyArcQuestCheckpoint(valid)
            for (invalid in listOf(
                valid.copy(arcQuests = emptyList()),
                valid.copy(arcQuests = listOf(row, row)),
                valid.copy(arcQuests = listOf(row.copy(isDeleted = true))),
                valid.copy(planningCommitments = emptyList()),
                valid.copy(planningCommitments = listOf(focus, focus)),
            )) {
                val result = runCatching { b.db.applyArcQuestCheckpoint(invalid) }
                assertTrue(result.exceptionOrNull() is IllegalArgumentException)
            }
            assertEquals(before, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(row, b.quest())
        }
    }

    @Test fun tiedOperationalConflictKeepsLocalLinksAndPreviousReceipt() = runBlocking {
        peers { a, b ->
            val row = a.seedArcQuest(manual)
            val baseline = delivered(a, b)
            val local = row.copy(linkedMissionId = 8L, version = row.version + 1L)
            a.db.arcQuestDao().update(local.copy(linkedMissionId = 9L))
            b.db.arcQuestDao().update(local)
            val before = WorkspaceOwnerJournal(b.sql).window()
            assertTrue(runCatching { round(a, b) }.isFailure)
            assertEquals(local, b.quest())
            assertEquals(before, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
        }
    }
}
