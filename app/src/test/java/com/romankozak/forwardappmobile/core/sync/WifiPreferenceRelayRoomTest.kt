package com.romankozak.forwardappmobile.core.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.gson.Gson
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSnapshot
import com.romankozak.forwardappmobile.data.workspace.WorkspacePresentationPreferencesRepository
import com.romankozak.forwardappmobile.sync.WifiDeliveryManifest
import com.romankozak.forwardappmobile.sync.WifiDeliveryReceipt
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class WifiPreferenceRelayRoomTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private enum class Phone { A, B, C }
    private val databaseNames = Phone.entries.associateWith { "relay-$it-${UUID.randomUUID()}" }
    private val owner = WorkspaceEntity("workspace", "W", null, null, 1, 1, null, false, 1, "STANDALONE", null)
    private val gson = Gson()

    private suspend fun <T> withPhone(phone: Phone, block: suspend (WifiTestNode) -> T): T =
        WifiTestNode.open(context, databaseNames.getValue(phone)).use { block(it) }

    @After fun clean() { databaseNames.values.forEach { context.deleteDatabase(it) } }

    private suspend fun WifiTestNode.edit(value: String, time: Long) =
        WorkspacePresentationPreferencesRepository(db, db.workspaceDao(), db.workspacePresentationPreferencesDao())
            .setDefaultViewMode(owner.id, value, time)

    private suspend fun WifiTestNode.image() =
        requireNotNull(db.workspacePresentationPreferencesDao().getRaw(owner.id)).toTransportSnapshot()

    private fun WifiTestNode.head() = WorkspacePreferenceCapture(sql).highWater()

    private suspend fun WifiTestNode.merge(file: File) {
        val rows = file.bufferedReader().use { gson.fromJson(it, Array<WorkspacePresentationPreferencesSnapshot>::class.java) }
        db.mergeWorkspacePresentationPreferences(rows.toList())
    }

    private inner class Direction(
        sender: WifiTestNode,
        private val receiver: WifiTestNode,
        senderPair: WifiPairChannel,
        receiverPair: WifiPairChannel,
    ) {
        private val client = WifiEpochNegotiation(sender.store, senderPair)
        private val server = WifiEpochNegotiation(receiver.store, receiverPair)
        private val sendDir = File(tmp.root, requireNotNull(sender.db.openHelper.databaseName))
        private val receiveDir = File(tmp.root, requireNotNull(receiver.db.openHelper.databaseName))

        suspend fun round(apply: suspend (File) -> Unit = { receiver.merge(it) }): WifiPreferenceRound {
            val (left, right) = wifiLoopback(
                { client.exchangePreferences(it, sendDir) },
                { server.acceptPreferences(it, receiveDir, apply) },
            )
            val result = left.getOrThrow()
            assertEquals(result, right.getOrThrow())
            return result
        }

        suspend fun delivered(from: Long?, through: Long): WifiDeliveryManifest {
            val manifest = (round() as WifiPreferenceRound.Delivered).receipt.manifest
            assertEquals(from, manifest.fromExclusive)
            assertEquals(through, manifest.throughInclusive)
            return manifest
        }

        suspend fun idle() {
            assertEquals(WifiPreferenceRound.Idle, round { error("Idle round invoked preference merge") })
        }

        suspend fun dropReplyAfterCommit(): WifiDeliveryReceipt {
            val (left, right) = wifiLoopback(
                { raw -> (client.exchangePreferences(raw, sendDir) as WifiPreferenceRound.Delivered).receipt },
                { raw -> server.respondForCheckpoint(raw) { direction, input, output ->
                    WifiCheckpointFrames.writeCheckpoint(output, receiver.store.receiver(direction))
                    assertEquals(WifiCheckpointCommand.SEND_BODY, WifiCheckpointFrames.readCommand(input))
                    WifiDeliveryFrames.receive(input, direction, receiver.store, receiveDir) { receiver.merge(it) }
                    // The socket closes here, after the Room commit and before FAR1.
                } },
            )
            assertTrue(left.isFailure)
            return right.getOrThrow()
        }
    }

    @Test fun relayWithSourceOfflineThenReverseExchangeConverges() = runBlocking {
        // Identities are per pairing: B has different credentials with A and with C.
        val a = wifiTestIdentity(tmp.root, "a-with-b")
        val bForA = wifiTestIdentity(tmp.root, "b-with-a")
        val bForC = wifiTestIdentity(tmp.root, "b-with-c")
        val c = wifiTestIdentity(tmp.root, "c-with-b")
        val ab = a.confirm(bForA.certificate)
        val ba = bForA.confirm(a.certificate)
        val bc = bForC.confirm(c.certificate)
        val cb = c.confirm(bForC.certificate)
        assertNotEquals(ab.bindingId, bc.bindingId)

        val lost = withPhone(Phone.B) { middle ->
            middle.db.workspaceDao().upsert(listOf(owner))
            middle.edit("first", 1)
            middle.edit("baseline", 2)
            withPhone(Phone.C) { last ->
                last.db.workspaceDao().upsert(listOf(owner))
                Direction(middle, last, bc, cb).delivered(null, 2)
                Direction(last, middle, cb, bc).delivered(null, 1)
            }
            withPhone(Phone.A) { first ->
                first.db.workspaceDao().upsert(listOf(owner))
                Direction(middle, first, ba, ab).delivered(null, 2)
                val outbound = Direction(first, middle, ab, ba)
                outbound.delivered(null, 1)
                first.edit("from A", 3)
                val receipt = outbound.dropReplyAfterCommit()
                assertEquals(receipt.manifest, first.store.sender(receipt.manifest.direction).pending)
                assertEquals(first.image(), middle.image())
                receipt
            }
        }

        // A stays closed. B reopens with only the B/C pair participating in the relay.
        val newest = withPhone(Phone.B) { middle ->
            withPhone(Phone.C) { last ->
                val forward = Direction(middle, last, bc, cb)
                val reverse = Direction(last, middle, cb, bc)
                val relayed = forward.delivered(2, 3)
                assertEquals(1L, lost.manifest.fromExclusive)
                assertEquals(2L, lost.manifest.throughInclusive)
                assertEquals(lost.manifest.direction.receiverGeneration, relayed.direction.senderGeneration)
                assertNotEquals(lost.manifest.direction.bindingId, relayed.direction.bindingId)
                assertEquals("from A", last.image().defaultViewModeName)
                assertEquals(middle.image(), last.image())

                reverse.delivered(1, 2)
                assertEquals(3L, middle.head())
                forward.idle()
                reverse.idle()

                last.edit("from C", 4)
                assertEquals("from C", last.image().defaultViewModeName)
                reverse.delivered(2, 3)
                assertEquals(last.image(), middle.image())
                assertEquals(lost, middle.store.receiver(lost.manifest.direction).lastReceipt)
                last.image()
            }
        }

        withPhone(Phone.B) { middle ->
            withPhone(Phone.A) { first ->
                val outbound = Direction(first, middle, ab, ba)
                val inbound = Direction(middle, first, ba, ab)
                assertEquals(WifiPreferenceRound.Recovered(lost), outbound.round { error("Recovered body reapplied") })
                inbound.delivered(2, 4)
                assertEquals(newest, first.image())
                outbound.delivered(2, 3)
                assertEquals(4L, middle.head())
                outbound.idle()
                inbound.idle()
            }
            withPhone(Phone.C) { last ->
                val forward = Direction(middle, last, bc, cb)
                forward.delivered(3, 4)
                assertEquals(3L, last.head())
                assertEquals(newest, middle.image())
                assertEquals(newest, last.image())
                forward.idle()
                Direction(last, middle, cb, bc).idle()
            }
        }
    }
}
