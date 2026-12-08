package com.romankozak.forwardappmobile.features.sync

import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class WifiPeerExchangePhase { QUEUED, RUNNING }

internal fun wifiPeerExchangeKey(address: String): String = address.trim().lowercase(Locale.ROOT)

/** Process-local ownership of outgoing full exchanges. Journal history is not live ownership. */
internal class WifiPeerExchangeCoordinator {
    private class Entry(val completed: CompletableDeferred<Result<Unit>> = CompletableDeferred())
    private val gate = Any()
    private val entries = mutableMapOf<String, Entry>()
    private val mutex = Mutex()
    private val _states = MutableStateFlow<Map<String, WifiPeerExchangePhase>>(emptyMap())
    val states = _states.asStateFlow()

    fun isBusy(address: String): Boolean = wifiPeerExchangeKey(address) in states.value

    suspend fun exchange(address: String, onQueued: suspend () -> Unit, block: suspend () -> Unit) {
        val key = wifiPeerExchangeKey(address)
        val (entry, owner) = synchronized(gate) {
            entries[key]?.let { it to false } ?: Entry().let {
                entries[key] = it
                _states.value = _states.value + (key to WifiPeerExchangePhase.QUEUED)
                it to true
            }
        }
        if (!owner) {
            // Observe the existing exchange instead of queueing another identical pull/merge/push.
            val error = entry.completed.await().exceptionOrNull()
            if (error is CancellationException) throw IllegalStateException("Попередній обмін перервано", error)
            if (error != null) throw error
            return
        }
        try {
            onQueued()
            mutex.withLock {
                synchronized(gate) { _states.value = _states.value + (key to WifiPeerExchangePhase.RUNNING) }
                block()
            }
            entry.completed.complete(Result.success(Unit))
        } catch (error: Throwable) {
            entry.completed.complete(Result.failure(error))
            throw error
        } finally {
            synchronized(gate) {
                entries.remove(key)
                _states.value = _states.value - key
            }
        }
    }
}

internal val wifiPeerExchanges = WifiPeerExchangeCoordinator()

// Serialize local decoding, merge and encoding across both Wi-Fi directions.
internal val wifiLocalSnapshotWork = Mutex()
