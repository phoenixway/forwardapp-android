package com.romankozak.forwardappmobile.sync

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.requireValidCanonicalDayThemePayload
import com.romankozak.forwardappmobile.core.data.models.sync.validateSubjectConversionGeneration
import java.io.File
import java.io.Reader

/** Inspect raw fields in one pass, then decode directly into the canonical DTO on a second pass. */
internal fun readWifiSnapshotEnvelope(file: File, gsonWithoutTreeAdapter: Gson): SnapshotBundle? {
    val header = file.bufferedReader(Charsets.UTF_8).use(::inspectWifiEnvelope) ?: return null
    return decodeInspectedWifiEnvelope(file, gsonWithoutTreeAdapter, header)
}

internal fun decodeInspectedWifiEnvelope(file: File, gsonWithoutTreeAdapter: Gson, header: WifiSnapshotHeader): SnapshotBundle {
    val snapshot: SnapshotBundle = ConversionVersionReader(file.bufferedReader(Charsets.UTF_8), header).use { reader ->
        reader.beginObject()
        while (reader.hasNext()) {
            if (reader.nextName() == "snapshotBundle") {
                return@use requireNotNull(gsonWithoutTreeAdapter.fromJson<SnapshotBundle>(reader, SnapshotBundle::class.java))
            }
            reader.skipValue()
        }
        error("Missing snapshotBundle")
    }
    requireValidCanonicalDayThemePayload(snapshot)
    return snapshot
}

internal data class WifiSnapshotHeader(val baseVersion: Int?)

internal fun inspectWifiEnvelope(source: Reader): WifiSnapshotHeader? {
    val reader = JsonReader(source)
    reader.beginObject()
    var header: WifiSnapshotHeader? = null
    var seenSnapshot = false
    while (reader.hasNext()) {
        when (val field = reader.nextName()) {
            "snapshotBundle" -> {
                require(!seenSnapshot) { "Duplicate snapshotBundle" }
                seenSnapshot = true
                if (reader.peek() == JsonToken.NULL) reader.nextNull() else header = inspectWifiSnapshot(reader)
            }
            "backupSchemaVersion" -> {
                if (reader.peek() == JsonToken.NULL) reader.nextNull() else reader.nextInt()
            }
            else -> inspectNonSnapshotField(reader, field)
        }
    }
    reader.endObject()
    require(reader.peek() == JsonToken.END_DOCUMENT) { "Unexpected content after Wi-Fi snapshot" }
    return header
}

private fun inspectNonSnapshotField(reader: JsonReader, name: String) {
    if (reader.peek() == JsonToken.BEGIN_ARRAY) {
        reader.beginArray()
        while (reader.hasNext()) {
            require(name != "recurringTasks") { "Legacy TASK recurrence-v1 payload is not supported" }
            val value = JsonParser.parseReader(reader)
            if (name == "dayTasks" && value.isJsonObject) requireNoLegacyTaskOccurrenceMarkers(value.asJsonObject, name)
            requireNoLegacyTaskRecurrenceV1(value)
        }
        reader.endArray()
    } else {
        requireNoLegacyTaskRecurrenceV1(JsonParser.parseReader(reader))
    }
}

private fun inspectWifiSnapshot(reader: JsonReader): WifiSnapshotHeader {
    val fields = mutableSetOf<String>()
    var version: JsonElement? = null
    var legacyVersion: JsonElement? = null
    var base: JsonElement? = null
    var conversionRows: Int? = null
    val formats = mutableSetOf<Int>()
    val themeFields = setOf("themeDefinitions", "dayThemes", "dayThemeAssignmentDocuments")
    val presentThemes = mutableSetOf<String>()
    reader.beginObject()
    while (reader.hasNext()) {
        val name = reader.nextName()
        require(fields.add(name)) { "Duplicate Wi-Fi snapshot field" }
        val token = reader.peek()
        if (name in themeFields) {
            require(token == JsonToken.BEGIN_ARRAY) { "Malformed canonical Day Themes payload" }
            presentThemes.add(name)
        }
        when {
            name == "snapshotVersion" -> version = JsonParser.parseReader(reader)
            name == "version" -> legacyVersion = JsonParser.parseReader(reader)
            name == "canonicalSnapshotBaseVersion" -> base = JsonParser.parseReader(reader)
            name == "managedSubjectConversions" && token == JsonToken.NULL -> reader.nextNull()
            token == JsonToken.BEGIN_ARRAY -> {
                val rows = inspectWifiRecords(reader, name, formats)
                if (name == "managedSubjectConversions") conversionRows = rows
            }
            name == "managedSubjectConversions" -> error("Conversion history must be an array")
            name == "bigPicturePresentation" || name == "groupScopeCoverage" -> {
                val record = JsonParser.parseReader(reader)
                if (record.isJsonObject) SnapshotBackupWireGuard.requireStableRecord(record.asJsonObject)
                requireNoLegacyTaskRecurrenceV1(record)
            }
            else -> inspectNonSnapshotField(reader, name)
        }
    }
    reader.endObject()
    require(presentThemes.isEmpty() || presentThemes == themeFields) { "Incomplete canonical Day Themes payload" }
    val wireVersion = version ?: legacyVersion
    val marker = wireVersion?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
    val decodedBase = validateSubjectConversionGeneration(
        marker, base, conversionRows != null, (conversionRows ?: 0) > 0, formats,
    )
    // Both names bind the same DTO field. Avoid a second name masking a verified generation.
    require(version == null || legacyVersion == null) { "Duplicate snapshot version" }
    return WifiSnapshotHeader(decodedBase)
}

private fun inspectWifiRecords(reader: JsonReader, field: String, formats: MutableSet<Int>): Int {
    reader.beginArray()
    var checkedShape = false
    var count = 0
    while (reader.hasNext()) {
        require(field != "recurringTasks") { "Legacy TASK recurrence-v1 payload is not supported" }
        val value = JsonParser.parseReader(reader)
        if (value.isJsonObject && !checkedShape) {
            SnapshotBackupWireGuard.requireStableRecord(value.asJsonObject)
            checkedShape = true
        }
        when (field) {
            "dayThemeAssignmentDocuments" -> CanonicalDayThemeImportGate.requireCompleteAssignmentDocument(value)
            "dayTasks" -> if (value.isJsonObject) requireNoLegacyTaskOccurrenceMarkers(value.asJsonObject, field)
            "managedSubjectConversions" -> value.asJsonObject.get("formatVersion")?.asInt?.takeIf { it == 2 || it == 4 }?.let(formats::add)
        }
        requireNoLegacyTaskRecurrenceV1(value)
        count++
    }
    reader.endArray()
    return count
}

private class ConversionVersionReader(source: Reader, private val header: WifiSnapshotHeader) : JsonReader(source) {
    override fun nextInt(): Int {
        val base = header.baseVersion
        if (base != null && (path == "$.snapshotBundle.snapshotVersion" || path == "$.snapshotBundle.version")) {
            nextString()
            return base
        }
        return super.nextInt()
    }
}
