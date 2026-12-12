package com.romankozak.forwardappmobile.core.sync

import android.content.Context
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.google.gson.Gson
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSnapshot
import com.romankozak.forwardappmobile.data.workspace.WorkspacePresentationPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class WifiPreferenceRoundMeasurementTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val names = List(2) { "traffic-${UUID.randomUUID()}" }
    private val gson = Gson()

    @After fun cleanup() { names.forEach { context.deleteDatabase(it) } }

    private suspend fun measure(
        label: String, left: WifiTestNode, right: WifiTestNode,
        ab: WifiPairChannel, ba: WifiPairChannel, expectedIds: Set<String>,
    ) = coroutineScope {
        var sent = 0
        var replied = 0
        var bodyBytes = 0L
        var merges = 0
        val receivedIds = mutableListOf<String>()
        val sender = WifiEpochNegotiation(left.store, ab, onApplicationBytesSent = { sent = it })
        val receiver = WifiEpochNegotiation(right.store, ba, onApplicationBytesSent = { replied = it })

        // Includes both endpoints and the Android test runtime in this one host JVM.
        val runtime = Runtime.getRuntime()
        fun heap() = runtime.totalMemory() - runtime.freeMemory()
        var peak = heap()
        var samples = 1
        val sampler = launch(Dispatchers.Default) {
            while (true) {
                delay(10)
                peak = maxOf(peak, heap())
                samples++
            }
        }
        val start = System.nanoTime()
        val results = try {
            wifiLoopback(
                { sender.exchangePreferences(it, File(tmp.root, "left")) },
                { raw -> receiver.acceptPreferences(raw, File(tmp.root, "right")) { body ->
                    merges++
                    bodyBytes += body.length()
                    val rows = body.bufferedReader().use {
                        gson.fromJson(it, Array<WorkspacePresentationPreferencesSnapshot>::class.java).toList()
                    }
                    receivedIds.addAll(rows.map { it.workspaceId })
                    right.db.mergeWorkspacePresentationPreferences(rows)
                } },
            )
        } finally { sampler.cancelAndJoin() }
        val millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
        peak = maxOf(peak, heap())
        samples++
        val result = results.first.getOrThrow()
        assertEquals(result, results.second.getOrThrow())
        assertEquals(expectedIds, receivedIds.toSet())
        assertEquals(expectedIds.size, receivedIds.size)
        if (expectedIds.isEmpty()) {
            assertEquals(WifiPreferenceRound.Idle, result)
            assertEquals(0, merges)
            assertEquals(0L, bodyBytes)
        } else {
            assertTrue(result is WifiPreferenceRound.Delivered)
            assertEquals(1, merges)
            assertTrue(bodyBytes > 0)
        }
        assertTrue(sent > bodyBytes && replied > 0)
        println("PREFERENCE_ROUND $label controlBytes=${sent + replied - bodyBytes} bodyBytes=$bodyBytes " +
            "rows=${receivedIds.size} merges=$merges elapsedMs=$millis sampledJvmHeapBytes=$peak samples=$samples")
    }

    @Test fun idleAndOneEditAfter128WorkspaceBaseline() = runBlocking {
        val a = wifiTestIdentity(tmp.root, "a")
        val b = wifiTestIdentity(tmp.root, "b")
        val ab = a.confirm(b.certificate)
        val ba = b.confirm(a.certificate)
        WifiTestNode.open(context, names[0]).use { left ->
            WifiTestNode.open(context, names[1]).use { right ->
                val owners = List(128) { index ->
                    val id = "workspace-" + index.toString().padStart(3, '0')
                    WorkspaceEntity(id, id, null, null, 1, 1, null, false, 1, "STANDALONE", null)
                }
                val repo = WorkspacePresentationPreferencesRepository(left.db, left.db.workspaceDao(),
                    left.db.workspacePresentationPreferencesDao())
                right.db.workspaceDao().upsert(owners)
                left.db.withTransaction {
                    left.db.workspaceDao().upsert(owners)
                    owners.forEach { repo.setDefaultViewMode(it.id, "LIST", 1) }
                }
                measure("baseline", left, right, ab, ba, owners.map { it.id }.toSet())
                repeat(3) { index ->
                    measure("idle-${index + 1}", left, right, ab, ba, emptySet())
                    val id = owners[index].id
                    repo.setShowCheckboxes(id, true, 2)
                    measure("edit-${index + 1}", left, right, ab, ba, setOf(id))
                    assertTrue(requireNotNull(right.db.workspacePresentationPreferencesDao().getRaw(id)).showCheckboxes)
                }
            }
        }
    }
}
