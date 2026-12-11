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
import io.mockk.mockk
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WifiDeliveryRestoreRoomTest {
    @get:Rule val temp = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val names = List(2) { "restore-sync-${UUID.randomUUID()}" }
    private val old = WifiDeliveryDirection("ab", "a0", "b0", 1, "old")
    private val first = WorkspaceEntity("first", "First", null, null, 1, 1, null, false, 1, "STANDALONE", null)
    private val second = first.copy(id = "second")
    private val restored = WorkspacePresentationPreferencesSnapshot(second.id, "RESTORED", false, true, 10, 10, 3)
    private val gson = Gson()

    private class Phone(val db: AppDatabase) {
        val journal = WorkspacePreferenceCapture(db.openHelper.writableDatabase)
        val store = WifiDeliveryStore(db, journal::generation)
        val repo = WorkspacePresentationPreferencesRepository(db, db.workspaceDao(), db.workspacePresentationPreferencesDao())
        suspend fun images() = db.workspacePresentationPreferencesDao().getAll().map { it.toTransportSnapshot() }
        fun chunks(): Int = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM wifi_delivery_body").use {
            check(it.moveToFirst())
            it.getInt(0)
        }
    }

    @After fun clean() { names.forEach { context.deleteDatabase(it) } }

    private suspend fun <T> onBoth(block: suspend (Phone, Phone) -> T): T {
        fun open(name: String) = Room.databaseBuilder(context, AppDatabase::class.java, name).allowMainThreadQueries().build()
        val a = open(names[0])
        try {
            val b = open(names[1])
            try { return block(Phone(a), Phone(b)) } finally { b.close() }
        } finally { a.close() }
    }

    private suspend fun restore(phone: Phone, fail: Boolean = false): Result<String> {
        val uri = writePreferenceBackup(temp.newFile(), listOf(first, second), listOf(restored))
        return preferenceRestoreService(context, phone.db, mockk(relaxed = true), fail).importFullBackupFromFile(uri)
    }

    private suspend fun freeze(a: Phone, direction: WifiDeliveryDirection): WifiDeliveryManifest = a.db.withTransaction {
        val from = a.store.sender(direction).acknowledgedThrough
        val history = a.journal.window()
        val rows = if (from == null) a.images() else a.journal.delta(history, from).map { it.image }
        val bytes = gson.toJson(rows).toByteArray(Charsets.UTF_8)
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val manifest = WifiDeliveryManifest(direction, UUID.randomUUID().toString(), from, history.head, digest)
        val file = temp.newFile().apply { writeBytes(bytes) }
        try { a.store.freeze(manifest, history, file) } finally { check(file.delete()) }
        manifest
    }

    private suspend fun deliver(a: Phone, b: Phone, m: WifiDeliveryManifest) =
        a.store.withFrozenBody(m, temp.root) { file ->
            b.store.receive(m, file, temp.root) { body ->
                val rows = body.reader().use { gson.fromJson(it, Array<WorkspacePresentationPreferencesSnapshot>::class.java) }
                b.db.mergeWorkspacePresentationPreferences(rows.toList())
            }
        }

    private suspend fun confirmRound(a: Phone, b: Phone, direction: WifiDeliveryDirection): WifiDeliveryManifest {
        val manifest = freeze(a, direction)
        assertTrue(a.store.acknowledge(deliver(a, b, manifest)))
        return manifest
    }

    /** A has a frozen delta and B has committed that delta. The ACK is in transit. */
    private suspend fun pending(): WifiDeliveryReceipt = onBoth { a, b ->
        for ((phone, generation) in listOf(a to old.senderGeneration, b to old.receiverGeneration)) {
            phone.store.install()
            phone.db.withTransaction {
                phone.journal.install(generation)
                phone.db.workspaceDao().upsert(listOf(first, second))
            }
        }
        a.store.register(old, WifiDeliveryStore.Role.SEND)
        b.store.register(old, WifiDeliveryStore.Role.RECEIVE)
        a.repo.setDefaultViewMode(first.id, "base", 1)
        confirmRound(a, b, old)
        a.repo.setDefaultViewMode(first.id, "from A", 2)
        deliver(a, b, freeze(a, old))
    }

    @Test fun restoredSenderDropsOldBytesAndIgnoresLateAcknowledgement() = runBlocking {
        val stale = pending()
        onBoth { a, _ -> restore(a).getOrThrow() }
        onBoth { a, b ->
            val generation = a.journal.generation()
            assertNotEquals(old.senderGeneration, generation)
            assertEquals(0, a.chunks())
            assertFalse(a.store.acknowledge(stale))
            assertTrue(runCatching { a.store.register(old, WifiDeliveryStore.Role.SEND) }.exceptionOrNull() is IllegalArgumentException)
            val next = old.copy(senderGeneration = generation, epoch = "after-a")
            a.store.register(next, WifiDeliveryStore.Role.SEND)
            b.store.register(next, WifiDeliveryStore.Role.RECEIVE, previous = old)
            val baseline = freeze(a, next)
            assertNull(baseline.fromExclusive)
            assertFalse(a.store.acknowledge(stale))
            assertEquals(baseline, a.store.sender(next).pending)
            assertTrue(a.store.acknowledge(deliver(a, b, baseline)))
            assertEquals(restored, b.images().single { it.workspaceId == second.id })
        }
    }

    @Test fun restoredReceiverRejectsReplayAndBidirectionalBaselineProtectsBothEdits() = runBlocking {
        val stale = pending()
        onBoth { _, b -> restore(b).getOrThrow() }
        onBoth { a, b ->
            val generation = b.journal.generation()
            assertNotEquals(old.receiverGeneration, generation)
            assertTrue(runCatching { deliver(a, b, stale.manifest) }.exceptionOrNull() is IllegalArgumentException)
            assertEquals(listOf(restored), b.images())
            assertTrue(runCatching { b.store.register(old, WifiDeliveryStore.Role.RECEIVE) }.exceptionOrNull() is IllegalArgumentException)

            val next = old.copy(receiverGeneration = generation, epoch = "after-b")
            b.store.register(next, WifiDeliveryStore.Role.RECEIVE)
            a.store.register(next, WifiDeliveryStore.Role.SEND, previous = old)
            assertEquals(0, a.chunks())
            assertTrue(runCatching {
                a.store.register(old.copy(epoch = "delayed-negotiation"), WifiDeliveryStore.Role.SEND, previous = old)
            }.exceptionOrNull() is IllegalArgumentException)
            assertFalse(a.store.acknowledge(stale))
            val baseline = confirmRound(a, b, next)
            assertNull(baseline.fromExclusive)
            a.store.register(next, WifiDeliveryStore.Role.SEND, previous = old)
            assertEquals(baseline.throughInclusive, a.store.sender(next).acknowledgedThrough)

            val reverse = next.copy(senderGeneration = generation, receiverGeneration = next.senderGeneration, epoch = "return")
            b.store.register(reverse, WifiDeliveryStore.Role.SEND)
            a.store.register(reverse, WifiDeliveryStore.Role.RECEIVE)
            assertNull(confirmRound(b, a, reverse).fromExclusive)
            assertEquals(a.images(), b.images())
            assertEquals("from A", a.images().single { it.workspaceId == first.id }.defaultViewModeName)
            assertEquals(restored, a.images().single { it.workspaceId == second.id })
            a.repo.setDefaultViewMode(first.id, "next delta", 20)
            assertEquals(baseline.throughInclusive, confirmRound(a, b, next).fromExclusive)
            assertEquals(a.images(), b.images())
        }
    }

    @Test fun failedRestoresOnEitherSidePreservePendingBytesAndReceipt() = runBlocking {
        val receipt = pending()
        val bytes = onBoth { a, b ->
            val frozen = a.store.withFrozenBody(receipt.manifest, temp.root) { it.readBytes() }
            for (phone in listOf(a, b)) {
                assertEquals("injected failure after generation rotation", restore(phone, fail = true).exceptionOrNull()?.message)
            }
            frozen
        }
        onBoth { a, b ->
            assertEquals(old.senderGeneration, a.journal.generation())
            assertEquals(old.receiverGeneration, b.journal.generation())
            assertEquals(receipt, b.store.receiver(old).lastReceipt)
            assertEquals(receipt.manifest, a.store.sender(old).pending)
            a.store.withFrozenBody(receipt.manifest, temp.root) { file ->
                assertArrayEquals(bytes, file.readBytes())
                val replay = b.store.receive(receipt.manifest, file, temp.root) { error("Replayed a committed change") }
                assertTrue(a.store.acknowledge(replay))
            }
            assertEquals(receipt.manifest.throughInclusive, a.store.sender(old).acknowledgedThrough)
            assertEquals(0, a.chunks())
        }
    }
}
