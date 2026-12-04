package com.romankozak.forwardappmobile.features.sync

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WifiPeerExchangeCoordinatorTest {
    @Test fun `second peer queues until the running peer completes`() = runTest {
        val coordinator = WifiPeerExchangeCoordinator()
        val release = CompletableDeferred<Unit>()
        var firstQueued = 0
        var secondQueued = 0
        val first = launch { coordinator.exchange("A", { firstQueued++ }) { release.await() } }
        runCurrent()
        val second = launch { coordinator.exchange("B", { secondQueued++ }) {} }
        runCurrent()

        assertThat(coordinator.states.value).containsExactly("a", WifiPeerExchangePhase.RUNNING, "b", WifiPeerExchangePhase.QUEUED)
        assertThat(firstQueued).isEqualTo(1)
        assertThat(secondQueued).isEqualTo(1)
        release.complete(Unit)
        first.join()
        second.join()
        assertThat(coordinator.states.value).isEmpty()
    }

    @Test fun `same peer shares one exchange and only the owner creates a journal entry`() = runTest {
        val coordinator = WifiPeerExchangeCoordinator()
        val release = CompletableDeferred<Unit>()
        var queued = 0
        var transfers = 0
        val first = launch { coordinator.exchange(" Phone-B:8080 ", { queued++ }) { transfers++; release.await() } }
        runCurrent()
        val duplicate = launch { coordinator.exchange("phone-b:8080", { queued++ }) { transfers++ } }
        runCurrent()

        assertThat(coordinator.isBusy("PHONE-B:8080")).isTrue()
        assertThat(duplicate.isCompleted).isFalse()
        assertThat(queued).isEqualTo(1)
        assertThat(transfers).isEqualTo(1)
        release.complete(Unit)
        first.join()
        duplicate.join()
        assertThat(transfers).isEqualTo(1)
        assertThat(coordinator.states.value).isEmpty()
    }

    @Test fun `cancelled queued peer is removed without interrupting running exchange`() = runTest {
        val coordinator = WifiPeerExchangeCoordinator()
        var transferred = false
        val first = launch { coordinator.exchange("A", {}) { awaitCancellation() } }
        runCurrent()
        val second = launch { coordinator.exchange("B", {}) { transferred = true } }
        runCurrent()
        second.cancelAndJoin()

        assertThat(coordinator.states.value).containsExactly("a", WifiPeerExchangePhase.RUNNING)
        assertThat(transferred).isFalse()
        first.cancelAndJoin()
        assertThat(coordinator.states.value).isEmpty()
    }

    @Test fun `owner failure reaches duplicate without rerunning or leaving a busy peer`() = runTest {
        val coordinator = WifiPeerExchangeCoordinator()
        val release = CompletableDeferred<Unit>()
        val errors = mutableListOf<Throwable?>()
        val first = launch {
            errors += runCatching { coordinator.exchange("A", {}) { release.await(); error("merge failed") } }.exceptionOrNull()
        }
        runCurrent()
        val duplicate = launch {
            errors += runCatching { coordinator.exchange("A", { error("duplicate entry") }) { error("duplicate transfer") } }.exceptionOrNull()
        }
        runCurrent()
        release.complete(Unit)
        first.join()
        duplicate.join()

        assertThat(errors.map { it?.message }).containsExactly("merge failed", "merge failed")
        assertThat(coordinator.states.value).isEmpty()
    }

    @Test fun `owner cancellation does not cancel an automatic observer loop`() = runTest {
        val coordinator = WifiPeerExchangeCoordinator()
        val first = launch { coordinator.exchange("A", {}) { awaitCancellation() } }
        runCurrent()
        var observed: Throwable? = null
        val duplicate = launch {
            observed = runCatching { coordinator.exchange("A", {}) {} }.exceptionOrNull()
        }
        runCurrent()
        first.cancelAndJoin()
        duplicate.join()

        assertThat(observed).isInstanceOf(IllegalStateException::class.java)
        assertThat(duplicate.isCancelled).isFalse()
        assertThat(coordinator.states.value).isEmpty()
    }
}
