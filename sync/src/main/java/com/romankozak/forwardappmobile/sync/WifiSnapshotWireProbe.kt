package com.romankozak.forwardappmobile.sync

import com.google.gson.JsonParser
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.Reader

/** Check the same export shape as the backup guards using at most one record at a time. */
internal fun verifyWifiSnapshotWire(source: Reader) {
    val reader = JsonReader(source)
    reader.beginObject()
    var foundSnapshot = false
    while (reader.hasNext()) {
        if (reader.nextName() == "snapshotBundle") {
            check(!foundSnapshot) { "Duplicate snapshotBundle" }
            verifySnapshotFields(reader)
            foundSnapshot = true
        } else {
            reader.skipValue()
        }
    }
    reader.endObject()
    check(foundSnapshot && reader.peek() == JsonToken.END_DOCUMENT) { "Missing or incomplete snapshotBundle" }
}

private fun verifySnapshotFields(reader: JsonReader) {
    reader.beginObject()
    while (reader.hasNext()) {
        val name = reader.nextName()
        when {
            reader.peek() == JsonToken.BEGIN_ARRAY -> {
                reader.beginArray()
                var checkedShape = false
                while (reader.hasNext()) {
                    when {
                        name == "dayThemeAssignmentDocuments" -> {
                            val document = JsonParser.parseReader(reader)
                            if (!checkedShape && document.isJsonObject) {
                                SnapshotBackupWireGuard.requireStableRecord(document.asJsonObject)
                                checkedShape = true
                            }
                            CanonicalDayThemeImportGate.requireCompleteAssignmentDocument(document)
                        }
                        !checkedShape && reader.peek() == JsonToken.BEGIN_OBJECT -> {
                            SnapshotBackupWireGuard.requireStableRecord(JsonParser.parseReader(reader).asJsonObject)
                            checkedShape = true
                        }
                        else -> reader.skipValue()
                    }
                }
                reader.endArray()
            }
            name in setOf("bigPicturePresentation", "groupScopeCoverage") && reader.peek() == JsonToken.BEGIN_OBJECT ->
                SnapshotBackupWireGuard.requireStableRecord(JsonParser.parseReader(reader).asJsonObject)
            else -> reader.skipValue()
        }
    }
    reader.endObject()
}
