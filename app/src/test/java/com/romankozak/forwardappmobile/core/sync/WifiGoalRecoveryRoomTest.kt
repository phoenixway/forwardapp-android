package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toEntity
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.context.GoalSnapshot
import com.romankozak.forwardappmobile.core.data.models.entities.Goal
import com.romankozak.forwardappmobile.core.data.models.entities.LinkType
import com.romankozak.forwardappmobile.core.data.models.entities.RelatedLink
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
class WifiGoalRecoveryRoomTest : WifiDayCheckpointFixture() {
    private val goal = Goal(
        id = "goal", text = "Prepare the field guide", completed = false,
        createdAt = 1000L, updatedAt = 1000L, version = 1L, tags = listOf("fieldwork"),
    )
    private val vaultLink = RelatedLink(LinkType.OBSIDIAN, "Field notes/Guide.md", "Guide", "Research Vault")
    private val revised = goal.copy(
        updatedAt = 2000L, version = 2L,
        valueImportance = 7.25f, valueImpact = 6.5f, effort = 4.5f, cost = 3.125f, risk = 2.75f,
        weightEffort = 1.25f, rawScore = 12.25f, displayScore = 12, relativeSize = 3,
        relatedLinks = listOf(vaultLink, RelatedLink(LinkType.URL, "https://example.org/fieldwork")),
    )

    @Test
    fun legacyIntegerImageStillLoadsAndContradictoryCoordinatesAreRejected() {
        val gson = Gson()
        val image = gson.toJsonTree(revised.toSnapshot()).asJsonObject
        val exact = requireNotNull(image.remove("exactScores"))
        image.remove("relatedLinks")
        val restored = gson.fromJson(image, GoalSnapshot::class.java).toEntity()
        assertEquals(revised.copy(valueImportance = 7f, valueImpact = 6f, effort = 4f,
            cost = 3f, risk = 2f, relatedLinks = null), restored)
        image.add("exactScores", exact)
        image.addProperty("effort", 99)
        assertTrue(runCatching { gson.fromJson(image, GoalSnapshot::class.java).toEntity() }.isFailure)
    }

    @Test
    fun fractionalScoresAndLinksSurviveFullRecoveryAndOrdinaryMerge() = runBlocking {
        peers { sender, receiver ->
            val baseline = deliverBaseline(sender, receiver)
            WifiTestNode.open(context, prefix + "reference", true).use { reference ->
                reference.mergeFullFrom(sender)
                assertEquals(goal, reference.readGoal())

                sender.db.goalDao().insertGoal(revised)
                val recovery = fullAfter(sender, receiver, baseline)
                assertEquals(revised, receiver.readGoal())
                reference.mergeFullFrom(sender)
                assertEquals(revised, reference.readGoal())

                val image = tmp.newFile()
                sender.full().write(image)
                val exported = image.reader().use { JsonParser.parseReader(it) }.asJsonObject
                    .getAsJsonObject("snapshotBundle").getAsJsonArray("goals").single().asJsonObject
                mapOf("valueImportance" to "7", "valueImpact" to "6", "effort" to "4", "cost" to "3", "risk" to "2")
                    .forEach { (field, integer) -> assertEquals(field, integer, exported.get(field).toString()) }

                val window = WorkspaceOwnerJournal(receiver.sql).window()
                val acknowledged = revised.copy(syncedAt = 4000L)
                receiver.db.goalDao().updateGoal(acknowledged)
                receiver.full().withPreparedMerge(image, {}) { merge -> receiver.db.withTransaction { merge() } }
                assertEquals(acknowledged, receiver.readGoal())
                assertEquals(window, WorkspaceOwnerJournal(receiver.sql).window())

                val senderWindow = WorkspaceOwnerJournal(sender.sql).window()
                sender.db.goalDao().insertGoals(listOf(revised, acknowledged))
                assertEquals(acknowledged, sender.readGoal())
                assertEquals(senderWindow, WorkspaceOwnerJournal(sender.sql).window())
                assertEquals(WifiPreferenceRound.Idle, round(sender, receiver))
                assertEquals(recovery, receiver.store.receiver(recovery.direction).lastReceipt?.manifest)
            }
        }
    }

