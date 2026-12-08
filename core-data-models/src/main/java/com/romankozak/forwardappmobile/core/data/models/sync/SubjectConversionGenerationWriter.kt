package com.romankozak.forwardappmobile.core.data.models.sync

import com.google.gson.stream.JsonWriter
import java.io.Writer

/** Substitute the snapshot version token while the normal reflective adapter streams the records. */
internal class SubjectConversionGenerationWriter(
    private val target: JsonWriter,
    private val generation: String,
) : JsonWriter(UnusedWriter) {
    private var depth = 0
    private var isVersion = false
    var emittedVersion = false
        private set

    init {
        strictness = target.strictness
        formattingStyle = target.formattingStyle
        setHtmlSafe(target.isHtmlSafe)
        serializeNulls = target.serializeNulls
    }

    override fun beginArray(): JsonWriter = apply { depth++; target.beginArray() }
    override fun endArray(): JsonWriter = apply { target.endArray(); depth-- }
    override fun beginObject(): JsonWriter = apply { depth++; target.beginObject() }
    override fun endObject(): JsonWriter = apply { target.endObject(); depth-- }
    override fun name(name: String): JsonWriter = apply {
        isVersion = depth == 1 && name == "snapshotVersion"
        if (!isVersion) target.name(name)
    }
    override fun value(value: Long): JsonWriter = writeNumber(value)
    override fun value(value: Number?): JsonWriter = if (value == null) nullValue() else writeNumber(value)
    override fun value(value: Float): JsonWriter = writeNumber(value)
    override fun value(value: Double): JsonWriter = writeNumber(value)

    private fun writeNumber(value: Number): JsonWriter = apply {
        if (isVersion) {
            check(!emittedVersion) { "Duplicate snapshot version during export" }
            target.name("snapshotVersion").value(generation)
            target.name("canonicalSnapshotBaseVersion").value(value)
            isVersion = false
            emittedVersion = true
        } else {
            target.value(value)
        }
    }

    override fun value(value: String?): JsonWriter = apply { target.value(value) }
    override fun value(value: Boolean): JsonWriter = apply { target.value(value) }
    override fun value(value: Boolean?): JsonWriter = apply { target.value(value) }
    override fun nullValue(): JsonWriter = apply { target.nullValue() }
    override fun jsonValue(value: String?): JsonWriter = apply { target.jsonValue(value) }
    override fun flush() = target.flush()
    override fun close() = target.close()

    private object UnusedWriter : Writer() {
        override fun write(chars: CharArray, offset: Int, count: Int): Unit = error("Unforwarded JSON write")
        override fun flush() = Unit
        override fun close() = Unit
    }
}
