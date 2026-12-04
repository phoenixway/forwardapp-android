package com.romankozak.forwardappmobile.features.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.romankozak.forwardappmobile.data.repository.SettingsRepository
import com.romankozak.forwardappmobile.shared.contracts.sync.WIFI_PEER_KEY_HEADER
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SyncDiagnosticsServerTest {
    @Test fun `route rejects missing and wrong key before reading journal`() = testApplication {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = mockk<SettingsRepository>()
        every { settings.wifiSyncServerKeyFlow } returns flowOf("local-secret")
        val journal = mockk<WifiSyncEventJournal>()
        application { routing { syncDiagnosticsRoute(context, journal, settings) } }

        assertThat(client.get(SYNC_DIAGNOSTICS_PATH).status).isEqualTo(HttpStatusCode.Unauthorized)
        assertThat(client.get(SYNC_DIAGNOSTICS_PATH) {
            headers.append(WIFI_PEER_KEY_HEADER, "wrong")
        }.status).isEqualTo(HttpStatusCode.Unauthorized)
        verify(exactly = 0) { journal.eventsFlow }
    }

    @Test fun `authenticated route returns local report with metadata and no pairing key`() = testApplication {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = mockk<SettingsRepository>()
        every { settings.wifiSyncServerKeyFlow } returns flowOf("local-secret")
        val journal = mockk<WifiSyncEventJournal>()
        every { journal.eventsFlow } returns flowOf(listOf(
            WifiSyncEvent("id", 1, peerName = "Phone B", address = "192.168.1.2", mode = "Вручну", stage = "Злиття даних"),
        ))
        application { routing { syncDiagnosticsRoute(context, journal, settings) } }

        val response = client.get(SYNC_DIAGNOSTICS_PATH) { headers.append(WIFI_PEER_KEY_HEADER, "local-secret") }
        val json = response.bodyAsText()
        assertThat(response.status).isEqualTo(HttpStatusCode.OK)
        assertThat(decodeSyncDiagnostics(json).events.single().id).isEqualTo("id")
        assertThat(json).doesNotContain("local-secret")
        assertThat(decodeSyncDiagnostics(json).appVersion).isNotEmpty()
    }
}
