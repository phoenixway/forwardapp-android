package com.romankozak.forwardappmobile.core.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.sync.WifiDeliveryDirection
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

    private class Node(val db: AppDatabase, val generation: String) {
        val store = WifiDeliveryStore(db) { generation }
        val sql get() = db.openHelper.writableDatabase
    }

    private suspend fun nodes(block: suspend (Node, Node) -> Unit) {
        fun open(i: Int) = Node(Room.databaseBuilder(context, AppDatabase::class.java, names[i])
            .allowMainThreadQueries().build(), "gen-$i")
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
    ): Pair<Result<WifiDeliveryDirection>, Result<WifiDeliveryDirection>> = withContext(Dispatchers.IO) {
        val loopback = InetAddress.getLoopbackAddress()
        ServerSocket(0, 1, loopback).use { listener ->
            listener.soTimeout = 15000
            coroutineScope {
                val accepted = async(Dispatchers.IO) { runCatching { receiver.respond(listener.accept()) } }
                val offered = runCatching { sender.initiate(Socket(loopback, listener.localPort), reset) }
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
            assertNull(left.store.negotiationState(client.bindingId, WifiDeliveryStore.Role.SEND).active)
            assertNull(right.store.negotiationState(server.bindingId, WifiDeliveryStore.Role.RECEIVE).active)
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
