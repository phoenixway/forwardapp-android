package com.romankozak.forwardappmobile.features.sync

import com.google.common.truth.Truth.assertThat
import com.romankozak.forwardappmobile.sync.WifiSnapshotMeasurement
import com.romankozak.forwardappmobile.sync.WifiSnapshotPhase
import org.junit.Test

class SyncDiagnosticsDumpTest {
    @Test fun `merge metrics retain only known nonnegative counters and durations`() {
        val report = """
            {"kind":"forwardapp-sync-diagnostics","formatVersion":1,"createdAt":1,
             "appVersion":"test","androidVersion":"test","device":"test","events":[
                {"id":"event","startedAt":1,"peerName":"test","address":"test","mode":"Manual","stage":"Merge","outcome":"success",
                 "measurements":[{"phase":"merge","durationMs":100,"peakJavaHeapBytes":1024,"sampleCount":2,
                    "mergeOperationMillis":{"orientationPayload":32,"unknown":100,"dayTasks":-1},
                    "mergeCounts":{"revisionRows":0,"assessmentWinners":3,"unknown":3}}]}]}
        """.trimIndent()
        val measurement = decodeSyncDiagnostics(report).events.single().measurements!!.single()
        assertThat(measurement.mergeOperationMillis).isEqualTo(mapOf("orientationPayload" to 32L))
        assertThat(measurement.mergeCounts).isEqualTo(mapOf("revisionRows" to 0L, "assessmentWinners" to 3L))
    }

    @Test fun `round trip preserves stage timing and safe stack without exception messages`() {
        val failure = IllegalStateException("secret-key private-task", IllegalArgumentException("private-json"))
        val trace = safeSyncStackTrace(failure)
        val event = WifiSyncEvent("id", 100, 300, "Phone B", "192.168.1.2:8080", "Вручну", "Злиття даних",
            "error", "Помилка", trace, listOf(WifiSyncStageMark("Злиття даних", 200)),
            listOf(WifiSnapshotMeasurement(WifiSnapshotPhase.MERGE, 100, 1024, 2, mapOf("write" to 85L))))
        val dump = SyncDiagnosticsDump(400, "1.0", "15", "Phone A", listOf(event))

        val json = encodeSyncDiagnostics(dump)

        assertThat(decodeSyncDiagnostics(json)).isEqualTo(dump)
        assertThat(trace).contains("IllegalStateException")
        assertThat(trace).contains("Caused by: java.lang.IllegalArgumentException")
        assertThat(trace).contains("SyncDiagnosticsDumpTest")
        listOf("secret-key", "private-task", "private-json").forEach { assertThat(json).doesNotContain(it) }
    }

    @Test fun `accepts compact v1 release report and reexports canonical field names`() {
        val compact = """
            {"a":400,"b":"4.0.1-exp","c":"15","d":"Phone","e":[
                {"a":"id","b":100,"c":300,"d":"Peer","e":"192.168.1.2","f":"Вручну","g":"Злиття","h":"success",
                 "k":[{"a":"Злиття","b":150}],
                 "measurements":[{"phase":"merge","durationMs":100,"peakJavaHeapBytes":1024,"sampleCount":2}]}
            ],"f":"forwardapp-sync-diagnostics"}
        """.trimIndent()
        val dump = decodeSyncDiagnostics(compact)
        val event = dump.events.single()
        assertThat(event.stages).containsExactly(WifiSyncStageMark("Злиття", 150))
        assertThat(event.measurements).containsExactly(WifiSnapshotMeasurement(WifiSnapshotPhase.MERGE, 100, 1024, 2))
        val output = encodeSyncDiagnostics(dump)
        assertThat(output).contains("\"formatVersion\": 1")
        assertThat(output).contains("\"startedAt\": 100")
        assertThat(output).doesNotContain("\"a\":")
        assertThat(decodeSyncDiagnostics(output)).isEqualTo(dump)

        // Old on-device journal entries use the same compact event layout.
        val stored = com.google.gson.JsonParser.parseString(compact).asJsonObject.getAsJsonArray("e")[0]
        assertThat(com.google.gson.Gson().fromJson(stored, WifiSyncEvent::class.java)).isEqualTo(event)
    }

    @Test fun `backup unknown formats and oversized reports are rejected`() {
        assertThat(runCatching { decodeSyncDiagnostics("{\"backupSchemaVersion\":1}") }.isFailure).isTrue()
        val json = encodeSyncDiagnostics(SyncDiagnosticsDump(1, "1", "15", "Phone", emptyList()))
        assertThat(runCatching { decodeSyncDiagnostics(json.replace("\"formatVersion\": 1", "\"formatVersion\": 2")) }.isFailure).isTrue()
        assertThat(runCatching { decodeSyncDiagnostics(" ".repeat(MAX_SYNC_DIAGNOSTICS_BYTES.toInt() + 1)) }.isFailure).isTrue()
    }

    @Test fun `old journal records without trace or timings remain readable`() {
        val dump = SyncDiagnosticsDump(1, "1", "15", "Phone", listOf(
            WifiSyncEvent("old", 1, peerName = "Peer", address = "192.168.1.2", mode = "Вручну", stage = "Підключення"),
        ))
        val restored = decodeSyncDiagnostics(encodeSyncDiagnostics(dump))
        assertThat(restored.events.single().trace).isNull()
        assertThat(restored.events.single().stages).isNull()
        assertThat(restored.events.single().measurements).isNull()
    }

    @Test fun `unknown fields are not propagated into a shared report`() {
        val json = encodeSyncDiagnostics(SyncDiagnosticsDump(1, "1", "15", "Phone", emptyList()))
            .replaceFirst("{", "{\"peerKey\":\"injected-secret\",")
        assertThat(encodeSyncDiagnostics(decodeSyncDiagnostics(json))).doesNotContain("injected-secret")
    }
}
