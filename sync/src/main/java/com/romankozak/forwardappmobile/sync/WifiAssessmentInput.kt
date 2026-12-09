package com.romankozak.forwardappmobile.sync

import com.google.gson.Gson
import com.google.gson.TypeAdapter
import com.google.gson.reflect.TypeToken
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationAssessmentEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationAssessmentRevisionEntity
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.sync.datasource.IndexedAssessmentRevisions
import java.io.File
import java.io.RandomAccessFile

private const val CURRENT = "orientationAssessments"
private const val HISTORY = "orientationAssessmentRevisions"

/** Older envelopes and Desktop inputs retain their existing resolver. No DTO or row is decoded here. */
internal fun hasWifiAssessmentArray(file: File): Boolean {
    requireWifiSnapshotSize(file.length())
    JsonReader(file.bufferedReader()).use { json ->
        json.beginObject()
        while (json.hasNext()) {
            if (json.nextName() != "snapshotBundle" || json.peek() != JsonToken.BEGIN_OBJECT) {
                json.skipValue()
                continue
            }
            json.beginObject()
            while (json.hasNext()) {
                val field = json.nextName()
                if ((field == CURRENT || field == HISTORY) && json.peek() == JsonToken.BEGIN_ARRAY) return true
                json.skipValue()
            }
            json.endObject()
        }
        return false
    }
}

private open class IndexedRows<T : Any>(
    val index: WifiStagedIndex,
    val field: String,
    private val input: RandomAccessFile,
    private val gson: Gson,
    private val type: Class<T>,
) : AbstractList<T>() {
    override val size = index.field(field)?.rowCount ?: 0

    protected fun decode(row: StagedRow): T {
        val bytes = ByteArray(Math.toIntExact(row.span.endExclusive - row.span.start))
        input.seek(row.span.start)
        input.readFully(bytes)
        return requireNotNull(bytes.inputStream().reader(Charsets.UTF_8).use { gson.fromJson(it, type) })
    }

    override fun get(index: Int): T {
        if (index !in indices) throw IndexOutOfBoundsException()
        return decode(this.index.rows(field, index - 1, limit = 1).single())
    }

    override fun iterator(): Iterator<T> = sequence {
        var ordinal = -1
        while (ordinal + 1 < size) {
            val page = index.rows(field, ordinal)
            check(page.isNotEmpty()) { "Missing staged rows" }
            for (row in page) {
                yield(decode(row))
                ordinal = row.ordinal
            }
        }
    }.iterator()
}

private class IndexedHistory(index: WifiStagedIndex, input: RandomAccessFile, gson: Gson) :
    IndexedRows<OrientationAssessmentRevisionEntity>(index, HISTORY, input, gson, OrientationAssessmentRevisionEntity::class.java),
    IndexedAssessmentRevisions {
    override fun lastRevision(id: String) = index.rows(field, key = id, limit = 1, descending = true).firstOrNull()?.let(::decode)
    override fun uniqueRevision(id: String) = index.rows(field, key = id, limit = 2).singleOrNull()?.let(::decode)
}

/** A read-only Gson adapter. null and absent retain their original DTO meanings. */
private fun <T> listAdapter(rows: List<T>): TypeAdapter<List<T>> = object : TypeAdapter<List<T>>() {
    override fun read(input: JsonReader): List<T> {
        require(input.peek() == JsonToken.BEGIN_ARRAY)
        input.skipValue()
        return rows
    }
    override fun write(out: JsonWriter, value: List<T>) = throw UnsupportedOperationException()
}.nullSafe()

internal fun decodeIndexedAssessmentEnvelope(
    file: File, input: RandomAccessFile, index: WifiStagedIndex, gson: Gson,
): SnapshotBundle {
    val current = IndexedRows(index, CURRENT, input, gson, OrientationAssessmentEntity::class.java)
    val history = IndexedHistory(index, input, gson)
    val readerGson = gson.newBuilder()
        .registerTypeAdapter(TypeToken.getParameterized(List::class.java, OrientationAssessmentEntity::class.java).type, listAdapter(current))
        .registerTypeAdapter(TypeToken.getParameterized(List::class.java, OrientationAssessmentRevisionEntity::class.java).type, listAdapter(history))
        .create()
    val bundle = decodeInspectedWifiEnvelope(file, readerGson, WifiSnapshotHeader(index.baseVersion))
    if (index.field(CURRENT)?.leadingToken == '[') check(bundle.orientationAssessments === current)
    if (index.field(HISTORY)?.leadingToken == '[') check(bundle.orientationAssessmentRevisions === history)
    return bundle
}
