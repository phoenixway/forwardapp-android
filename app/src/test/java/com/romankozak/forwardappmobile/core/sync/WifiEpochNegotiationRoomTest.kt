package com.romankozak.forwardappmobile.core.sync

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.google.gson.Gson
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSnapshot
import com.romankozak.forwardappmobile.data.workspace.WorkspacePresentationPreferencesRepository
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.sync.WifiDeliveryDirection
import com.romankozak.forwardappmobile.sync.WifiDeliveryManifest
import com.romankozak.forwardappmobile.sync.WifiDeliveryReceipt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class WifiEpochNegotiationRoomTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val names = List(2) { "epoch-${UUID.randomUUID()}" }
    private val a by lazy { identity("a") }
    private val b by lazy { identity("b") }

    // Ephemeral X.509 identities for real JSSE handshakes. No committed key material.
    private fun identity(name: String): WifiPairIdentity {
        val path = File(tmp.root, "$name.p12")
        val keytool = File(System.getProperty("java.home"), "bin/keytool")
        val process = ProcessBuilder(keytool.path, "-genkeypair", "-alias", name, "-keyalg", "EC",
            "-groupname", "secp256r1", "-dname", "CN=$name", "-storetype", "PKCS12", "-keystore",
            path.path, "-storepass", "fixture-only", "-validity", "30").redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        check(process.waitFor() == 0) { output }
        val ks = KeyStore.getInstance("PKCS12")
        path.inputStream().use { ks.load(it, "fixture-only".toCharArray()) }
        return WifiPairIdentity(ks.getCertificate(name) as X509Certificate, ks.getKey(name, "fixture-only".toCharArray()) as PrivateKey)
    }

    private class Node(val db: AppDatabase) {
        val sql get() = db.openHelper.writableDatabase
        val store = WifiDeliveryStore(db) { WorkspacePreferenceCapture(sql).generation() }
    }

    private suspend fun nodes(block: suspend (Node, Node) -> Unit) {
        fun open(i: Int) = Node(Room.databaseBuilder(context, AppDatabase::class.java, names[i])
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) =
                    WorkspacePreferenceCapture(db).install(UUID.randomUUID().toString())
            }).allowMainThreadQueries().build())
        val left = open(0)
        try {
            val right = open(1)
            try {
                left.store.install()
                right.store.install()
                block(left, right)
            } finally { right.db.close() }
        } finally { left.db.close() }
    }

    @After fun clean() { names.forEach { context.deleteDatabase(it) } }

    private suspend fun exchange(
        sender: WifiEpochNegotiation, receiver: WifiEpochNegotiation, reset: String? = null,
    ): Pair<Result<WifiDeliveryDirection>, Result<WifiDeliveryDirection>> =
        connected({ sender.initiate(it, reset) }, receiver::respond)

    private suspend fun <T> connected(
        initiate: suspend (Socket) -> T,
        respond: suspend (Socket) -> T,
    ): Pair<Result<T>, Result<T>> = withContext(Dispatchers.IO) {
        val loopback = InetAddress.getLoopbackAddress()
        ServerSocket(0, 1, loopback).use { listener ->
            listener.soTimeout = 15000
            coroutineScope {
                val accepted = async(Dispatchers.IO) { runCatching { respond(listener.accept()) } }
                val offered = runCatching { initiate(Socket(loopback, listener.localPort)) }
                offered to accepted.await()
            }
        }
    }

    @Test fun partialEpochInstallationRecoversAfterReopenAndKeepsReceiverProgress() = runBlocking {
        val clientPair = a.confirm(b.certificate)
        val serverPair = b.confirm(a.certificate)
        assertEquals(clientPair.bindingId, serverPair.bindingId)
        lateinit var initial: WifiDeliveryDirection
        lateinit var half: WifiDeliveryDirection
        nodes { left, right ->
            val sender = WifiEpochNegotiation(left.store, clientPair)
            val receiver = WifiEpochNegotiation(right.store, serverPair)
            val first = exchange(sender, receiver)
            initial = first.first.getOrThrow()
            assertEquals(initial, first.second.getOrThrow())
            left.sql.execSQL("CREATE TRIGGER stop_epoch BEFORE INSERT ON wifi_delivery BEGIN SELECT RAISE(ABORT,'sender interrupted'); END")
            val failed = exchange(sender, receiver, initial.epoch)
            assertTrue(failed.first.exceptionOrNull().toString(), failed.first.exceptionOrNull()?.message.orEmpty().contains("sender interrupted"))
            half = failed.second.getOrThrow()
            assertNotEquals(initial.epoch, half.epoch)
            assertEquals(initial, left.store.negotiationState(clientPair.bindingId, WifiDeliveryStore.Role.SEND).active)
        }
        nodes { left, right ->
            left.sql.execSQL("DROP TRIGGER stop_epoch")
            right.sql.execSQL("CREATE TRIGGER forbid_reinstall BEFORE INSERT ON wifi_delivery BEGIN SELECT RAISE(ABORT,'receiver reset'); END")
            val recovered = exchange(WifiEpochNegotiation(left.store, clientPair), WifiEpochNegotiation(right.store, serverPair))
            assertEquals(half, recovered.first.getOrThrow())
            assertEquals(half, recovered.second.getOrThrow())
            assertEquals(half, left.store.sender(half).direction)
        }
    }

    @Test fun unconfirmedPeerAndIncompatibleCapabilitiesCannotInstallAnEpoch() = runBlocking {
        val client = a.confirm(b.certificate)
        val server = b.confirm(a.certificate)
        val rogue = identity("c").confirm(b.certificate)
        nodes { left, right ->
            val wrong = exchange(WifiEpochNegotiation(left.store, rogue), WifiEpochNegotiation(right.store, server))
            assertTrue(wrong.first.isFailure && wrong.second.isFailure)
            val missing = exchange(WifiEpochNegotiation(left.store, client, capabilities = 2), WifiEpochNegotiation(right.store, server))
            assertTrue(missing.first.isFailure && missing.second.isFailure)
            val mixed = connected({ raw ->
                WifiEpochNegotiation(left.store, client).exchangePreferences(raw, tmp.root)
                Unit
            }, { raw ->
                WifiEpochNegotiation(right.store, server).receivePending(raw, tmp.root) { error("Unexpected body") }
                Unit
            })
            assertTrue(mixed.first.isFailure && mixed.second.isFailure)
            assertNull(left.store.negotiationState(client.bindingId, WifiDeliveryStore.Role.SEND).active)
            assertNull(right.store.negotiationState(server.bindingId, WifiDeliveryStore.Role.RECEIVE).active)
        }
    }

    private val owner = WorkspaceEntity("workspace", "W", null, null, 1, 1, null, false, 1, "STANDALONE", null)
    private val gson = Gson()

    private suspend fun Node.edit(value: String, time: Long, workspaceId: String = owner.id) {
        WorkspacePresentationPreferencesRepository(db, db.workspaceDao(), db.workspacePresentationPreferencesDao())
            .setDefaultViewMode(workspaceId, value, time)
    }

    private suspend fun Node.prepare(direction: WifiDeliveryDirection): WifiDeliveryManifest =
        (store.preparePreferences(direction, tmp.root) as WifiPreferencePreparation.Ready).manifest

    private fun preferenceRows(file: File) = file.bufferedReader().use {
        gson.fromJson(it, Array<WorkspacePresentationPreferencesSnapshot>::class.java).toList()
    }

    private suspend fun Node.applyPreferences(file: File) = db.mergeWorkspacePresentationPreferences(preferenceRows(file))

    @Test fun lostDeliveryReplyReplaysCommittedPreferenceAfterReopen() = runBlocking {
        val clientPair = a.confirm(b.certificate)
        val serverPair = b.confirm(a.certificate)
        lateinit var delta: WifiDeliveryManifest
        nodes { left, right ->
            val sender = WifiEpochNegotiation(left.store, clientPair)
            val receiver = WifiEpochNegotiation(right.store, serverPair)
            val handshake = exchange(sender, receiver)
            val direction = handshake.first.getOrThrow()
            assertEquals(direction, handshake.second.getOrThrow())
            val unchanged = owner.copy(id = "another-workspace")
            listOf(left, right).forEach { it.db.workspaceDao().upsert(listOf(owner, unchanged)) }
            // The baseline spans multiple transport buffers and persisted body chunks.
            left.edit("x".repeat(135_001), 1, unchanged.id)
            left.edit("baseline", 1)
            val baseline = left.prepare(direction)
            assertNull(baseline.fromExclusive)
            assertEquals(2L, baseline.throughInclusive)
            left.store.withFrozenBody(baseline, tmp.root) { body ->
                assertEquals(listOf(unchanged.id, owner.id), preferenceRows(body).map { it.workspaceId })
            }
            val delivered = connected({ sender.sendPending(it, tmp.root) }, { raw ->
                receiver.receivePending(raw, tmp.root) { right.applyPreferences(it) }
            })
            assertEquals(WifiDeliveryReceipt(baseline), delivered.second.getOrThrow())
            assertEquals(delivered.second.getOrThrow(), delivered.first.getOrThrow())

            left.edit("intermediate", 2)
            left.edit("оновлено", 3)
            delta = left.prepare(direction)
            assertEquals(2L, delta.fromExclusive)
            assertEquals(4L, delta.throughInclusive)
            left.store.withFrozenBody(delta, tmp.root) { body ->
                val image = preferenceRows(body).single()
                assertEquals(owner.id, image.workspaceId)
                assertEquals("оновлено", image.defaultViewModeName)
            }
            left.edit("later edit", 4)
            assertEquals(delta, left.prepare(direction))
            val lost = connected({ sender.sendPending(it, tmp.root) }, { raw ->
                receiver.respondForDelivery(raw) { active, input, _ ->
                    // End the authenticated connection after the real Room commit, before writing its receipt.
                    WifiDeliveryFrames.receive(input, active, right.store, tmp.root) { right.applyPreferences(it) }
                }
            })
            assertEquals(WifiDeliveryReceipt(delta), lost.second.getOrThrow())
            assertTrue(lost.first.isFailure)
        }
        nodes { left, right ->
            val sender = WifiEpochNegotiation(left.store, clientPair)
            val receiver = WifiEpochNegotiation(right.store, serverPair)
            val pending = left.store.sender(delta.direction)
            assertEquals(delta, pending.pending)
            assertEquals(delta, left.prepare(delta.direction))
            assertEquals(2L, pending.acknowledgedThrough)
            val committed = right.store.receiver(delta.direction).lastReceipt
            assertEquals(WifiDeliveryReceipt(delta), committed)
            assertEquals("оновлено", right.db.workspacePresentationPreferencesDao().getRaw(owner.id)?.defaultViewModeName)
            assertEquals("later edit", left.db.workspacePresentationPreferencesDao().getRaw(owner.id)?.defaultViewModeName)

            // Even a confirmed peer cannot clear pending bytes by acknowledging a different transfer.
            val wrongReply = connected({ sender.sendPending(it, tmp.root) }, { raw ->
                receiver.respondForDelivery(raw) { active, input, output ->
                    val receipt = WifiDeliveryFrames.receive(input, active, right.store, tmp.root) { error("Duplicate promotion") }
                    WifiDeliveryFrames.writeReceipt(output, WifiDeliveryReceipt(receipt.manifest.copy(transferId = "another")))
                    receipt
                }
            })
            assertEquals(committed, wrongReply.second.getOrThrow())
            assertTrue(wrongReply.first.isFailure)
            assertEquals(pending, left.store.sender(delta.direction))

            val retry = connected({ sender.sendPending(it, tmp.root) }, { raw ->
                receiver.receivePending(raw, tmp.root) { error("Duplicate promotion") }
            })
            assertEquals(committed, retry.second.getOrThrow())
            assertEquals(committed, retry.first.getOrThrow())
            assertEquals(4L, left.store.sender(delta.direction).acknowledgedThrough)
            assertNull(left.store.sender(delta.direction).pending)

            val next = left.prepare(delta.direction)
            assertEquals(4L, next.fromExclusive)
            assertEquals(5L, next.throughInclusive)
            assertNotEquals(delta.transferId, next.transferId)
            val latest = connected({ sender.sendPending(it, tmp.root) }, { raw ->
                receiver.receivePending(raw, tmp.root) { right.applyPreferences(it) }
            })
            assertEquals(WifiDeliveryReceipt(next), latest.first.getOrThrow())
            assertEquals(latest.first.getOrThrow(), latest.second.getOrThrow())
            assertEquals("later edit", right.db.workspacePresentationPreferencesDao().getRaw(owner.id)?.defaultViewModeName)
            assertEquals(WifiPreferencePreparation.NoChanges, left.store.preparePreferences(delta.direction, tmp.root))
        }
    }

    @Test fun checkpointRecoversLostReplyWithoutBodyThenDeliversLaterEditAndConfirmsIdle() = runBlocking {
        val clientPair = a.confirm(b.certificate)
        val serverPair = b.confirm(a.certificate)
        lateinit var committed: WifiDeliveryReceipt
        nodes { left, right ->
            val sender = WifiEpochNegotiation(left.store, clientPair)
            val receiver = WifiEpochNegotiation(right.store, serverPair)
            listOf(left, right).forEach { it.db.workspaceDao().upsert(listOf(owner)) }
            left.edit("first", 1)
            val direction = exchange(sender, receiver).first.getOrThrow()
            val pending = left.prepare(direction)
            val lost = connected({ sender.sendPending(it, tmp.root) }, { raw ->
                receiver.respondForDelivery(raw) { active, input, _ ->
                    WifiDeliveryFrames.receive(input, active, right.store, tmp.root) { right.applyPreferences(it) }
                }
            })
            committed = lost.second.getOrThrow()
            assertEquals(WifiDeliveryReceipt(pending), committed)
            assertTrue(lost.first.isFailure)
            left.edit("second", 2)
        }
        nodes { left, right ->
            val sender = WifiEpochNegotiation(left.store, clientPair)
            val receiver = WifiEpochNegotiation(right.store, serverPair)
            val manifest = committed.manifest
            val pending = left.store.sender(manifest.direction)
            assertEquals(manifest, pending.pending)
            val noSpool = tmp.newFile()
            suspend fun round(directory: File, apply: suspend (File) -> Unit) = connected(
                { sender.exchangePreferences(it, directory) },
                { receiver.acceptPreferences(it, directory, apply) },
            )

            // The confirmed peer claims the correct ID and sequence with a different digest.
            right.sql.execSQL("UPDATE wifi_delivery SET digest=? WHERE role='RECEIVE'", arrayOf("0".repeat(64)))
            val conflict = round(tmp.root) { error("Unexpected promotion") }
            assertEquals("Conflicting committed delivery receipt", conflict.first.exceptionOrNull()?.message)
            assertEquals(pending, left.store.sender(manifest.direction))
            right.sql.execSQL("UPDATE wifi_delivery SET digest=? WHERE role='RECEIVE'", arrayOf(manifest.sha256))

            // Both the persisted body and the spool directory are unavailable.
            left.sql.execSQL("DELETE FROM wifi_delivery_body")
            val unconfirmed = connected({ raw ->
                sender.exchangePreferences(raw, noSpool)
                Unit
            }, { raw ->
                receiver.respondForCheckpoint(raw) { direction, input, output ->
                    WifiCheckpointFrames.writeCheckpoint(output, right.store.receiver(direction))
                    assertEquals(WifiCheckpointCommand.RECOVERED, WifiCheckpointFrames.readCommand(input))
                    // Close here, before the receiver confirms its offered checkpoint is still current.
                }
            })
            unconfirmed.second.getOrThrow()
            assertTrue(unconfirmed.first.isFailure)
            assertEquals(pending, left.store.sender(manifest.direction))

            val recovered = round(noSpool) { error("Repeated promotion") }
            assertEquals(WifiPreferenceRound.Recovered(committed), recovered.first.getOrThrow())
            assertEquals(recovered.first.getOrThrow(), recovered.second.getOrThrow())
            assertNull(left.store.sender(manifest.direction).pending)
            assertEquals(manifest.throughInclusive, left.store.sender(manifest.direction).acknowledgedThrough)
            assertEquals("first", right.db.workspacePresentationPreferencesDao().getRaw(owner.id)?.defaultViewModeName)

            val delivered = round(tmp.root) { right.applyPreferences(it) }
            val next = delivered.first.getOrThrow() as WifiPreferenceRound.Delivered
            assertEquals(next, delivered.second.getOrThrow())
            assertEquals(manifest.throughInclusive, next.receipt.manifest.fromExclusive)
            assertEquals(2L, next.receipt.manifest.throughInclusive)
            assertEquals("second", right.db.workspacePresentationPreferencesDao().getRaw(owner.id)?.defaultViewModeName)

            val idle = round(noSpool) { error("Idle exchange attempted promotion") }
            assertEquals(WifiPreferenceRound.Idle, idle.first.getOrThrow())
            assertEquals(WifiPreferenceRound.Idle, idle.second.getOrThrow())

            // The sender's cut alone cannot prove an idle round when the peer lost its cursor.
            right.sql.execSQL("UPDATE wifi_delivery SET transferId=NULL WHERE role='RECEIVE'")
            val mismatch = round(noSpool) { error("Unexpected baseline promotion") }
            assertEquals(WifiPreferenceRound.RebaselineRequired, mismatch.first.getOrThrow())
            assertEquals(WifiPreferenceRound.RebaselineRequired, mismatch.second.getOrThrow())
            assertEquals(2L, left.store.sender(manifest.direction).acknowledgedThrough)
            assertNull(left.store.sender(manifest.direction).pending)
        }
    }

    @Test fun onlyPeersWithoutAPairingUseLegacyExchange() = runBlocking {
        nodes { left, _ ->
            var fullRounds = 0
            suspend fun route(alias: String?) = negotiateWifiOrRunLegacy(alias, left.store,
                { error("missing pairing key") }, { error("unexpected connection") }, { fullRounds++ })
            assertNull(route(null))
            assertEquals("missing pairing key", runCatching { route("confirmed") }.exceptionOrNull()?.message)
            assertEquals(1, fullRounds)
        }
    }
}
