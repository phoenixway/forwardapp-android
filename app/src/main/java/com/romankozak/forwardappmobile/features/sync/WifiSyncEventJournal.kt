package com.romankozak.forwardappmobile.features.sync

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken
import com.romankozak.forwardappmobile.data.repository.WifiAutoSyncPeer
import com.romankozak.forwardappmobile.sync.WifiSnapshotMeasurement
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private val Context.wifiSyncJournalDataStore by preferencesDataStore(name = "wifi_sync_event_journal")
private val eventsKey = stringPreferencesKey("events")

data class WifiSyncEvent(
    val id: String,
    val startedAt: Long,
    val finishedAt: Long? = null,
    val peerName: String,
    val address: String,
    val mode: String,
    val stage: String,
    val outcome: String = "running",
    val detail: String? = null,
    val trace: String? = null,
    val stages: List<WifiSyncStageMark>? = null,
    @SerializedName("measurements") val measurements: List<WifiSnapshotMeasurement>? = null,
)

data class WifiSyncStageMark(val stage: String, val at: Long)

/** Device-local diagnostics. Never stores pairing keys or snapshot content. */
@Singleton
class WifiSyncEventJournal @Inject constructor(@ApplicationContext private val context: Context) {
    private val gson = Gson()
    private val listType = object : TypeToken<List<WifiSyncEvent>>() {}.type
    private val startupMutex = Mutex()
    private var recovered = false

    val eventsFlow: Flow<List<WifiSyncEvent>> = context.wifiSyncJournalDataStore.data.onStart { recoverPreviousSession() }.map { prefs ->
        decode(prefs[eventsKey].orEmpty())
    }

    suspend fun begin(peer: WifiAutoSyncPeer, mode: String, queued: Boolean = false): String {
        recoverPreviousSession()
        val id = UUID.randomUUID().toString()
        val initialStage = if (queued) "У черзі" else "Підключення"
        val event = WifiSyncEvent(id, System.currentTimeMillis(), peerName = peer.name.ifBlank { peer.address },
            address = peer.address, mode = mode, stage = initialStage, outcome = if (queued) "queued" else "running",
            stages = listOf(WifiSyncStageMark(initialStage, System.currentTimeMillis())))
        runCatching {
            context.wifiSyncJournalDataStore.edit { prefs ->
                prefs[eventsKey] = gson.toJson((listOf(event) + decode(prefs[eventsKey].orEmpty())).take(50))
            }
        }
        return id
    }

    suspend fun stage(id: String, stage: String) = update(id) {
        it.copy(stage = stage, outcome = if (stage == "У черзі") "queued" else "running",
            stages = (it.stages.orEmpty() + WifiSyncStageMark(stage, System.currentTimeMillis())).takeLast(16))
    }

    suspend fun recordMeasurement(id: String, measurement: WifiSnapshotMeasurement) = update(id) { event ->
        event.copy(measurements = event.measurements.orEmpty().filterNot { it.phase == measurement.phase } + measurement)
    }

    suspend fun finish(id: String, error: Throwable? = null) = update(id) { event ->
        event.copy(
            finishedAt = System.currentTimeMillis(),
            outcome = when (error) {
                null -> "success"
                is TimeoutCancellationException -> "error"
                is CancellationException -> "cancelled"
                else -> "error"
            },
            detail = error?.let {
                val type = it.javaClass.simpleName.takeIf { name -> name.length > 3 } ?: "Помилка"
                "$type: ${safeErrorDetail(it)}"
            },
            trace = error?.let(::safeSyncStackTrace),
        )
    }

    private suspend fun update(id: String, transform: (WifiSyncEvent) -> WifiSyncEvent) {
        recoverPreviousSession()
        runCatching {
            context.wifiSyncJournalDataStore.edit { prefs ->
                prefs[eventsKey] = gson.toJson(decode(prefs[eventsKey].orEmpty()).map { event ->
                    if (event.id == id) transform(event) else event
                })
            }
        }
    }

    /** Singleton lifetime matches the app process. Recover before admitting any new event. */
    private suspend fun recoverPreviousSession() = startupMutex.withLock {
        if (recovered) return@withLock
        context.wifiSyncJournalDataStore.edit { prefs ->
            val previous = decode(prefs[eventsKey].orEmpty())
            val repaired = previous.map { event ->
                if (event.outcome in setOf("queued", "running") && event.finishedAt == null) {
                    event.copy(outcome = "cancelled", detail = "Попередній сеанс застосунку завершився. Час завершення операції невідомий.")
                } else event
            }
            if (repaired != previous) prefs[eventsKey] = gson.toJson(repaired)
        }
        recovered = true
    }

    private fun decode(raw: String): List<WifiSyncEvent> =
        if (raw.isBlank()) emptyList() else runCatching {
            gson.fromJson<List<WifiSyncEvent>>(raw, listType).orEmpty().filter { it.id.isNotBlank() }
        }.getOrDefault(emptyList())

    private fun safeErrorDetail(error: Throwable): String {
        val message = error.message.orEmpty()
        return when {
            error is TimeoutCancellationException -> "Перевищено час очікування"
            error is CancellationException -> "Операцію перервано"
            message.contains("timeout", ignoreCase = true) -> "Перевищено час очікування"
            message.contains("malformed JSON", ignoreCase = true) ||
                message.contains("JsonReader", ignoreCase = true) -> "Некоректний JSON"
            message.contains("401") || message.contains("ключ", ignoreCase = true) -> "Перевірте ключ іншого пристрою"
            message.contains("refused", ignoreCase = true) -> "Інший пристрій відхилив з’єднання"
            else -> "Помилка на етапі обміну; вміст даних у журналі не зберігається"
        }
    }
}
