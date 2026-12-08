package com.romankozak.forwardappmobile.features.sync

import com.romankozak.forwardappmobile.data.repository.WifiAutoSyncPeer
import com.romankozak.forwardappmobile.sync.SyncRepository
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private const val STAGE_TIMEOUT_MILLIS = 90_000L

/** One peer must receive the post-merge full state; the manual global dirty ACK is not involved. */
internal suspend fun exchangeFullSnapshotWithPeer(
    repository: SyncRepository,
    peer: WifiAutoSyncPeer,
    onStage: suspend (String) -> Unit = {},
) = wifiPeerExchanges.exchange(peer.address, onQueued = { onStage("У черзі") }) {
    onStage("Отримання даних")
    val remoteJson = withTimeout(STAGE_TIMEOUT_MILLIS) {
        repository.fetchFullBackupFromPeer(peer.address, peer.key).getOrThrow()
    }
    onStage("Злиття даних")
    // Local database work can outlast a network deadline on a large backup or slower phone.
    // Keep caller cancellation, but do not abort a progressing merge/export after 90 seconds.
    wifiLocalSnapshotWork.withLock {
        repository.importBackupJsonString(remoteJson, restoreSettings = false, allowEmpty = true).getOrThrow()
    }
    onStage("Підготовка даних")
    val localJson = wifiLocalSnapshotWork.withLock { repository.createFullBackupJsonString() }
    onStage("Надсилання даних")
    // The full-backup HTTP request owns the deadline through the peer's merge and response.
    repository.pushFullBackupToPeer(peer.address, peer.key, localJson).getOrThrow()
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
        exchangeFullSnapshotWithPeer(repository, peer) { stage ->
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
