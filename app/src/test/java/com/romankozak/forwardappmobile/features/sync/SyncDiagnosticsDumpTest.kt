package com.romankozak.forwardappmobile.features.sync

import com.google.common.truth.Truth.assertThat
import com.romankozak.forwardappmobile.sync.WifiSnapshotMeasurement
import com.romankozak.forwardappmobile.sync.WifiSnapshotPhase
import org.junit.Test

class SyncDiagnosticsDumpTest {
    @Test fun `round trip preserves stage timing and safe stack without exception messages`() {
        val failure = IllegalStateException("secret-key private-task", IllegalArgumentException("private-json"))
        val trace = safeSyncStackTrace(failure)
        val event = WifiSyncEvent("id", 100, 300, "Phone B", "192.168.1.2:8080", "Вручну", "Злиття даних",
            "error", "Помилка", trace, listOf(WifiSyncStageMark("Злиття даних", 200)),
            listOf(WifiSnapshotMeasurement(WifiSnapshotPhase.MERGE, 100, 1024, 2)))
        val dump = SyncDiagnosticsDump(400, "1.0", "15", "Phone A", listOf(event))

        val json = encodeSyncDiagnostics(dump)

        assertThat(decodeSyncDiagnostics(json)).isEqualTo(dump)
        assertThat(trace).contains("IllegalStateException")
        assertThat(trace).contains("Caused by: java.lang.IllegalArgumentException")
        assertThat(trace).contains("SyncDiagnosticsDumpTest")
        listOf("secret-key", "private-task", "private-json").forEach { assertThat(json).doesNotContain(it) }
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
