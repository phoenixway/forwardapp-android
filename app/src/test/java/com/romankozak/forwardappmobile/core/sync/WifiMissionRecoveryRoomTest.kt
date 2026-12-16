package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.entities.tactical.TacticalMission
import com.romankozak.forwardappmobile.shared.core.models.orientation.WorkspaceProvenance
import com.romankozak.forwardappmobile.sync.WifiDeliveryManifest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
class WifiMissionRecoveryRoomTest : WifiDayCheckpointFixture() {
    private val workspace = WorkspaceEntity(
        id = "workspace", nameOverride = "Work", descriptionOverride = null, roleCode = null,
        createdAt = 1000L, updatedAt = 1000L, syncedAt = null, isDeleted = false, version = 1L,
        provenance = WorkspaceProvenance.STANDALONE.name,
    )
    private val mission = TacticalMission(
        id = 17L, title = "Review", description = null, deadline = 12000L, projectId = null,
        createdAt = 1000L, updatedAt = 1000L, version = 1L,
    )
    private val edited = mission.copy(
        title = "Review results", orderInWeek = 4L, linkedProjectIds = listOf("second"),
        version = 2L, updatedAt = 2000L,
    )

    @Test fun isolatedInsertEditAndRetirementKeepWorkspaceIdentity() = runBlocking {
        peers { a, b ->
            a.db.workspaceDao().upsert(listOf(workspace))
            val baseline = delivered(a, b)
            val dao = a.db.tacticalMissionDao()
            val id = dao.insertMission(mission.copy(id = 0, projectId = workspace.id))
            assertTrue(id > 0)
            val inserted = fullAfter(a, b, baseline)
            assertEquals(mission.copy(id = id, projectWorkspaceId = workspace.id), b.readMission(id))

            val changed = edited.copy(id = id, projectWorkspaceId = workspace.id)
            assertEquals(id, dao.insertMission(changed))
            val revision = fullAfter(a, b, inserted)
            assertEquals(changed, b.readMission(id))
            assertTrue(b.db.planningDao().getAllCommitments().isEmpty())
            WifiTestNode.open(context, prefix + "reference", true).use { reference ->
                reference.mergeFullFrom(a)
                assertEquals(b.readMission(id), reference.readMission(id))
            }
            val window = WorkspaceOwnerJournal(a.sql).window()
            assertEquals(1, dao.markMissionSyncedIfVersionMatches(id, changed.version, 2500L))
            assertEquals(window, WorkspaceOwnerJournal(a.sql).window())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))

