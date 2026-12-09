package com.romankozak.forwardappmobile.features.sync

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.sync.WifiSnapshotMeasurement
import com.romankozak.forwardappmobile.sync.WifiSnapshotPhase

internal const val MAX_SYNC_DIAGNOSTICS_BYTES = 1_048_576L
internal const val SYNC_DIAGNOSTICS_PATH = "/diagnostics/sync"

/** Diagnostic metadata only; never a backup and never an importable sync payload. */
data class SyncDiagnosticsDump(
    val createdAt: Long,
    val appVersion: String,
    val androidVersion: String,
    val device: String,
    val events: List<WifiSyncEvent>,
    val formatVersion: Int = 1,
    val kind: String = "forwardapp-sync-diagnostics",
)

internal fun encodeSyncDiagnostics(dump: SyncDiagnosticsDump): String =
    GsonBuilder().setPrettyPrinting().create().toJson(dump)

/** Read only known fields, including on reports returned by a newer peer. */
internal fun decodeSyncDiagnostics(json: String): SyncDiagnosticsDump {
    require(json.toByteArray(Charsets.UTF_8).size <= MAX_SYNC_DIAGNOSTICS_BYTES) { "Дамп завеликий" }
    val root = JsonParser.parseString(json).asJsonObject
    require(root.text("kind") == "forwardapp-sync-diagnostics" && root.get("formatVersion")?.asInt == 1) {
        "Непідтримуваний формат діагностики"
    }
    val events = root.getAsJsonArray("events")
    require(events.size() <= 50) { "Забагато записів у дампі" }
    return SyncDiagnosticsDump(
        createdAt = root.get("createdAt").asLong,
        appVersion = root.text("appVersion"),
        androidVersion = root.text("androidVersion"),
        device = root.text("device"),
        events = events.map { element ->
            val event = element.asJsonObject
            WifiSyncEvent(
                id = event.text("id"), startedAt = event.get("startedAt").asLong,
                finishedAt = event.get("finishedAt")?.takeUnless { it.isJsonNull }?.asLong,
                peerName = event.text("peerName"), address = event.text("address"),
                mode = event.text("mode"), stage = event.text("stage"), outcome = event.text("outcome"),
                detail = event.optionalText("detail"), trace = event.optionalText("trace"),
                stages = event.getAsJsonArray("stages")?.take(16)?.map { mark ->
                    WifiSyncStageMark(mark.asJsonObject.text("stage"), mark.asJsonObject.get("at").asLong)
                },
                measurements = event.readMeasurements(),
            )
        },
    )
}

private fun JsonObject.readMeasurements(): List<WifiSnapshotMeasurement>? =
    get("measurements")?.takeIf { it.isJsonArray }?.asJsonArray?.take(3)?.mapNotNull { element ->
        runCatching {
            val entry = element.asJsonObject
            val phase = WifiSnapshotPhase.entries.first { it.code == entry.text("phase") }
            WifiSnapshotMeasurement(
                phase = phase,
                durationMs = entry.get("durationMs").asLong.also { require(it >= 0) },
                peakJavaHeapBytes = entry.get("peakJavaHeapBytes").asLong.also { require(it >= 0) },
                sampleCount = entry.get("sampleCount").asInt.also { require(it >= 2) },
            )
        }.getOrNull()
    }?.distinctBy { it.phase }

private fun JsonObject.text(name: String): String = get(name).asString.also {
    require(it.length <= 8_192) { "Некоректне поле діагностики" }
}

private fun JsonObject.optionalText(name: String): String? =
    get(name)?.takeUnless { it.isJsonNull }?.let { text(name) }

/** Exception messages may embed keys, SQL bindings, JSON or user content. Omit all messages. */
internal fun safeSyncStackTrace(error: Throwable): String = buildString {
    generateSequence(error) { it.cause }.take(4).forEachIndexed { index, cause ->
        if (index > 0) append("Caused by: ")
        append(cause.javaClass.name).append('\n')
        cause.stackTrace.take(20).forEach { frame -> append("    at ").append(frame).append('\n') }
    }
}.take(8_192)
