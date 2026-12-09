package com.romankozak.forwardappmobile.sync

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WifiStagedEnvelopeReaderTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun agreesWithExistingWireAdmissionOnCanonicalAndLegacyInputs() {
        fun bundle(fields: String) = """{"snapshotBundle":{$fields}}"""
        val cases = listOf(
            true to bundle(""""snapshotVersion":2"""),
            true to bundle(""""version":"semantic-subject-conversion/1","managedSubjectConversions":[],"canonicalSnapshotBaseVersion":2"""),
            true to bundle(""""extraRows":[{"recurringTasks":[]}]"""),
            false to bundle(""""snapshotVersion":2,"version":2"""),
            false to bundle(""""extra":[],"extra":null"""),
            false to """{"snapshotBundle":{},"snapshotBundle":null}""",
            false to """{"snapshotBundle":{},"settings":{"nested":{"recurringTasks":[{}]}}}""",
            false to bundle(""""dayTasks":[{"recurringTaskId":"x"}]"""),
            false to bundle(""""themeDefinitions":null,"dayThemes":[],"dayThemeAssignmentDocuments":[]"""),
            false to bundle(""""themeDefinitions":[],"dayThemes":[],"dayThemeAssignmentDocuments":[{}]"""),
            false to bundle(""""bigPicturePresentation":{"a":1,"b":2}"""),
            false to bundle(""""managedSubjectConversions":[{"formatVersion":4}],"snapshotVersion":"semantic-subject-conversion/1","canonicalSnapshotBaseVersion":2"""),
            false to """{"snapshotBundle":null}""",
            false to """{"snapshotVersion":2}""",
        )
        for ((expected, json) in cases) {
            val spool = temporary.newFile().apply { writeText(json) }
            val legacy = runCatching { readWifiSnapshotEnvelope(spool, Gson()) != null }.getOrDefault(false)
            assertEquals(json, expected, legacy)
            val staged = runCatching { indexWifiEnvelope(spool, onField = { _, _, _ -> }, onRow = { _, _, _ -> }) }
            assertEquals(json, legacy, staged.isSuccess)
        }
    }
}