            val retired = changed.copy(isDeleted = true, version = 3L, updatedAt = 3000L)
            dao.updateMission(retired)
            val retirement = fullAfter(a, b, revision)
            assertEquals(retired, b.readMission(id))
            dao.deleteMissionById(id)
            assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
            assertNull(a.store.sender(retirement.direction).pending)
            assertUnadvanced(a, b, retirement)
            assertEquals(retired, b.readMission(id))
        }
    }

    @Test fun newerLocalRevisionSurvivesStaleImageAndEchoKeepsLocalAcknowledgement() = runBlocking {
        peers { a, b ->
            a.db.tacticalMissionDao().insertMission(mission)
            val baseline = delivered(a, b)
            val reverse = (round(b, a, reverse = true) as WifiPreferenceRound.Delivered).receipt.manifest
            val local = edited.copy(version = 3L, description = "Local", syncedAt = 4000L)
            b.db.tacticalMissionDao().updateMission(local)
            a.db.tacticalMissionDao().updateMission(edited.copy(updatedAt = 5000L))
            val forward = fullAfter(a, b, baseline)
            assertEquals(local, b.readMission())
            fullAfter(b, a, reverse, reverse = true)
            assertEquals(local, a.readMission())
            b.db.tacticalMissionDao().markMissionSyncedIfVersionMatches(local.id, local.version, 6000L)
            val before = WorkspaceOwnerJournal(b.sql).window()
            fullAfter(a, b, forward)
            assertEquals(local.copy(syncedAt = 6000L), b.readMission())
            assertEquals(before, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
        }
    }

    @Test fun undatedLegacyMissionReplaysWithoutEchoAndKeepsItsVersionedEdits() = runBlocking {
        peers { a, b ->
            val legacy = mission.copy(createdAt = 0L, updatedAt = null, version = 0L)
            a.db.tacticalMissionDao().insertMission(legacy)
            val baseline = delivered(a, b)
            val before = WorkspaceOwnerJournal(b.sql).window()
            val image = tmp.newFile()
            a.full().write(image)
            b.full().withPreparedMerge(image, {}) { merge -> b.db.withTransaction { merge() } }
            assertEquals(before, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(legacy, b.readMission())
            val changed = legacy.copy(order = 123L, version = 1L, updatedAt = 2000L)
            a.db.tacticalMissionDao().updateMission(changed)
            fullAfter(a, b, baseline)
            assertEquals(changed, b.readMission())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun concurrentRetirementAndEditAtOneVersionCannotDivergeSilently() = runBlocking {
        assertRejected(edited.copy(isDeleted = true, updatedAt = 1900L), "Conflicting mission lifecycle")
    }

    @Test fun tiedDivergentPayloadBlocksReceipt() = runBlocking {
        assertRejected(edited.copy(orderInWeek = 7L), "Conflicting mission revision")
    }

    @Test fun independentlyAllocatedIdCannotBeOverwrittenByAHigherRevision() = runBlocking {
        assertRejected(mission.copy(createdAt = 900L), "Conflicting mission identity")
    }

    @Test fun malformedMissionOrLinkRollsBackTheEntireCheckpoint() = runBlocking {
        peers { a, b ->
            a.db.tacticalMissionDao().insertMission(mission)
            val image = tmp.newFile()
            a.full().write(image)
            val original = JsonParser.parseString(image.readText()).asJsonObject
            val window = WorkspaceOwnerJournal(b.sql).window()
            suspend fun reject(reason: String, mutate: (JsonObject, JsonObject) -> Unit) {
                val copy = original.deepCopy()
                val bundle = copy.getAsJsonObject("snapshotBundle")
                mutate(bundle, bundle.getAsJsonArray("tacticalMissions").single().asJsonObject)
                image.writeText(copy.toString())
                val failure = runCatching {
                    b.full().withPreparedMerge(image, {}) { merge -> b.db.withTransaction { merge() } }
                }.exceptionOrNull()
                val trace = requireNotNull(failure).stackTraceToString()
                assertTrue(trace, trace.contains(reason))
                assertNull(b.readMission())
                assertEquals(window, WorkspaceOwnerJournal(b.sql).window())
            }
            reject("MISSING_WORKSPACE") { _, row -> row.addProperty("projectId", "missing") }
            reject("Invalid or repeated mission identity") { _, row -> row.addProperty("id", 0) }
            reject("Invalid or repeated mission identity") { bundle, row ->
                bundle.getAsJsonArray("tacticalMissions").add(row.deepCopy())
            }
            reject("Invalid or repeated mission attachment") { bundle, _ ->
                bundle.getAsJsonArray("tacticalMissionAttachments").add(JsonObject().apply {
                    addProperty("missionId", mission.id)
                    addProperty("attachmentId", "missing")
                })
            }
        }
    }

    private suspend fun assertRejected(local: TacticalMission, reason: String) {
        peers { a, b ->
            val baseline = delivered(a, b)
            a.db.tacticalMissionDao().insertMission(edited)
            b.db.tacticalMissionDao().insertMission(local)
            val before = WorkspaceOwnerJournal(b.sql).window()
            val failure = requireNotNull(runCatching { round(a, b) }.exceptionOrNull()).stackTraceToString()
            assertTrue(failure, failure.contains(reason))
            assertTrue(requireNotNull(a.store.sender(baseline.direction).pending).isFullRoomImage)
            assertUnadvanced(a, b, baseline)
            assertEquals(local, b.readMission())
            assertEquals(before, WorkspaceOwnerJournal(b.sql).window())
        }
    }

    private suspend fun WifiTestNode.readMission(id: Long = mission.id) = db.tacticalMissionDao().getMissionById(id)

    private suspend fun fullAfter(
        a: WifiTestNode, b: WifiTestNode, previous: WifiDeliveryManifest, reverse: Boolean = false,
    ) = (round(a, b, reverse) as WifiPreferenceRound.Delivered).receipt.manifest.also {
        assertTrue(it.isFullRoomImage)
        assertEquals(previous.direction, it.direction)
        assertEquals(previous.throughInclusive, it.fromExclusive)
        assertTrue(it.throughInclusive > previous.throughInclusive)
    }

    private suspend fun assertUnadvanced(a: WifiTestNode, b: WifiTestNode, baseline: WifiDeliveryManifest) {
        assertEquals(baseline.throughInclusive, a.store.sender(baseline.direction).acknowledgedThrough)
        assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
    }
}
