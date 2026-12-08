package com.romankozak.forwardappmobile.features.sync

import com.google.common.truth.Truth.assertThat
import com.romankozak.forwardappmobile.data.repository.WifiAutoSyncPeer
import com.romankozak.forwardappmobile.sync.SyncRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import kotlinx.coroutines.delay
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.runCurrent
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

class WifiFullPeerExchangeTest {
    private val repository = mockk<SyncRepository>()
    private val peer = WifiAutoSyncPeer("phone-b", "Phone B", "192.168.1.20:8080", "peer-key")

    @Test fun `peer receives post-merge full state without global dirty ACK`() = runBlocking {
        coEvery { repository.fetchFullBackupFromPeer(peer.address, peer.key) } returns Result.success("remote")
        coEvery { repository.importBackupJsonString("remote", false, true) } returns Result.success(1)
        coEvery { repository.createFullBackupJsonString() } returns "merged"
        coEvery { repository.pushFullBackupToPeer(peer.address, peer.key, "merged") } returns Result.success(Unit)

        exchangeFullSnapshotWithPeer(repository, peer)

        coVerifyOrder {
            repository.fetchFullBackupFromPeer(peer.address, peer.key)
            repository.importBackupJsonString("remote", false, true)
            repository.createFullBackupJsonString()
            repository.pushFullBackupToPeer(peer.address, peer.key, "merged")
        }
        coVerify(exactly = 0) { repository.pushUnsyncedToWifi(any()) }
    }

    @Test fun `a remote wait leaves the slot free for a simultaneous incoming request`() = runTest(timeout = 5.seconds) {
        coEvery { repository.fetchFullBackupFromPeer(peer.address, peer.key) } coAnswers {
            wifiLocalSnapshotWork.withLock { Result.success("remote") }
        }
        coEvery { repository.importBackupJsonString("remote", false, true) } coAnswers {
            assertThat(wifiLocalSnapshotWork.isLocked).isTrue()
            Result.success(1)
        }
        coEvery { repository.createFullBackupJsonString() } coAnswers {
            assertThat(wifiLocalSnapshotWork.isLocked).isTrue()
            "merged"
        }
        coEvery { repository.pushFullBackupToPeer(peer.address, peer.key, "merged") } coAnswers {
            wifiLocalSnapshotWork.withLock { Result.success(Unit) }
        }

        exchangeFullSnapshotWithPeer(repository, peer)

        assertThat(wifiLocalSnapshotWork.isLocked).isFalse()
    }

    @Test fun `peer import may take longer than the local stage timeout`() = runTest {
        coEvery { repository.fetchFullBackupFromPeer(peer.address, peer.key) } coAnswers {
            delay(20_000)
            Result.success("remote")
        }
        coEvery { repository.importBackupJsonString("remote", false, true) } coAnswers {
            delay(52_000)
            Result.success(1)
        }
        coEvery { repository.createFullBackupJsonString() } coAnswers {
            delay(14_000)
            "merged"
        }
        coEvery { repository.pushFullBackupToPeer(peer.address, peer.key, "merged") } coAnswers {
            delay(110_000)
            Result.success(Unit)
        }
        val stages = mutableListOf<String>()
        exchangeFullSnapshotWithPeer(repository, peer) { stages.add(it) }
        assertThat(stages).containsExactly("У черзі", "Отримання даних", "Злиття даних", "Підготовка даних", "Надсилання даних").inOrder()
    }

    @Test fun `merge failure never sends a snapshot to the peer`() = runBlocking {
        coEvery { repository.fetchFullBackupFromPeer(peer.address, peer.key) } returns Result.success("remote")
        coEvery { repository.importBackupJsonString("remote", false, true) } returns Result.failure(IllegalStateException("conflict"))

        val error = runCatching { exchangeFullSnapshotWithPeer(repository, peer) }.exceptionOrNull()

        assertThat(error?.message).contains("conflict")
        coVerify(exactly = 0) { repository.pushFullBackupToPeer(any(), any(), any()) }
    }

    @Test fun `local merge and export may each exceed ninety seconds`() = runTest {
        coEvery { repository.fetchFullBackupFromPeer(peer.address, peer.key) } returns Result.success("remote")
        coEvery { repository.importBackupJsonString("remote", false, true) } coAnswers {
            delay(120_000)
            Result.success(1)
        }
        coEvery { repository.createFullBackupJsonString() } coAnswers {
            delay(120_000)
            "merged"
        }
        coEvery { repository.pushFullBackupToPeer(peer.address, peer.key, "merged") } returns Result.success(Unit)

        exchangeFullSnapshotWithPeer(repository, peer)

        coVerify(exactly = 1) { repository.pushFullBackupToPeer(peer.address, peer.key, "merged") }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun `caller can cancel a long local merge without sending data`() = runTest {
        coEvery { repository.fetchFullBackupFromPeer(peer.address, peer.key) } returns Result.success("remote")
        coEvery { repository.importBackupJsonString("remote", false, true) } coAnswers { awaitCancellation() }

        val exchange = launch { exchangeFullSnapshotWithPeer(repository, peer) }
        runCurrent()
        coVerify(exactly = 1) { repository.importBackupJsonString("remote", false, true) }
        exchange.cancelAndJoin()

        assertThat(exchange.isCancelled).isTrue()
        coVerify(exactly = 0) { repository.createFullBackupJsonString() }
        coVerify(exactly = 0) { repository.pushFullBackupToPeer(any(), any(), any()) }
    }
}
