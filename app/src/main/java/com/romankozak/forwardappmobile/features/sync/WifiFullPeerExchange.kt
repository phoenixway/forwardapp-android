package com.romankozak.forwardappmobile.features.sync

import com.romankozak.forwardappmobile.data.repository.WifiAutoSyncPeer
import com.romankozak.forwardappmobile.sync.SyncRepository
import com.romankozak.forwardappmobile.sync.WifiMeasurementListener
import com.romankozak.forwardappmobile.sync.withWifiSnapshotSpool
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private const val STAGE_TIMEOUT_MILLIS = 90_000L

/** One peer must receive the post-merge full state; the manual global dirty ACK is not involved. */
internal suspend fun exchangeFullSnapshotWithPeer(
    repository: SyncRepository,
    peer: WifiAutoSyncPeer,
    onMeasurement: WifiMeasurementListener? = null,
    onStage: suspend (String) -> Unit = {},
) = wifiPeerExchanges.exchange(peer.address, onQueued = { onStage("У черзі") }) {
    withWifiSnapshotSpool(repository.wifiSnapshotDirectory) { incoming ->
        onStage("Отримання даних")
        withTimeout(STAGE_TIMEOUT_MILLIS) {
            repository.fetchFullBackupFromPeer(peer.address, peer.key, incoming).getOrThrow()
        }
        onStage("Злиття даних")
        wifiLocalSnapshotWork.withLock {
            repository.importWifiBackupFile(incoming, onMeasurement = onMeasurement).getOrThrow()
        }
    }

    withWifiSnapshotSpool(repository.wifiSnapshotDirectory) { outgoing ->
        onStage("Підготовка даних")
        wifiLocalSnapshotWork.withLock { repository.writeFullWifiBackup(outgoing, onMeasurement) }
        onStage("Надсилання даних")
        repository.pushFullBackupToPeer(peer.address, peer.key, outgoing).getOrThrow()
    }
}

/** Only the owner creates a journal entry. Always close it when its coroutine is cancelled. */
internal suspend fun exchangeFullSnapshotWithJournal(
    repository: SyncRepository,
    peer: WifiAutoSyncPeer,
    journal: WifiSyncEventJournal,
    mode: String,
    beforeTransfer: suspend () -> Unit = {},
) {
    var eventId: String? = null
    try {
        exchangeFullSnapshotWithPeer(repository, peer, onMeasurement = { measurement ->
            eventId?.let { journal.recordMeasurement(it, measurement) }
        }) { stage ->
            val id = eventId
            if (id == null) eventId = journal.begin(peer, mode, queued = true)
            else journal.stage(id, stage)
            if (stage == "Отримання даних") beforeTransfer()
        }
        withContext(NonCancellable) { eventId?.let { journal.finish(it) } }
    } catch (error: Exception) {
        withContext(NonCancellable) { eventId?.let { journal.finish(it, error) } }
        throw error
    }
}
