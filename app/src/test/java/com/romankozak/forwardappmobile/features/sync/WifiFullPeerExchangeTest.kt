package com.romankozak.forwardappmobile.features.sync

import com.google.common.truth.Truth.assertThat
import com.romankozak.forwardappmobile.data.repository.WifiAutoSyncPeer
import com.romankozak.forwardappmobile.sync.SyncRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import io.mockk.every
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.time.Duration.Companion.seconds

class WifiFullPeerExchangeTest {
    @get:Rule val spool = TemporaryFolder()

    private val repository = mockk<SyncRepository>().also { mock ->
        every { mock.wifiSnapshotDirectory } answers { spool.root }
    }
    private val peer = WifiAutoSyncPeer("phone-b", "Phone B", "192.168.1.20:8080", "peer-key")

    @Test fun `peer receives post-merge full state without global dirty ACK`() = runBlocking {
        coEvery { repository.fetchFullBackupFromPeer(peer.address, peer.key, any()) } returns Result.success(Unit)
        coEvery { repository.importWifiBackupFile(any(), false) } returns Result.success(Unit)
        coEvery { repository.writeFullWifiBackup(any()) } returns Unit
        coEvery { repository.pushFullBackupToPeer(peer.address, peer.key, any()) } returns Result.success(Unit)

        exchangeFullSnapshotWithPeer(repository, peer)

        coVerifyOrder {
            repository.fetchFullBackupFromPeer(peer.address, peer.key, any())
            repository.importWifiBackupFile(any(), false)
            repository.writeFullWifiBackup(any())
            repository.pushFullBackupToPeer(peer.address, peer.key, any())
        }
        coVerify(exactly = 0) { repository.pushUnsyncedToWifi(any()) }
    }

    @Test fun `a remote wait leaves the slot free for a simultaneous incoming request`() = runTest(timeout = 5.seconds) {
        coEvery { repository.fetchFullBackupFromPeer(peer.address, peer.key, any()) } coAnswers {
            wifiLocalSnapshotWork.withLock { Result.success(Unit) }
        }
        coEvery { repository.importWifiBackupFile(any(), false) } coAnswers {
            assertThat(wifiLocalSnapshotWork.isLocked).isTrue()
            Result.success(Unit)
        }
        coEvery { repository.writeFullWifiBackup(any()) } coAnswers {
            assertThat(wifiLocalSnapshotWork.isLocked).isTrue()
            Unit
        }
        coEvery { repository.pushFullBackupToPeer(peer.address, peer.key, any()) } coAnswers {
            wifiLocalSnapshotWork.withLock { Result.success(Unit) }
        }

        exchangeFullSnapshotWithPeer(repository, peer)

        assertThat(wifiLocalSnapshotWork.isLocked).isFalse()
    }

    @Test fun `peer import may take longer than the local stage timeout`() = runTest {
        coEvery { repository.fetchFullBackupFromPeer(peer.address, peer.key, any()) } coAnswers {
            delay(20_000)
            Result.success(Unit)
        }
        coEvery { repository.importWifiBackupFile(any(), false) } coAnswers {
            delay(52_000)
            Result.success(Unit)
        }
        coEvery { repository.writeFullWifiBackup(any()) } coAnswers {
            delay(14_000)
            Unit
        }
        coEvery { repository.pushFullBackupToPeer(peer.address, peer.key, any()) } coAnswers {
            delay(110_000)
            Result.success(Unit)
        }
        val stages = mutableListOf<String>()
        exchangeFullSnapshotWithPeer(repository, peer) { stages.add(it) }
        assertThat(stages).containsExactly("У черзі", "Отримання даних", "Злиття даних", "Підготовка даних", "Надсилання даних").inOrder()
    }

    @Test fun `merge failure never sends a snapshot to the peer`() = runBlocking {
        coEvery { repository.fetchFullBackupFromPeer(peer.address, peer.key, any()) } returns Result.success(Unit)
        coEvery { repository.importWifiBackupFile(any(), false) } returns Result.failure(IllegalStateException("conflict"))

        val error = runCatching { exchangeFullSnapshotWithPeer(repository, peer) }.exceptionOrNull()

        assertThat(error?.message).contains("conflict")
        coVerify(exactly = 0) { repository.pushFullBackupToPeer(any(), any(), any()) }
    }

    @Test fun `local merge and export may each exceed ninety seconds`() = runTest {
        coEvery { repository.fetchFullBackupFromPeer(peer.address, peer.key, any()) } returns Result.success(Unit)
        coEvery { repository.importWifiBackupFile(any(), false) } coAnswers {
            delay(120_000)
            Result.success(Unit)
        }
        coEvery { repository.writeFullWifiBackup(any()) } coAnswers {
            delay(120_000)
            Unit
        }
        coEvery { repository.pushFullBackupToPeer(peer.address, peer.key, any()) } returns Result.success(Unit)

        exchangeFullSnapshotWithPeer(repository, peer)

        coVerify(exactly = 1) { repository.pushFullBackupToPeer(peer.address, peer.key, any()) }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun `caller can cancel a long local merge without sending data`() = runTest {
        coEvery { repository.fetchFullBackupFromPeer(peer.address, peer.key, any()) } returns Result.success(Unit)
        val entered = CompletableDeferred<Unit>()
        coEvery { repository.importWifiBackupFile(any(), false) } coAnswers {
            entered.complete(Unit)
            awaitCancellation()
        }

        val exchange = launch { exchangeFullSnapshotWithPeer(repository, peer) }
        entered.await()
        coVerify(exactly = 1) { repository.importWifiBackupFile(any(), false) }
        exchange.cancelAndJoin()

        assertThat(exchange.isCancelled).isTrue()
        assertThat(spool.root.listFiles().orEmpty().toList()).isEmpty()
        coVerify(exactly = 0) { repository.writeFullWifiBackup(any()) }
        coVerify(exactly = 0) { repository.pushFullBackupToPeer(any(), any(), any()) }
    }
}
