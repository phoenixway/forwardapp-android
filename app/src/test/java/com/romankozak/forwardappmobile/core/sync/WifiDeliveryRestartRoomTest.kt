package com.romankozak.forwardappmobile.core.sync

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.google.gson.Gson
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSnapshot
import com.romankozak.forwardappmobile.data.workspace.WorkspacePresentationPreferencesRepository
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.sync.*
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WifiDeliveryRestartRoomTest {
    @get:Rule val temp = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val names = List(2) { "delivery-${UUID.randomUUID()}" }
    private val direction = WifiDeliveryDirection("pair-ab", "a-gen", "b-gen", 1, "epoch")
    private val owner = WorkspaceEntity("workspace", "W", null, null, 1, 1, null, false, 1, "STANDALONE", null)
    private val gson = Gson()

    private class Phone(val db: AppDatabase, generation: String) {
        val store = WifiDeliveryStore(db) { generation }
        val sql get() = db.openHelper.writableDatabase
    }

    private suspend fun onBoth(block: suspend (Phone, Phone) -> Unit) {
        fun open(name: String) = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .allowMainThreadQueries().build()
        val a = open(names.first())
        try {
            val b = open(names.last())
            try { block(Phone(a, direction.senderGeneration), Phone(b, direction.receiverGeneration)) } finally { b.close() }
        } finally { a.close() }
    }

    @After fun cleanup() { names.forEach { context.deleteDatabase(it) } }

    private suspend fun edit(a: Phone, value: String, time: Long) =
        WorkspacePresentationPreferencesRepository(a.db, a.db.workspaceDao(), a.db.workspacePresentationPreferencesDao())
            .setDefaultViewMode(owner.id, value, time)

    private suspend fun freeze(a: Phone, from: Long?, through: Long): WifiDeliveryManifest =
        a.db.withTransaction {
            val file = temp.newFile()
            try {
                val image = a.db.workspacePresentationPreferencesDao().getAll().single().toTransportSnapshot()
                // Legal JSON whitespace spans multiple SQLite body chunks and must survive byte-for-byte.
                file.writeText(gson.toJson(image) + " ".repeat(140_003))
                val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
                val manifest = WifiDeliveryManifest(direction, UUID.randomUUID().toString(), from, through, digest)
                a.store.freeze(manifest, WifiJournalWindow(direction.senderGeneration, 0, through), file)
                manifest
            } finally { check(file.delete()) }
        }

    private suspend fun receive(b: Phone, manifest: WifiDeliveryManifest, body: File): WifiDeliveryReceipt =
        b.store.receive(manifest, body, temp.root) { verified ->
            val pref = verified.reader(Charsets.UTF_8).use { gson.fromJson(it, WorkspacePresentationPreferencesSnapshot::class.java) }
            b.db.mergeWorkspacePresentationPreferences(listOf(pref))
            // Counts promotions even when the domain freshness comparison ignores an identical winner.
            b.sql.execSQL("UPDATE test_promotions SET total = total + 1")
        }

    private suspend fun send(a: Phone, b: Phone, manifest: WifiDeliveryManifest) =
        a.store.withFrozenBody(manifest, temp.root) { body -> receive(b, manifest, body) }

    private fun count(phone: Phone, query: String): Long =
        phone.sql.query(query).use { rows -> check(rows.moveToFirst()); rows.getLong(0) }

    private suspend fun prepareDelta(a: Phone, b: Phone): WifiDeliveryManifest {
        for (phone in listOf(a, b)) {
            phone.store.install()
            phone.db.workspaceDao().upsert(listOf(owner))
        }
        a.store.register(direction, WifiDeliveryStore.Role.SEND)
        b.store.register(direction, WifiDeliveryStore.Role.RECEIVE)
        b.sql.execSQL("CREATE TABLE test_promotions(total INTEGER NOT NULL)")
        b.sql.execSQL("INSERT INTO test_promotions VALUES (0)")
        edit(a, "baseline", 1)
        val baseline = freeze(a, null, 1)
        assertTrue(a.store.acknowledge(send(a, b, baseline)))
        edit(a, "обмін", 2)
        val delta = freeze(a, 1, 2)
        edit(a, "later edit", 3)
        return delta
    }

    @Test fun committedReceiptSurvivesLostResponseAndConcurrentReplay() = runBlocking {
        restartScenario(interruptBeforeCommit = false)
    }

    @Test fun precommitInterruptionRollsBackChangesAndReceiptThenRetries() = runBlocking {
        restartScenario(interruptBeforeCommit = true)
    }

    private suspend fun restartScenario(interruptBeforeCommit: Boolean) {
        onBoth { a, b ->
            val delta = prepareDelta(a, b)
            if (interruptBeforeCommit) {
                b.sql.execSQL(
                    """CREATE TRIGGER interrupt_promotion AFTER UPDATE OF transferId ON wifi_delivery
                       WHEN NEW.role='RECEIVE' BEGIN SELECT RAISE(ABORT, 'interrupt before commit'); END""",
                )
                val error = runCatching { send(a, b, delta) }.exceptionOrNull()
                assertTrue(error.toString(), error?.message.orEmpty().contains("interrupt before commit"))
            } else {
                send(a, b, delta) // Lose the response after B commits.
            }
        }
        onBoth { a, b ->
            val sender = a.store.sender(direction)
            val pending = requireNotNull(sender.pending)
            assertEquals(1L, sender.acknowledgedThrough)
            assertEquals("later edit", a.db.workspacePresentationPreferencesDao().getRaw(owner.id)?.defaultViewModeName)
            val receiver = b.store.receiver(direction)
            val history = WifiJournalWindow(direction.senderGeneration, 0, 3)
            if (interruptBeforeCommit) {
                assertEquals(1L, receiver.appliedThrough)
                assertEquals("baseline", b.db.workspacePresentationPreferencesDao().getRaw(owner.id)?.defaultViewModeName)
                assertEquals(1L, count(b, "SELECT total FROM test_promotions"))
                assertEquals(WifiDeliveryAction.RESEND_FROZEN, sender.nextAction(history, receiver, true))
                b.sql.execSQL("DROP TRIGGER interrupt_promotion")
            } else {
                assertEquals(pending, receiver.lastReceipt?.manifest)
                assertEquals(2L, count(b, "SELECT total FROM test_promotions"))
                assertEquals(WifiDeliveryAction.CONFIRM_PENDING, sender.nextAction(history, receiver, false))
            }
            assertFalse(a.store.acknowledge(WifiDeliveryReceipt(pending.copy(sha256 = "0".repeat(64)))))
            val receipts = coroutineScope {
                val first = async { send(a, b, pending) }
                val second = async { send(a, b, pending) }
                listOf(first.await(), second.await())
            }
            assertEquals(listOf(WifiDeliveryReceipt(pending), WifiDeliveryReceipt(pending)), receipts)
            assertTrue(a.store.acknowledge(receipts.first()))
        }
        onBoth { a, b ->
            assertEquals(WifiDeliverySender(direction, acknowledgedThrough = 2), a.store.sender(direction))
            assertEquals(0L, count(a, "SELECT COUNT(*) FROM wifi_delivery_body"))
            assertEquals("обмін", b.db.workspacePresentationPreferencesDao().getRaw(owner.id)?.defaultViewModeName)
            assertEquals(2L, b.store.receiver(direction).appliedThrough)
            assertEquals(2L, count(b, "SELECT total FROM test_promotions"))
        }
    }

    @Test fun mismatchedFreezeAndCorruptReplayLeaveDurableStateIntact() = runBlocking {
        onBoth { a, b ->
            val delta = prepareDelta(a, b)
            a.store.withFrozenBody(delta, temp.root) { body ->
                b.db.withTransaction {
                    val nested = runCatching { receive(b, delta, body) }
                    assertEquals("Receipt publication requires an outermost Room transaction", nested.exceptionOrNull()?.message)
                }
            }
            val receipt = send(a, b, delta)
            val badBody = temp.newFile().apply { writeText("corrupt") }
            val replay = runCatching { receive(b, delta, badBody) }
            assertEquals("Received body digest mismatch", replay.exceptionOrNull()?.message)
            assertEquals(receipt, b.store.receiver(direction).lastReceipt)
            assertEquals(2L, count(b, "SELECT total FROM test_promotions"))
            assertTrue(a.store.acknowledge(receipt))
            val next = delta.copy(transferId = "third", fromExclusive = 2, throughInclusive = 3)
            val failed = runCatching {
                a.store.freeze(next, WifiJournalWindow(direction.senderGeneration, 0, 3), badBody)
            }
            assertEquals("Frozen body digest mismatch", failed.exceptionOrNull()?.message)
        }
        onBoth { a, _ ->
            assertEquals(WifiDeliverySender(direction, acknowledgedThrough = 2), a.store.sender(direction))
            assertEquals(0L, count(a, "SELECT COUNT(*) FROM wifi_delivery_body"))
        }
    }
}
