package com.romankozak.forwardappmobile.core.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.gson.Gson
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSnapshot
import com.romankozak.forwardappmobile.data.workspace.WorkspacePresentationPreferencesRepository
import com.romankozak.forwardappmobile.data.workspace.WorkspacePreferenceConflicts
import com.romankozak.forwardappmobile.sync.WifiDeliveryDirection
import kotlinx.coroutines.flow.first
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
class WifiPreferenceMergeParityRoomTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val databases = mutableListOf<String>()
    private val gson = Gson()
    private val aIdentity by lazy { wifiTestIdentity(tmp.root, "a") }
    private val bIdentity by lazy { wifiTestIdentity(tmp.root, "b") }
    private val aChannel by lazy { aIdentity.confirm(bIdentity.certificate) }
    private val bChannel by lazy { bIdentity.confirm(aIdentity.certificate) }

    private suspend fun open(): WifiTestNode {
        val name = "parity-${UUID.randomUUID()}"
        databases.add(name)
        return WifiTestNode.open(context, name)
    }

    @After fun cleanup() { databases.forEach { context.deleteDatabase(it) } }

    private fun WifiTestNode.repository() =
        WorkspacePresentationPreferencesRepository(db, db.workspaceDao(), db.workspacePresentationPreferencesDao())

    private suspend fun WifiTestNode.rows() =
        db.workspacePresentationPreferencesDao().getAll().associate { it.workspaceId to it.toTransportSnapshot() }

    private suspend fun WifiTestNode.seed() {
        val ids = listOf("version", "time", "tie", "identical")
        db.workspaceDao().upsert(ids.map { id ->
            WorkspaceEntity(id, id, null, null, 1, 1, null, false, 1, "STANDALONE", null)
        })
        ids.forEach { repository().setDefaultViewMode(it, "LIST", 10) }
    }

    private suspend fun editOffline(a: WifiTestNode, b: WifiTestNode) {
        val left = a.repository()
        val right = b.repository()
        left.setDefaultViewMode("version", "intermediate", 18)
        left.setDefaultViewMode("version", "from A", 19)
        right.setDefaultViewMode("version", "from B", 30)
        left.setDefaultViewMode("time", "from A", 20)
        right.setDefaultViewMode("time", "from B", 21)
        left.setShowCheckboxes("tie", true, 20)
        right.setDefaultViewMode("tie", "from B", 20)
        left.setShowCheckboxes("identical", true, 20)
        right.setShowCheckboxes("identical", true, 20)
    }

    private suspend fun incrementalTransfer(
        sender: WifiTestNode, receiver: WifiTestNode, local: WifiPairChannel, remote: WifiPairChannel,
    ): WifiPreferenceRound {
        val client = WifiEpochNegotiation(sender.store, local)
        val server = WifiEpochNegotiation(receiver.store, remote)
        val (sent, received) = wifiLoopback(
            { client.exchangePreferences(it, File(tmp.root, requireNotNull(sender.db.openHelper.databaseName))) },
            { socket ->
                server.acceptPreferences(socket, File(tmp.root, requireNotNull(receiver.db.openHelper.databaseName))) { body ->
                    val rows = body.bufferedReader().use { gson.fromJson(it, Array<WorkspacePresentationPreferencesSnapshot>::class.java) }
                    receiver.db.mergeWorkspacePresentationPreferences(rows.toList())
                }
            },
        )
        return sent.getOrThrow().also { assertEquals(it, received.getOrThrow()) }
    }

    private data class PairState(
        val a: Map<String, WorkspacePresentationPreferencesSnapshot>,
        val b: Map<String, WorkspacePresentationPreferencesSnapshot>,
    )

    private suspend fun exercise(incremental: Boolean, aStarts: Boolean): PairState = open().use { a ->
        open().use { b ->
            suspend fun exchange(fromA: Boolean): WifiPreferenceRound? {
                val sender = if (fromA) a else b
                val receiver = if (fromA) b else a
                if (incremental) {
                    return if (fromA) incrementalTransfer(sender, receiver, aChannel, bChannel)
                    else incrementalTransfer(sender, receiver, bChannel, aChannel)
                }
                fullPreferenceTransfer(sender, receiver)
                return null
            }

            a.seed()
            b.seed()
            exchange(aStarts)
            exchange(!aStarts)
            editOffline(a, b)
            val before = PairState(a.rows(), b.rows())
            val left = before.a.getValue("tie")
            val right = before.b.getValue("tie")
            assertEquals(left.version, right.version)
            assertEquals(left.updatedAt, right.updatedAt)
            assertNotEquals(left, right)

            exchange(aStarts)
            exchange(!aStarts)
            // Return any accepted winner through the other direction's own journal.
            exchange(aStarts)
            exchange(!aStarts)
            if (incremental) {
                assertEquals(WifiPreferenceRound.Idle, exchange(true))
                assertEquals(WifiPreferenceRound.Idle, exchange(false))
            }
            val after = PairState(a.rows(), b.rows())
            for (rows in listOf(after.a, after.b)) {
                assertEquals(before.a.getValue("version"), rows.getValue("version"))
                assertEquals(before.b.getValue("time"), rows.getValue("time"))
                assertEquals(before.a.getValue("identical"), rows.getValue("identical"))
            }
            assertEquals(left, after.a.getValue("tie"))
            assertEquals(right, after.b.getValue("tie"))
            val inbox = WorkspacePreferenceConflicts(a.db)
            val conflict = inbox.observe().first().single()
            assertEquals(left, conflict.local)
            assertEquals(listOf(right), conflict.alternatives)
            val other = WorkspacePreferenceConflicts(b.db)
            assertEquals(listOf(left), other.observe().first().single().alternatives)

            val chosen = if (aStarts) left else right
            assertTrue(inbox.resolve(conflict, chosen))
            assertFalse(inbox.resolve(conflict, chosen))
            assertTrue(inbox.observe().first().isEmpty())
            val resolved = a.rows().getValue("tie")
            assertEquals(chosen.copy(version = chosen.version + 1, updatedAt = resolved.updatedAt), resolved)
            exchange(true)
            assertEquals(resolved, b.rows().getValue("tie"))
            assertTrue(other.observe().first().isEmpty())
            after
        }
    }

    @Test fun oldAcknowledgedDirectionChecksDivergentRowsOnUpgrade() = runBlocking {
        open().use { a -> open().use { b ->
            a.seed()
            b.seed()
            a.repository().setShowCheckboxes("tie", true, 20)
            b.repository().setDefaultViewMode("tie", "from B", 20)
            val old = WifiDeliveryDirection(aChannel.bindingId, WorkspacePreferenceCapture(a.sql).generation(),
                WorkspacePreferenceCapture(b.sql).generation(), 1, "old-coverage")
            a.store.register(old, WifiDeliveryStore.Role.SEND)
            b.store.register(old, WifiDeliveryStore.Role.RECEIVE)
            val head = WorkspacePreferenceCapture(a.sql).highWater()
            a.sql.execSQL("UPDATE wifi_delivery SET acknowledged=? WHERE role='SEND'", arrayOf(head))
            b.sql.execSQL("UPDATE wifi_delivery SET transferId='old',throughSeq=?,digest=? WHERE role='RECEIVE'",
                arrayOf<Any?>(head, "0".repeat(64)))
            val delivery = incrementalTransfer(a, b, aChannel, bChannel) as WifiPreferenceRound.Delivered
            assertNotEquals(old.epoch, delivery.receipt.manifest.direction.epoch)
            assertNull(delivery.receipt.manifest.fromExclusive)
            assertEquals("tie", WorkspacePreferenceConflicts(b.db).observe().first().single().workspaceId)
        } }
    }

    @Test fun offlineEditsMatchFullMergeWhenAStarts() = runBlocking {
        assertEquals(exercise(incremental = false, aStarts = true), exercise(incremental = true, aStarts = true))
    }

    @Test fun offlineEditsMatchFullMergeWhenBStarts() = runBlocking {
        assertEquals(exercise(incremental = false, aStarts = false), exercise(incremental = true, aStarts = false))
    }
}