    @Test
    fun newerReceiverGoalSurvivesFullRecoveryAndRelaysBackToIdle() = runBlocking {
        peers { a, b ->
            val forwardBaseline = deliverBaseline(a, b)
            val reverseBaseline = (round(b, a, reverse = true) as WifiPreferenceRound.Delivered).receipt.manifest

            a.db.goalDao().updateGoal(revised.copy(updatedAt = 4000L))
            val newer = revised.copy(version = 3L, effort = 4.75f, relatedLinks = listOf(vaultLink))
            b.db.goalDao().updateGoals(listOf(newer))
            val forward = fullAfter(a, b, forwardBaseline)
            assertEquals(newer, b.readGoal())
            fullAfter(b, a, reverseBaseline, reverse = true)
            assertEquals(newer, a.readGoal())

            val beforeEcho = WorkspaceOwnerJournal(b.sql).window()
            fullAfter(a, b, forward)
            assertEquals(newer, b.readGoal())
            assertEquals(beforeEcho, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
        }
    }

    @Test
    fun sameRevisionWithDifferentVaultRejectsFullImage() = runBlocking {
        val links = revised.relatedLinks.orEmpty().map { link ->
            if (link == vaultLink) link.copy(vault = "Archive") else link
        }
        assertTiedRevisionRejected(revised.copy(relatedLinks = links))
    }

    @Test
    fun sameRevisionWithDifferentFractionAtSameLegacyIntegerRejectsFullImage() = runBlocking {
        assertTiedRevisionRejected(revised.copy(effort = 4.75f))
    }

    @Test
    fun versionedRetirementRecoversAndPhysicalRemovalRequiresEvidence() = runBlocking {
        peers { sender, receiver ->
            val baseline = deliverBaseline(sender, receiver)
            val tombstone = revised.copy(isDeleted = true)
            sender.db.goalDao().insertAll(listOf(tombstone))
            val retirement = fullAfter(sender, receiver, baseline)
            assertEquals(tombstone, receiver.readGoal())
            assertTrue(receiver.db.goalDao().getAllVisible().isEmpty())

            sender.db.goalDao().deleteGoalById(goal.id)
            assertNull(sender.readGoal())
            assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(sender, receiver))
            assertNull(sender.store.sender(retirement.direction).pending)
            assertUnadvanced(sender, receiver, retirement)
            assertEquals(tombstone, receiver.readGoal())
        }
    }

    private suspend fun assertTiedRevisionRejected(local: Goal) {
        peers { sender, receiver ->
            val baseline = deliverBaseline(sender, receiver)
            val other = goal.copy(id = "other")
            sender.db.goalDao().insertGoals(listOf(other, revised))
            receiver.db.goalDao().updateGoal(local)
            assertNull(sender.db.orientationDao().getLegacyMapping("GOAL", goal.id))
            assertNull(receiver.db.orientationDao().getLegacyMapping("GOAL", goal.id))
            val window = WorkspaceOwnerJournal(receiver.sql).window()

            val failure = requireNotNull(runCatching { round(sender, receiver) }.exceptionOrNull()).stackTraceToString()
            assertTrue(failure, failure.contains("Conflicting Goal revision"))
            val pending = requireNotNull(sender.store.sender(baseline.direction).pending)
            assertTrue(pending.isFullRoomImage)
            assertEquals(baseline.throughInclusive, pending.fromExclusive)
            assertUnadvanced(sender, receiver, baseline)
            assertEquals(local, receiver.readGoal())
            assertNull(receiver.db.goalDao().getGoalById(other.id))
            assertEquals(window, WorkspaceOwnerJournal(receiver.sql).window())
        }
    }

    private suspend fun deliverBaseline(sender: WifiTestNode, receiver: WifiTestNode): WifiDeliveryManifest {
        sender.db.goalDao().insertGoal(goal)
        return delivered(sender, receiver).also {
            assertTrue(it.isFullRoomImage)
            assertEquals(goal, receiver.readGoal())
        }
    }

    private suspend fun fullAfter(
        sender: WifiTestNode, receiver: WifiTestNode, previous: WifiDeliveryManifest, reverse: Boolean = false,
    ) = (round(sender, receiver, reverse) as WifiPreferenceRound.Delivered).receipt.manifest.also {
        assertTrue(it.isFullRoomImage)
        assertEquals(previous.direction, it.direction)
        assertEquals(previous.throughInclusive, it.fromExclusive)
        assertTrue(it.throughInclusive > previous.throughInclusive)
    }

    private suspend fun assertUnadvanced(sender: WifiTestNode, receiver: WifiTestNode, baseline: WifiDeliveryManifest) {
        assertEquals(baseline.throughInclusive, sender.store.sender(baseline.direction).acknowledgedThrough)
        assertEquals(baseline, receiver.store.receiver(baseline.direction).lastReceipt?.manifest)
    }

    private suspend fun WifiTestNode.readGoal() = db.goalDao().getGoalById(goal.id)
}
