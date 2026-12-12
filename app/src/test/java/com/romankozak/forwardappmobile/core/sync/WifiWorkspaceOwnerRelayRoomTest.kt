package com.romankozak.forwardappmobile.core.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.data.workspace.WorkspacePresentationPreferencesRepository
import com.romankozak.forwardappmobile.sync.WifiDeliveryReceipt
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class WifiWorkspaceOwnerRelayRoomTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefix = UUID.randomUUID().toString()
    private val owner = WorkspaceEntity("w", "A", null, null, 1, 1, null, false, 1, "STANDALONE", null)
    private suspend fun open(id: String) = WifiTestNode.open(context, prefix + id, workspaceOwners = true)
    @After fun cleanup() { listOf("A", "B", "C").forEach { context.deleteDatabase(prefix + it) } }

    private suspend fun round(client: WifiEpochNegotiation, server: WifiEpochNegotiation): WifiPreferenceRound {
        val (left, right) = wifiLoopback({ client.exchangeWorkspaceOwners(it, tmp.root) },
            { server.acceptWorkspaceOwners(it, tmp.root) })
        return left.getOrThrow().also { assertEquals(it, right.getOrThrow()) }
    }

    @Test fun restartedReceiverRelaysDeltaOfflineAndRecoversLostReceipt() = runBlocking {
        val aId = wifiTestIdentity(tmp.root, "a")
        val bId = wifiTestIdentity(tmp.root, "b")
        val cId = wifiTestIdentity(tmp.root, "c")
        val ab = aId.confirm(bId.certificate)
        val ba = bId.confirm(aId.certificate)
        val bc = bId.confirm(cId.certificate)
        val cb = cId.confirm(bId.certificate)

        val lost = open("A").use { a ->
            open("B").use { b ->
                a.db.workspaceDao().upsert(listOf(owner))
                val prefs = WorkspacePresentationPreferencesRepository(a.db, a.db.workspaceDao(), a.db.workspacePresentationPreferencesDao())
                prefs.setDefaultViewMode(owner.id, "LIST", 2)
                val client = WifiEpochNegotiation(a.store, ab)
                val server = WifiEpochNegotiation(b.store, ba)
                val mismatch = wifiLoopback({ client.exchangeWorkspaceOwners(it, tmp.root) },
                    { server.acceptPreferences(it, tmp.root) { error("Wrong scope") } })
                assertTrue(mismatch.first.isFailure && mismatch.second.isFailure)
                assertNull(b.store.negotiationState(ba.bindingId, WifiDeliveryStore.Role.RECEIVE).active)
                val baseline = (round(client, server) as WifiPreferenceRound.Delivered).receipt.manifest
                assertNull(baseline.fromExclusive)
                assertEquals(WorkspaceOwnerJournal.COVERAGE, baseline.direction.coverageVersion)
                assertEquals(owner, b.db.workspaceDao().getById(owner.id))
                open("C").use { c ->
                    assertTrue(round(WifiEpochNegotiation(b.store, bc), WifiEpochNegotiation(c.store, cb)) is WifiPreferenceRound.Delivered)
                }
                prefs.setDefaultViewMode(owner.id, "GRID", 3)
                val (left, right) = wifiLoopback(
                    { (client.exchangeWorkspaceOwners(it, tmp.root) as WifiPreferenceRound.Delivered).receipt },
                    { raw -> server.respondForCheckpoint(raw, workspaceOwners = true) { direction, input, output ->
                        WifiCheckpointFrames.writeCheckpoint(output, b.store.receiver(direction))
                        assertEquals(WifiCheckpointCommand.SEND_BODY, WifiCheckpointFrames.readCommand(input))
                        WifiDeliveryFrames.receive(input, direction, b.store, tmp.root, b.store::applyWorkspaceOwners)
                    } },
                )
                assertTrue(left.isFailure)
                right.getOrThrow().also { receipt ->
                    assertEquals(baseline.throughInclusive, receipt.manifest.fromExclusive)
                    assertEquals(receipt.manifest, a.store.sender(receipt.manifest.direction).pending)
                }
            }
        }
        open("B").use { b ->
            val head = WorkspaceOwnerJournal(b.sql).window().head
            assertEquals(lost, b.store.receiver(lost.manifest.direction).lastReceipt)
            open("C").use { c ->
                val client = WifiEpochNegotiation(b.store, bc)
                val server = WifiEpochNegotiation(c.store, cb)
                val relay = (round(client, server) as WifiPreferenceRound.Delivered).receipt.manifest
                assertNotNull(relay.fromExclusive)
                assertNotEquals(lost.manifest.direction.bindingId, relay.direction.bindingId)
                assertEquals("GRID", c.db.workspacePresentationPreferencesDao().getRaw(owner.id)?.defaultViewModeName)
                assertEquals(WifiPreferenceRound.Idle, round(client, server))
            }
            open("A").use { a ->
                val client = WifiEpochNegotiation(a.store, ab)
                val server = WifiEpochNegotiation(b.store, ba)
                assertEquals(WifiPreferenceRound.Recovered(lost), round(client, server))
                assertNull(a.store.sender(lost.manifest.direction).pending)
                assertEquals(head, WorkspaceOwnerJournal(b.sql).window().head)
                assertEquals(WifiPreferenceRound.Idle, round(client, server))
            }
        }
    }
}
