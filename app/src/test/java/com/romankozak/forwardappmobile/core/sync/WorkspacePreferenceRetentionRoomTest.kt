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
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WorkspacePreferenceRetentionRoomTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val names = mutableListOf<String>()
    private val opened = mutableListOf<AppDatabase>()
    private val owner = WorkspaceEntity("w", "Workspace", null, null, 1, 1, null, false, 1, "STANDALONE", null)
    private val sourceName = "preferences-${UUID.randomUUID()}"
    private val direction = WifiDeliveryDirection("a-b", "source", "b", PREFERENCE_COVERAGE, "first")

    private fun open(name: String = "preferences-${UUID.randomUUID()}"): AppDatabase {
        names.add(name)
        return Room.databaseBuilder(context, AppDatabase::class.java, name)
            .allowMainThreadQueries().build().also(opened::add)
    }

    @After fun close() {
        opened.forEach { it.close() }
        names.distinct().forEach { context.deleteDatabase(it) }
    }

    private suspend fun source(): AppDatabase = open(sourceName).also { db ->
        db.withTransaction {
            db.workspaceDao().upsert(listOf(owner))
            journal(db).install("source", maxEntries = 2, maxTextBytes = 10)
        }
    }

    private fun journal(db: AppDatabase) = WorkspacePreferenceCapture(db.openHelper.writableDatabase)

    private suspend fun write(db: AppDatabase, value: String, time: Long) {
        WorkspacePresentationPreferencesRepository(db, db.workspaceDao(), db.workspacePresentationPreferencesDao())
            .setDefaultViewMode(owner.id, value, time)
    }

    private class Peer(val db: AppDatabase, direction: WifiDeliveryDirection) {
        var sender = WifiDeliverySender(direction)
        var receiver = WifiDeliveryReceiver(direction)

        fun startNewEpoch() {
            val next = sender.direction.copy(epoch = UUID.randomUUID().toString())
            sender = WifiDeliverySender(next)
            receiver = WifiDeliveryReceiver(next)
        }
    }

    private data class Batch(val manifest: WifiDeliveryManifest, val rows: List<WorkspacePresentationPreferencesSnapshot>)

    // The fixture starts each peer with the same owner. Only preference revisions vary.
    private suspend fun freeze(db: AppDatabase, peer: Peer): Batch = db.withTransaction {
        val capture = journal(db)
        val history = capture.window()
        val from = peer.sender.acknowledgedThrough
        val rows = when (peer.sender.nextAction(history, peer.receiver, false)) {
            WifiDeliveryAction.FREEZE_BASELINE -> db.workspacePresentationPreferencesDao().getAll().map { it.toTransportSnapshot() }
            WifiDeliveryAction.FREEZE_DELTA -> capture.delta(history, requireNotNull(from)).map { it.image }
                .associateBy { it.workspaceId }.values.toList()
            else -> error("No new batch can be frozen")
        }
        val bytes = Gson().toJson(rows).toByteArray(Charsets.UTF_8)
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val manifest = WifiDeliveryManifest(peer.sender.direction, UUID.randomUUID().toString(), from, history.head, digest)
        peer.sender = peer.sender.freeze(manifest, history)
        Batch(manifest, rows)
    }

    private suspend fun receive(peer: Peer, batch: Batch) {
        peer.receiver = peer.db.withTransaction {
            val decision = peer.receiver.admit(batch.manifest) as WifiDeliveryAdmission.Apply
            peer.db.mergeWorkspacePresentationPreferences(batch.rows)
            decision.next
        }
    }

    private fun confirm(peer: Peer) {
        peer.sender = requireNotNull(peer.sender.acknowledge(requireNotNull(peer.receiver.lastReceipt)))
    }

    @Test fun preparationRollsBackStagedBytesAndRespectsRetentionAndDeletionBoundaries() = runBlocking {
        val db = source()
        val capture = journal(db)
        val store = WifiDeliveryStore(db, capture::generation)
        store.install()
        store.register(direction, WifiDeliveryStore.Role.SEND)
        val sql = db.openHelper.writableDatabase
        sql.execSQL(
            """CREATE TRIGGER reject_manifest BEFORE UPDATE OF transferId ON wifi_delivery
               BEGIN SELECT RAISE(ABORT, 'freeze interrupted'); END""",
        )
        val interrupted = runCatching { store.preparePreferences(direction, tmp.root) }
        assertTrue(interrupted.exceptionOrNull().toString(),
            interrupted.exceptionOrNull()?.message.orEmpty().contains("freeze interrupted"))
        assertNull(store.sender(direction).pending)
        assertEquals(0, sql.query("SELECT COUNT(*) FROM wifi_delivery_body").use { it.moveToFirst(); it.getInt(0) })
        sql.execSQL("DROP TRIGGER reject_manifest")

        val baseline = (store.preparePreferences(direction, tmp.root) as WifiPreferencePreparation.Ready).manifest
        assertEquals(0L, baseline.throughInclusive)
        store.withFrozenBody(baseline, tmp.root) { file -> assertEquals("[]", file.readText()) }
        for (i in 1..3) write(db, "v$i", i.toLong())
        assertEquals(baseline, (store.preparePreferences(direction, tmp.root) as WifiPreferencePreparation.Ready).manifest)
        assertTrue(store.acknowledge(WifiDeliveryReceipt(baseline)))
        assertEquals(WifiPreferencePreparation.RebaselineRequired, store.preparePreferences(direction, tmp.root))
        assertNull(store.sender(direction).pending)

        val fresh = direction.copy(epoch = "rebased")
        store.register(fresh, WifiDeliveryStore.Role.SEND, previous = direction)
        val replacement = (store.preparePreferences(fresh, tmp.root) as WifiPreferencePreparation.Ready).manifest
        assertNull(replacement.fromExclusive)
        assertEquals(3L, replacement.throughInclusive)
        assertTrue(store.acknowledge(WifiDeliveryReceipt(replacement)))
        db.withTransaction { sql.execSQL("DELETE FROM workspace_presentation_preferences") }
        assertEquals(WifiPreferencePreparation.DeletionEvidenceRequired, store.preparePreferences(fresh, tmp.root))
        assertNull(store.sender(fresh).pending)
        assertEquals(3L, store.sender(fresh).acknowledgedThrough)
    }

    @Test fun offlinePeerRebaselinesAndOtherPeerKeepsItsEpoch() = runBlocking {
        val db = source()
        val online = Peer(open(), direction)
        val offline = Peer(open(), direction.copy(bindingId = "a-c", receiverGeneration = "c"))
        for (peer in listOf(online, offline)) peer.db.workspaceDao().upsert(listOf(owner))
        write(db, "one", 1)
        for (peer in listOf(online, offline)) {
            receive(peer, freeze(db, peer))
            confirm(peer)
        }
        val oldReceipt = requireNotNull(offline.receiver.lastReceipt)
        val localOnly = owner.copy(id = "local")
        offline.db.workspaceDao().upsert(listOf(localOnly))
        val preferences = WorkspacePresentationPreferencesRepository(offline.db, offline.db.workspaceDao(), offline.db.workspacePresentationPreferencesDao())
        preferences.setShowCheckboxes(localOnly.id, true, 1)
        for (i in 2..5) {
            write(db, "v$i", i.toLong())
            receive(online, freeze(db, online))
            confirm(online)
        }
        val history = journal(db).window()
        assertEquals(3L, history.floor)
        assertEquals(5L, history.head)
        assertEquals(WifiDeliveryAction.CAUGHT_UP, online.sender.nextAction(history, online.receiver, false))
        assertEquals(WifiDeliveryAction.NEGOTIATE_NEW_EPOCH, offline.sender.nextAction(history, offline.receiver, false))
        db.withTransaction { assertThrows(IllegalArgumentException::class.java) { journal(db).delta(history, 1) } }
        offline.startNewEpoch()
        val baseline = freeze(db, offline)
        assertNull(baseline.manifest.fromExclusive)
        assertNull(offline.sender.acknowledge(oldReceipt))
        assertTrue(offline.receiver.admit(oldReceipt.manifest) is WifiDeliveryAdmission.Reject)
        receive(offline, baseline)
        confirm(offline)
        assertEquals("v5", offline.db.workspacePresentationPreferencesDao().getRaw(owner.id)?.defaultViewModeName)
        assertTrue(requireNotNull(offline.db.workspacePresentationPreferencesDao().getRaw(localOnly.id)).showCheckboxes)
        write(db, "six", 6)
        val delta = freeze(db, offline)
        assertEquals(5L, delta.manifest.fromExclusive)
        receive(offline, delta)
        confirm(offline)
        assertEquals(direction, online.sender.direction)
        assertEquals("six", offline.db.workspacePresentationPreferencesDao().getRaw(owner.id)?.defaultViewModeName)
    }

    @Test fun lostAckAndFrozenFileCanBeRecoveredAfterEviction() = runBlocking {
        val db = source()
        val peer = Peer(open(), direction)
        peer.db.workspaceDao().upsert(listOf(owner))
        write(db, "old", 1)
        val batch = freeze(db, peer)
        for (i in 2..5) write(db, "v$i", i.toLong())
        val history = journal(db).window()
        assertEquals(WifiDeliveryAction.NEGOTIATE_NEW_EPOCH, peer.sender.nextAction(history, peer.receiver, false))
        assertEquals(WifiDeliveryAction.RESEND_FROZEN, peer.sender.nextAction(history, peer.receiver, true))
        receive(peer, batch)
        assertEquals(WifiDeliveryAction.CONFIRM_PENDING, peer.sender.nextAction(history, peer.receiver, false))
        confirm(peer)
        assertEquals(WifiDeliveryAction.NEGOTIATE_NEW_EPOCH, peer.sender.nextAction(history, peer.receiver, false))
    }

    @Test fun oversizedUtf8ImageEvictsHistoryAtomicallyAndSurvivesReopen() = runBlocking {
        val db = source()
        write(db, "123456789", 1) // nine bytes plus the one-byte Workspace ID
        val before = journal(db).window()
        assertEquals(0L, before.floor)
        val tooLarge = "ї".repeat(5)
        val failure = runCatching {
            db.withTransaction {
                write(db, tooLarge, 2)
                check(journal(db).entries().isEmpty())
                error("rollback eviction")
            }
        }
        assertEquals("rollback eviction", failure.exceptionOrNull()?.message)
        assertEquals(before, journal(db).window())
        assertEquals(1, journal(db).entries().size)
        write(db, tooLarge, 3)
        opened.remove(db)
        db.close()
        val reopened = open(sourceName)
        val capture = journal(reopened)
        assertEquals(2L, capture.window().head)
        assertEquals(2L, capture.window().floor)
        assertTrue(capture.entries().isEmpty())
        assertEquals(tooLarge, reopened.workspacePresentationPreferencesDao().getRaw(owner.id)?.defaultViewModeName)
        write(reopened, "small", 4)
        reopened.withTransaction { assertEquals(3L, capture.delta(capture.window(), 2).single().sequence) }
    }

    @Test fun evictionCannotTurnUnprovenPhysicalDeletionIntoAnEmptySuccessfulBaseline() = runBlocking {
        val db = source()
        write(db, "old", 1)
        db.withTransaction { db.openHelper.writableDatabase.execSQL("DELETE FROM workspaces WHERE id = 'w'") }
        db.workspaceDao().upsert(listOf(owner.copy(id = "other")))
        val repo = WorkspacePresentationPreferencesRepository(db, db.workspaceDao(), db.workspacePresentationPreferencesDao())
        repeat(3) { repo.setShowCheckboxes("other", true, 3L + it) }
        val capture = journal(db)
        assertTrue(capture.entries().none { it.removed })
        val history = capture.window()
        assertEquals(2L, history.lastUnprovenRemoval)
        val sender = WifiDeliverySender(direction)
        assertEquals(WifiDeliveryAction.REQUIRE_DELETION_EVIDENCE, sender.nextAction(history, WifiDeliveryReceiver(direction), false))
        val unsafe = WifiDeliveryManifest(direction, "empty", null, history.head, "0".repeat(64))
        assertThrows(IllegalArgumentException::class.java) { sender.freeze(unsafe, history) }
        Unit
    }
}
