package com.romankozak.forwardappmobile.features.sync

import com.google.common.truth.Truth.assertThat
import com.romankozak.forwardappmobile.shared.contracts.sync.WIFI_PEER_KEY_HEADER
import com.romankozak.forwardappmobile.sync.SyncLogicHelper
import com.romankozak.forwardappmobile.sync.SyncWifiService
import com.romankozak.forwardappmobile.sync.receiveWifiSnapshot
import com.romankozak.forwardappmobile.sync.withWifiSnapshotSpool
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.respond
import io.ktor.server.response.respondFile
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.ServerSocket

@RunWith(RobolectricTestRunner::class)
class WifiSnapshotHttpTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun `original HTTP routes stream spool files with JSON headers in both directions`() = runBlocking {
        val payload = """{"snapshotBundle":{"snapshotVersion":2},"padding":"${"x".repeat(200_000)}"}"""
        val port = ServerSocket(0).use { it.localPort }
        val serverDir = temporary.newFolder("server")
        val clientDir = temporary.newFolder("client")
        val server = embeddedServer(CIO, host = "127.0.0.1", port = port) {
            routing {
                get("/export") {
                    assertThat(call.request.headers[WIFI_PEER_KEY_HEADER]).isEqualTo("test-key")
                    withWifiSnapshotSpool(serverDir) { file ->
                        file.writeText(payload)
                        call.respondFile(file)
                    }
                }
                post("/import") {
                    assertThat(call.request.headers[WIFI_PEER_KEY_HEADER]).isEqualTo("test-key")
                    assertThat(call.request.headers[HttpHeaders.ContentType]).contains(ContentType.Application.Json.toString())
                    withWifiSnapshotSpool(serverDir) { file ->
                        val length = requireNotNull(call.request.headers[HttpHeaders.ContentLength]).toLong()
                        call.receiveChannel().receiveWifiSnapshot(file, length)
                        assertThat(file.readText()).isEqualTo(payload)
                    }
                    call.respond(HttpStatusCode.OK)
                }
            }
        }.start(wait = false)
        try {
            val transport = SyncWifiService(mockk(), mockk(), SyncLogicHelper(), mockk())
            withTimeout(15_000) {
                withWifiSnapshotSpool(clientDir) { file ->
                    transport.fetchFullWifiBackupToFile("127.0.0.1:$port", "test-key", file).getOrThrow()
                    assertThat(file.readText()).isEqualTo(payload)
                    transport.pushFullBackupToWifi("127.0.0.1:$port", "test-key", file).getOrThrow()
                }
            }
            assertThat(serverDir.listFiles().orEmpty().toList()).isEmpty()
            assertThat(clientDir.listFiles().orEmpty().toList()).isEmpty()
        } finally {
            server.stop(0, 1000)
        }
    }
}
