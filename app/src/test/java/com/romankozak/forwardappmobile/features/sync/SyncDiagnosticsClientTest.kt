package com.romankozak.forwardappmobile.features.sync

import com.google.common.truth.Truth.assertThat
import com.romankozak.forwardappmobile.data.repository.WifiAutoSyncPeer
import com.romankozak.forwardappmobile.shared.contracts.sync.WIFI_PEER_KEY_HEADER
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.ByteChannel
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test

class SyncDiagnosticsClientTest {
    private val peer = WifiAutoSyncPeer("peer", "Phone B", "192.168.1.20:8080", "secret-key")

    @Test fun `fetch authenticates and returns diagnostics without starting sync`() = runBlocking {
        val dump = SyncDiagnosticsDump(1, "1", "15", "Phone B", emptyList())
        val client = HttpClient(MockEngine { request ->
            assertThat(request.url.toString()).isEqualTo("http://192.168.1.20:8080/diagnostics/sync")
            assertThat(request.headers[WIFI_PEER_KEY_HEADER]).isEqualTo("secret-key")
            respond(encodeSyncDiagnostics(dump))
        })
        try { assertThat(fetchSyncDiagnostics(client, peer)).isEqualTo(dump) } finally { client.close() }
    }

    @Test fun `old peer and invalid key are explained without returning error body`() = runBlocking {
        for ((status, message) in listOf(HttpStatusCode.NotFound to "Оновіть", HttpStatusCode.Unauthorized to "ключ")) {
            val client = HttpClient(MockEngine { respond("private-error-body", status) })
            try {
                val error = runCatching { fetchSyncDiagnostics(client, peer) }.exceptionOrNull()
                assertThat(error?.message).contains(message)
                assertThat(error?.message).doesNotContain("private-error-body")
            } finally { client.close() }
        }
    }

    @Test fun `oversized response is rejected`() = runBlocking {
        val client = HttpClient(MockEngine { respond("x".repeat(MAX_SYNC_DIAGNOSTICS_BYTES.toInt() + 1)) })
        try {
            assertThat(runCatching { fetchSyncDiagnostics(client, peer) }.exceptionOrNull()?.message).contains("завеликий")
        } finally { client.close() }
    }

    @Test fun `peer URL cannot introduce credentials paths or query parameters`() {
        for (address in listOf("user:secret@192.168.1.2:8080", "192.168.1.2:8080/export", "192.168.1.2:8080?key=secret")) {
            assertThat(runCatching { syncDiagnosticsUrl(address) }.isFailure).isTrue()
        }
    }

    @Test fun `oversized streaming body is rejected without waiting for EOF`() = runBlocking {
        val body = ByteChannel(autoFlush = true)
        val writer = launch {
            runCatching {
                val bytes = ByteArray(MAX_SYNC_DIAGNOSTICS_BYTES.toInt() + 1)
                body.writeFully(bytes, 0, bytes.size)
                awaitCancellation() // Peer keeps the response open after exceeding the limit.
            }
        }
        val client = HttpClient(MockEngine { respond(body) })
        try {
            val error = withTimeout(5_000) { runCatching { fetchSyncDiagnostics(client, peer) }.exceptionOrNull() }
            assertThat(error?.message).contains("завеликий")
        } finally {
            body.cancel(null)
            writer.cancelAndJoin()
            client.close()
        }
    }
}
