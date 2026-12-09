package com.romankozak.forwardappmobile.features.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.romankozak.forwardappmobile.data.repository.WifiAutoSyncPeer
import com.romankozak.forwardappmobile.sync.SyncRepository
import com.romankozak.forwardappmobile.sync.WifiMeasurementListener
import com.romankozak.forwardappmobile.sync.WifiSnapshotMeasurement
import com.romankozak.forwardappmobile.sync.WifiSnapshotPhase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.every
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WifiJournaledPeerExchangeTest {
    @get:Rule val spool = TemporaryFolder()

    @Test fun `manual and automatic overlap creates one journal entry and one transfer`() = runBlocking {
        withTimeout(30_000) {
            val journal = WifiSyncEventJournal(ApplicationProvider.getApplicationContext<Context>())
            val previousIds = journal.eventsFlow.first().map { it.id }.toSet()
            val peer = WifiAutoSyncPeer("peer", "Phone B", "192.168.1.3:8080", "secret-key")
            val repository = mockk<SyncRepository>()
            every { repository.wifiSnapshotDirectory } returns spool.root
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            coEvery { repository.fetchFullBackupFromPeer(peer.address, peer.key, any()) } coAnswers {
                entered.complete(Unit)
                release.await()
                Result.success(Unit)
            }
            val decode = WifiSnapshotMeasurement(WifiSnapshotPhase.DECODE, 20, 123, 2)
            val merge = WifiSnapshotMeasurement(WifiSnapshotPhase.MERGE, 40, 456, 2)
            val export = WifiSnapshotMeasurement(WifiSnapshotPhase.EXPORT, 60, 789, 2)
            coEvery { repository.importWifiBackupFile(any(), false, any()) } coAnswers {
                val listener = thirdArg<WifiMeasurementListener>()
                listener(decode)
                listener(merge)
                Result.success(Unit)
            }
            coEvery { repository.writeFullWifiBackup(any(), any()) } coAnswers {
                secondArg<WifiMeasurementListener>()(export)
            }
            coEvery { repository.pushFullBackupToPeer(peer.address, peer.key, any()) } returns Result.success(Unit)
            val manual = launch { exchangeFullSnapshotWithJournal(repository, peer, journal, "Вручну") }
            entered.await()
            val observing = CompletableDeferred<Unit>()
            val automatic = launch {
                observing.complete(Unit)
                exchangeFullSnapshotWithJournal(repository, peer, journal, "Автоматично")
            }
            observing.await()
            release.complete(Unit)
            manual.join()
            automatic.join()

            val entries = journal.eventsFlow.first().filter { it.id !in previousIds }
            assertThat(entries).hasSize(1)
            assertThat(entries.single().outcome).isEqualTo("success")
            assertThat(entries.single().measurements).containsExactly(decode, merge, export).inOrder()
            assertThat(entries.single().stages.orEmpty().first().stage).isEqualTo("У черзі")
            coVerify(exactly = 1) { repository.fetchFullBackupFromPeer(peer.address, peer.key, any()) }
            coVerify(exactly = 1) { repository.pushFullBackupToPeer(peer.address, peer.key, any()) }
            assertThat(wifiPeerExchanges.states.value).isEmpty()
        }
    }

    @Test fun `queued cancellation closes journal while another peer continues running`() = runBlocking {
        withTimeout(30_000) {
            val journal = WifiSyncEventJournal(ApplicationProvider.getApplicationContext<Context>())
            val peer = WifiAutoSyncPeer("running", "Running", "192.168.1.3:8080", "secret-key")
            val queuedPeer = peer.copy(id = "queued", name = "Queued", address = "192.168.1.4:8080")
            val repository = mockk<SyncRepository>()
            every { repository.wifiSnapshotDirectory } returns spool.root
            val entered = CompletableDeferred<Unit>()
            coEvery { repository.fetchFullBackupFromPeer(peer.address, peer.key, any()) } coAnswers {
                entered.complete(Unit)
                awaitCancellation()
            }
            val running = launch { exchangeFullSnapshotWithJournal(repository, peer, journal, "Вручну") }
            entered.await()
            val queued = launch { exchangeFullSnapshotWithJournal(repository, queuedPeer, journal, "Автоматично") }
            val queuedId = journal.eventsFlow.first { entries ->
                entries.any { it.address == queuedPeer.address && it.outcome == "queued" }
            }.first { it.address == queuedPeer.address && it.outcome == "queued" }.id
            queued.cancelAndJoin()

            val cancelled = journal.eventsFlow.first().first { it.id == queuedId }
            assertThat(cancelled.outcome).isEqualTo("cancelled")
            assertThat(cancelled.stage).isEqualTo("У черзі")
            assertThat(cancelled.finishedAt).isNotNull()
            coVerify(exactly = 0) { repository.fetchFullBackupFromPeer(queuedPeer.address, queuedPeer.key, any()) }
            assertThat(wifiPeerExchanges.isBusy(peer.address)).isTrue()
            running.cancelAndJoin()
            assertThat(wifiPeerExchanges.states.value).isEmpty()
        }
    }
}
