package com.romankozak.forwardappmobile.sync

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WifiSnapshotEnvelopeReaderTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun readsBothNumericAndConversionVersionsWithBaseAfterMarker() {
        val inputs = listOf(
            """{"snapshotBundle":{"snapshotVersion":2}}""",
            """{"snapshotBundle":{"snapshotVersion":"semantic-subject-conversion/1","managedSubjectConversions":[],"canonicalSnapshotBaseVersion":2}}""",
        )
        inputs.forEach { text ->
            val file = temporary.newFile().apply { writeText(text) }
            val snapshot = readWifiSnapshotEnvelope(file, Gson())
            assertNotNull(snapshot)
            assertEquals(2, snapshot!!.version)
        }
        val raw = temporary.newFile().apply { writeText("""{"snapshotVersion":2}""") }
        assertNull(readWifiSnapshotEnvelope(raw, Gson()))
    }

    @Test fun rejectsWrongGenerationLegacyRecurrenceAndIncompleteThemePresence() {
        val snapshots = listOf(
            """{"snapshotVersion":"semantic-subject-conversion/1","managedSubjectConversions":[{"formatVersion":4}],"canonicalSnapshotBaseVersion":2}""",
            """{"snapshotVersion":"semantic-subject-conversion/1","managedSubjectConversions":[]}""",
            """{"snapshotVersion":2,"managedSubjectConversions":[{"formatVersion":1}]}""",
            """{"snapshotVersion":2,"dayTasks":[{"id":"task","recurringTaskId":"legacy"}]}""",
            """{"snapshotVersion":2,"themeDefinitions":[],"dayThemes":[]}""",
        )
        snapshots.forEach { text ->
            val file = temporary.newFile().apply { writeText("""{"snapshotBundle":$text}""") }
            assertThrows(IllegalArgumentException::class.java) { readWifiSnapshotEnvelope(file, Gson()) }
        }
    }
}
