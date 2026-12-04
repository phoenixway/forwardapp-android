package com.romankozak.forwardappmobile.features.sync

import android.content.Context
import android.os.Build
import com.romankozak.forwardappmobile.BuildConfig
import com.romankozak.forwardappmobile.data.repository.SettingsRepository
import com.romankozak.forwardappmobile.data.repository.WifiAutoSyncPeer
import com.romankozak.forwardappmobile.shared.contracts.sync.WIFI_PEER_KEY_HEADER
import com.romankozak.forwardappmobile.shared.contracts.sync.acceptsWifiPeerKey
import dagger.hilt.android.qualifiers.ApplicationContext
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.encodedPath
import io.ktor.http.isSuccess
import io.ktor.server.application.call
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.utils.io.core.readBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SyncDiagnosticsService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val journal: WifiSyncEventJournal,
) {
    private val client = HttpClient(CIO) {
        followRedirects = false
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            socketTimeoutMillis = 20_000
            requestTimeoutMillis = 30_000
        }
    }

    suspend fun localDump(): SyncDiagnosticsDump = createLocalSyncDiagnostics(context, journal)

    suspend fun fetch(peer: WifiAutoSyncPeer): SyncDiagnosticsDump = fetchSyncDiagnostics(client, peer)
}

internal suspend fun fetchSyncDiagnostics(client: HttpClient, peer: WifiAutoSyncPeer): SyncDiagnosticsDump = withContext(Dispatchers.IO) {
    require(peer.key.isNotBlank()) { "Вкажіть ключ іншого пристрою" }
    client.prepareGet(syncDiagnosticsUrl(peer.address)) {
        headers.append(WIFI_PEER_KEY_HEADER, peer.key)
    }.execute { response ->
        val body = response.bodyAsChannel()
        try {
            when (response.status) {
                HttpStatusCode.Unauthorized -> error("Неправильний ключ іншого пристрою")
                HttpStatusCode.NotFound -> error("Оновіть ForwardApp на іншому пристрої: отримання дампу ще не підтримується")
                else -> check(response.status.isSuccess()) { "Не вдалося отримати дамп (HTTP ${response.status.value})" }
            }
            val bytes = body.readRemaining(MAX_SYNC_DIAGNOSTICS_BYTES + 1).readBytes()
            require(bytes.size <= MAX_SYNC_DIAGNOSTICS_BYTES) { "Дамп завеликий" }
            try {
                decodeSyncDiagnostics(bytes.toString(Charsets.UTF_8))
            } catch (error: Exception) {
                throw IllegalArgumentException("Інший пристрій повернув некоректний дамп діагностики", error)
            }
        } finally {
            body.cancel(null)
        }
    }
}

internal suspend fun createLocalSyncDiagnostics(context: Context, journal: WifiSyncEventJournal) = SyncDiagnosticsDump(
    createdAt = System.currentTimeMillis(),
    appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
    androidVersion = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
    device = "${Build.MANUFACTURER} ${Build.MODEL}",
    events = journal.eventsFlow.first().take(50),
)

internal fun syncDiagnosticsUrl(address: String): String {
    val url = URLBuilder("http://${address.trim()}")
    require(url.host.isNotBlank() && url.protocol == URLProtocol.HTTP && url.user == null && url.password == null &&
        url.encodedPath in listOf("", "/") && url.parameters.isEmpty() && url.fragment.isEmpty()) {
        "Вкажіть адресу іншого пристрою у форматі IP:порт"
    }
    url.encodedPath = SYNC_DIAGNOSTICS_PATH
    return url.buildString()
}

/** Uses the same listener and pairing key as sync, but never reads a backup or mutates data. */
internal fun Route.syncDiagnosticsRoute(context: Context, journal: WifiSyncEventJournal, settings: SettingsRepository) {
    get(SYNC_DIAGNOSTICS_PATH) {
        if (!acceptsWifiPeerKey(settings.wifiSyncServerKeyFlow.first(), call.request.headers[WIFI_PEER_KEY_HEADER])) {
            call.respond(HttpStatusCode.Unauthorized)
            return@get
        }
        val json = withContext(Dispatchers.IO) { encodeSyncDiagnostics(createLocalSyncDiagnostics(context, journal)) }
        call.respondText(json, ContentType.Application.Json)
    }
}
