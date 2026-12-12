package com.romankozak.forwardappmobile.core.sync

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.romankozak.forwardappmobile.database.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.UUID

/** A file-backed test peer. Reopening its database retains the capture generation and delivery state. */
internal class WifiTestNode private constructor(val db: AppDatabase) : Closeable {
    val sql get() = db.openHelper.writableDatabase
    val store = WifiDeliveryStore(db) { WorkspacePreferenceCapture(sql).generation() }

    override fun close() = db.close()

    companion object {
        suspend fun open(context: Context, name: String, workspaceOwners: Boolean = false): WifiTestNode {
            val node = WifiTestNode(
                Room.databaseBuilder(context, AppDatabase::class.java, name)
                    .addCallback(if (workspaceOwners) com.romankozak.forwardappmobile.data.database.WORKSPACE_PREFERENCE_CAPTURE_FRESH_DATABASE_CALLBACK else object : RoomDatabase.Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) =
                            WorkspacePreferenceCapture(db).install(UUID.randomUUID().toString())
                    })
                    .allowMainThreadQueries()
                    .build(),
            )
            try {
                node.store.install()
                return node
            } catch (failure: Throwable) {
                node.close()
                throw failure
            }
        }
    }
}

/** Generate an ephemeral EC certificate for an actual JSSE handshake. */
internal fun wifiTestIdentity(directory: File, name: String): WifiPairIdentity {
    val path = File(directory, "$name.p12")
    val keytool = File(System.getProperty("java.home"), "bin/keytool")
    val process = ProcessBuilder(
        keytool.path, "-genkeypair", "-alias", name, "-keyalg", "EC",
        "-groupname", "secp256r1", "-dname", "CN=$name", "-storetype", "PKCS12",
        "-keystore", path.path, "-storepass", "fixture-only", "-validity", "30",
    ).redirectErrorStream(true).start()
    val output = process.inputStream.bufferedReader().use { it.readText() }
    check(process.waitFor() == 0) { output }
    val ks = KeyStore.getInstance("PKCS12")
    path.inputStream().use { ks.load(it, "fixture-only".toCharArray()) }
    return WifiPairIdentity(
        ks.getCertificate(name) as X509Certificate,
        ks.getKey(name, "fixture-only".toCharArray()) as PrivateKey,
    )
}

internal suspend fun <T> wifiLoopback(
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
