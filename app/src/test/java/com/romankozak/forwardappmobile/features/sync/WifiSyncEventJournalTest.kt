package com.romankozak.forwardappmobile.features.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.romankozak.forwardappmobile.data.repository.WifiAutoSyncPeer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WifiSyncEventJournalTest {
    @Test fun `journal keeps stage and error category without peer key or payload`() = runBlocking {
        val journal = WifiSyncEventJournal(ApplicationProvider.getApplicationContext<Context>())
        val peer = WifiAutoSyncPeer("phone-b", "Phone B", "192.168.1.3:8080", "secret-key")

        val id = journal.begin(peer, "Вручну")
        journal.stage(id, "Отримання даних")
        journal.finish(id, IllegalStateException("snapshot-content secret-key"))

        val event = journal.eventsFlow.first().first { it.id == id }
        assertThat(event.stage).isEqualTo("Отримання даних")
        assertThat(event.outcome).isEqualTo("error")
        assertThat(event.toString()).doesNotContain("secret-key")
        assertThat(event.toString()).doesNotContain("snapshot-content")
        assertThat(event.trace).contains("IllegalStateException")
        assertThat(event.stages.orEmpty().map { it.stage }).containsExactly("Підключення", "Отримання даних").inOrder()
    }

    @Test fun `malformed export is identified without recording raw data`() = runBlocking {
        val journal = WifiSyncEventJournal(ApplicationProvider.getApplicationContext<Context>())
        val peer = WifiAutoSyncPeer("incoming", "Запит іншого пристрою", "192.168.1.4", "secret-key")
        val id = journal.begin(peer, "Вхідний експорт")

        journal.finish(id, IllegalStateException("Use JsonReader to accept malformed JSON: snapshot-content"))

        val event = journal.eventsFlow.first().first { it.id == id }
        assertThat(event.detail).contains("Некоректний JSON")
        assertThat(event.detail).doesNotContain("snapshot-content")
    }

    @Test fun `new session recovers unfinished queued and running records without invented completion time`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val previous = WifiSyncEventJournal(context)
        val peer = WifiAutoSyncPeer("peer", "Phone B", "192.168.1.3:8080", "secret-key")
        val queued = previous.begin(peer, "Автоматично", queued = true)
        val running = previous.begin(peer, "Вручну")
        val finished = previous.begin(peer, "Вручну")
        previous.finish(finished)
        val completed = previous.eventsFlow.first().first { it.id == finished }

        val restarted = WifiSyncEventJournal(context)
        val entries = restarted.eventsFlow.first()

        for (id in listOf(queued, running)) {
            val recovered = entries.first { it.id == id }
            assertThat(recovered.outcome).isEqualTo("cancelled")
            assertThat(recovered.finishedAt).isNull()
            assertThat(recovered.detail).contains("Час завершення операції невідомий")
        }
        assertThat(entries.first { it.id == finished }).isEqualTo(completed)
    }

    @Test fun `collecting and admitting later operations never recovers live operations in the same session`() = runBlocking {
        val journal = WifiSyncEventJournal(ApplicationProvider.getApplicationContext<Context>())
        val peer = WifiAutoSyncPeer("peer", "Phone B", "192.168.1.3:8080", "secret-key")
        val id = journal.begin(peer, "Вручну", queued = true)
        assertThat(journal.eventsFlow.first().first { it.id == id }.outcome).isEqualTo("queued")
        journal.stage(id, "Отримання даних")
        journal.begin(peer.copy(id = "other"), "Вхідний експорт")

        val live = journal.eventsFlow.first().first { it.id == id }
        assertThat(live.outcome).isEqualTo("running")
        assertThat(live.finishedAt).isNull()
        journal.finish(id)
    }
}
