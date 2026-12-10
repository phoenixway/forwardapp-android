package com.romankozak.forwardappmobile.features.sync

import com.romankozak.forwardappmobile.sync.datasource.SnapshotMergeCount
import com.romankozak.forwardappmobile.sync.datasource.SnapshotMergeOperation
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.annotations.SerializedName
import com.romankozak.forwardappmobile.sync.WifiSnapshotMeasurement
import com.romankozak.forwardappmobile.sync.WifiSnapshotPhase
import com.romankozak.forwardappmobile.sync.datasource.SnapshotMergeStep

internal const val MAX_SYNC_DIAGNOSTICS_BYTES = 1_048_576L
internal const val SYNC_DIAGNOSTICS_PATH = "/diagnostics/sync"

/** Diagnostic metadata only; never a backup and never an importable sync payload. */
data class SyncDiagnosticsDump(
    @SerializedName("createdAt") val createdAt: Long,
    @SerializedName("appVersion") val appVersion: String,
    @SerializedName("androidVersion") val androidVersion: String,
    @SerializedName("device") val device: String,
    @SerializedName("events") val events: List<WifiSyncEvent>,
    @SerializedName("formatVersion") val formatVersion: Int = 1,
    @SerializedName("kind") val kind: String = "forwardapp-sync-diagnostics",
)

internal fun encodeSyncDiagnostics(dump: SyncDiagnosticsDump): String =
    GsonBuilder().setPrettyPrinting().create().toJson(dump)

/** Read only known fields, including on reports returned by a newer peer. */
internal fun decodeSyncDiagnostics(json: String): SyncDiagnosticsDump {
    require(json.toByteArray(Charsets.UTF_8).size <= MAX_SYNC_DIAGNOSTICS_BYTES) { "Дамп завеликий" }
    val raw = JsonParser.parseString(json).asJsonObject
    val root = if (!raw.has("kind") && raw.get("f")?.asString == "forwardapp-sync-diagnostics") {
        raw.normalizeCompactV1Report()
    } else {
        raw
    }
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

/** Builds that shipped the compact field names had a single v1 layout. */
private fun JsonObject.normalizeCompactV1Report(): JsonObject {
    val events = getAsJsonArray("e")
    require(events.size() <= 50) { "Забагато записів у дампі" }
    val root = expand(listOf("createdAt", "appVersion", "androidVersion", "device", "events", "kind"))
    root.addProperty("formatVersion", 1)
    val expandedEvents = JsonArray()
    for (element in events) {
        val event = element.asJsonObject
        val expanded = event.expand(listOf("id", "startedAt", "finishedAt", "peerName", "address",
            "mode", "stage", "outcome", "detail", "trace", "stages"))
        event.get("measurements")?.let { expanded.add("measurements", it) }
        event.getAsJsonArray("k")?.let { marks ->
            val expandedMarks = JsonArray()
            marks.take(16).forEach { expandedMarks.add(it.asJsonObject.expand(listOf("stage", "at"))) }
            expanded.add("stages", expandedMarks)
        }
        expandedEvents.add(expanded)
    }
    root.add("events", expandedEvents)
    return root
}

private fun JsonObject.expand(names: List<String>): JsonObject = JsonObject().also { expanded ->
    names.forEachIndexed { index, name ->
        get(('a' + index).toString())?.let { expanded.add(name, it) }
    }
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
                mergeStepMillis = if (phase == WifiSnapshotPhase.MERGE) entry.readMetrics("mergeStepMillis", SnapshotMergeStep.entries.map { it.code }) else null,
                mergeOperationMillis = if (phase == WifiSnapshotPhase.MERGE)
                    entry.readMetrics("mergeOperationMillis", SnapshotMergeOperation.entries.map { it.code }) else null,
                mergeCounts = if (phase == WifiSnapshotPhase.MERGE)
                    entry.readMetrics("mergeCounts", SnapshotMergeCount.entries.map { it.code }) else null,
            )
        }.getOrNull()
    }?.distinctBy { it.phase }

private fun JsonObject.readMetrics(field: String, allowed: List<String>): Map<String, Long>? {
    val metrics = get(field)?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
    return allowed.mapNotNull { code ->
        val value = runCatching { metrics.get(code)?.asLong }.getOrNull() ?: return@mapNotNull null
        (code to value).takeIf { value >= 0 }
    }.toMap().takeUnless { it.isEmpty() }
}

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
