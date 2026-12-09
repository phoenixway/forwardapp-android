package com.romankozak.forwardappmobile.sync

import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WifiIndexDirectoryTest {
    @get:Rule val cache = TemporaryFolder()

    @Test fun activeSessionSurvivesAnotherAdmissionAndIsCleanedOnCancellation() = runBlocking {
        val started = CompletableDeferred<File>()
        val worker = launch {
            withWifiIndexDirectory(cache.root, 8192) { dir ->
                File(dir, "index.db-journal").writeText("partial")
                started.complete(dir)
                awaitCancellation()
            }
        }
        val first = started.await()
        withWifiIndexDirectory(cache.root, 8192) { second ->
            assertNotEquals(first, second)
            assertTrue(File(first, "index.db-journal").exists())
        }
        worker.cancelAndJoin()
        assertFalse(first.exists())
    }

    @Test fun nextAdmissionReclaimsAbandonedIndexAndLeaseButPreservesSpool() = runBlocking {
        val spool = File(cache.root, "wifi-snapshot-example.json").apply { writeText("{}") }
        val abandoned = File(cache.root, "wifi-index-sessions/session-8192-abandoned")
        assertTrue(abandoned.mkdirs())
        File(abandoned, "lease").createNewFile()
        File(abandoned, "index.db-wal").writeText("partial")
        withWifiIndexDirectory(cache.root, 8192) {
            assertFalse(abandoned.exists())
            assertTrue(spool.exists())
        }
    }

    @Test fun concurrentBudgetsMustFitBeforeTheSecondWriterOpens() = runBlocking {
        val budget = cache.root.usableSpace * 2 / 3
        withWifiIndexDirectory(cache.root, budget) { active ->
            assertThrows(IOException::class.java) {
                runBlocking {
                    withWifiIndexDirectory(cache.root, budget) { error("Admitted over budget") }
                }
            }
            assertTrue(active.isDirectory)
        }
    }

    @Test fun failureDeletesPartialDatabaseAndJournal() {
        var dir: File? = null
        assertThrows(IOException::class.java) {
            runBlocking {
                withWifiIndexDirectory(cache.root, 8192) { session ->
                    dir = session
                    File(session, "index.db").createNewFile()
                    throw IOException("failed write")
                }
            }
        }
        assertFalse(requireNotNull(dir).exists())
    }
}
