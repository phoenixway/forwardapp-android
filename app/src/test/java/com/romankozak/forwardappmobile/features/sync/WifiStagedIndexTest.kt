package com.romankozak.forwardappmobile.features.sync

import com.romankozak.forwardappmobile.sync.withWifiStagedIndex
import android.database.sqlite.SQLiteFullException
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class WifiStagedIndexTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun opensOnlySealedIndexAndPreservesPresenceOrderAndDuplicateIdentities() = runBlocking {
        val key = "orientationAssessmentRevisions"
        val rows = listOf("""{"id":"same","note":"ї"}""", """{"id":"other"}""", """{"id":"same"}""")
        val spool = temporary.newFile().apply {
            writeText("""{"snapshotBundle":{"empty":[],"unknown":null,"$key":[${rows.joinToString()}],"version":2}}""")
        }
        val bytes = spool.readBytes()
        withWifiStagedIndex(spool, temporary.root) { stage ->
            assertNull(stage.field("absent"))
            assertEquals('n', stage.field("unknown")!!.leadingToken)
            assertEquals('[', stage.field("empty")!!.leadingToken)
            assertEquals(0, stage.field("empty")!!.rowCount)
            assertEquals(3, stage.field(key)!!.rowCount)
            assertEquals(listOf(0, 2), stage.rows(key, key = "same").map { it.ordinal })
            val page = stage.rows(key, afterOrdinal = 0, limit = 1).single()
            assertEquals(1, page.ordinal)
            assertEquals(rows[1], bytes.copyOfRange(page.span.start.toInt(), page.span.endExclusive.toInt()).toString(Charsets.UTF_8))
        }
        assertTrue(spool.exists())
        assertTrue(sessionDirectories().isEmpty())
    }

    @Test fun admissionFailureAndIndexQuotaDiscardAllPartialRows() {
        val spool = temporary.newFile()
        spool.writeText("""{"snapshotBundle":{"rows":[{},{}],"themeDefinitions":[]}}""")
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { withWifiStagedIndex(spool, temporary.root) { fail("Unvalidated index exposed") } }
        }
        assertTrue(sessionDirectories().isEmpty())
        spool.writeText("""{"snapshotBundle":{"rows":[${List(10_000) { "{}" }.joinToString()}]}}""")
        assertThrows(SQLiteFullException::class.java) {
            runBlocking { withWifiStagedIndex(spool, temporary.root, 32 * 1024L) { fail("Oversized index exposed") } }
        }
        assertTrue(sessionDirectories().isEmpty())
    }

    private fun sessionDirectories() = File(temporary.root, "wifi-index-sessions").listFiles().orEmpty().filter { it.isDirectory }
}
