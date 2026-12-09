package com.romankozak.forwardappmobile.sync

import com.google.gson.JsonParser
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

internal data class WifiJsonSpan(val start: Long, val endExclusive: Long)

internal data class WifiJsonFramingLimits(
    val maxValueBytes: Long = 8L * 1024 * 1024,
    val maxTokenBytes: Int = 1024 * 1024,
    val maxDepth: Int = 64,
    val maxFields: Int = 200_000,
    val maxRows: Int = 200_000,
)

/** Frames array records in an immutable UTF-8 spool without retaining them. */
internal fun frameWifiJson(
    file: File,
    limits: WifiJsonFramingLimits = WifiJsonFramingLimits(),
    onRow: (String, Int, WifiJsonSpan) -> Unit,
) {
    require(limits.maxValueBytes > 0 && limits.maxTokenBytes > 0 &&
        limits.maxDepth > 0 && limits.maxFields > 0 && limits.maxRows > 0)
    file.inputStream().buffered().use { input ->
        WifiJsonByteFramer(input, limits, onRow).read()
    }
}

private class WifiJsonByteFramer(
    private val input: InputStream,
    private val limits: WifiJsonFramingLimits,
    private val onRow: (String, Int, WifiJsonSpan) -> Unit,
) {
    private var next = input.read()
    private var offset = 0L
    private var fieldCount = 0
    private var rowCount = 0

    fun read() {
        spaces()
        require(next == '{'.code)
        objectValue(1, root = true)
        spaces()
        require(next == -1) { "Trailing JSON content" }
    }

    private fun take(): Int {
        require(next != -1) { "Truncated JSON" }
        val result = next
        next = input.read()
        offset++
        return result
    }

    private fun expect(char: Char) {
        require(take() == char.code) { "Malformed JSON" }
    }

    private fun spaces() {
        while (next == 32 || next == 9 || next == 10 || next == 13) take()
    }

    private fun objectValue(depth: Int, root: Boolean = false, snapshot: Boolean = false) {
        depth(depth)
        expect('{')
        spaces()
        if (next == '}'.code) { take(); return }
        while (true) {
            val name = stringValue(root || snapshot)
            require(++fieldCount <= limits.maxFields) { "Too many JSON fields" }
            spaces()
            expect(':')
            spaces()
            when {
                root && name == "snapshotBundle" && next == '{'.code ->
                    objectValue(depth + 1, snapshot = true)
                snapshot && next == '['.code -> arrayValue(depth + 1, name)
                else -> value(depth + 1)
            }
            spaces()
            when (take()) {
                ','.code -> {
                    spaces()
                    require(next == '"'.code) { "Trailing JSON object comma" }
                }
                '}'.code -> return
                else -> error("Malformed JSON object")
            }
        }
    }

    private fun arrayValue(depth: Int, field: String? = null) {
        depth(depth)
        expect('[')
        spaces()
        if (next == ']'.code) { take(); return }
        var ordinal = 0
        while (true) {
            val start = offset
            value(depth + 1)
            if (field != null) {
                require(++rowCount <= limits.maxRows) { "Too many JSON rows" }
                onRow(field, ordinal++, WifiJsonSpan(start, offset))
            }
            spaces()
            when (take()) {
                ','.code -> {
                    spaces()
                    require(next != ']'.code) { "Trailing JSON array comma" }
                }
                ']'.code -> return
                else -> error("Malformed JSON array")
            }
        }
    }

    private fun value(depth: Int) {
        depth(depth)
        val start = offset
        when (next) {
            '{'.code -> objectValue(depth)
            '['.code -> arrayValue(depth)
            '"'.code -> stringValue(false)
            't'.code -> literal("true")
            'f'.code -> literal("false")
            'n'.code -> literal("null")
            else -> number()
        }
        require(offset - start <= limits.maxValueBytes) { "JSON value exceeds byte limit" }
    }

    private fun stringValue(capture: Boolean): String {
        expect('"')
        val bytes = if (capture) java.io.ByteArrayOutputStream() else null
        val utf8 = if (!capture) java.io.ByteArrayOutputStream() else null
        var length = 0
        while (true) {
            val char = take()
            if (char == '"'.code) break
            require(char >= 32) { "Control character in JSON string" }
            require(++length <= limits.maxTokenBytes) { "JSON token exceeds byte limit" }
            bytes?.write(char)
            utf8?.write(char)
            if (char == '\\'.code) {
                val escaped = take()
                require(++length <= limits.maxTokenBytes) { "JSON token exceeds byte limit" }
                bytes?.write(escaped)
                utf8?.write(escaped)
                when (escaped) {
                    '"'.code, '\\'.code, '/'.code, 'b'.code, 'f'.code,
                    'n'.code, 'r'.code, 't'.code -> Unit
                    'u'.code -> repeat(4) {
                        val hex = take()
                        require(hex in 48..57 || hex in 65..70 || hex in 97..102)
                        require(++length <= limits.maxTokenBytes) { "JSON token exceeds byte limit" }
                        bytes?.write(hex)
                        utf8?.write(hex)
                    }
                    else -> error("Invalid JSON escape")
                }
            }
        }
        val raw = bytes?.toByteArray() ?: utf8!!.toByteArray()
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val decoded = decoder.decode(ByteBuffer.wrap(raw)).toString()
        return if (capture) JsonParser.parseString("\"$decoded\"").asString else ""
    }

    private fun literal(word: String) {
        word.forEach(::expect)
    }

    private fun number() {
        if (next == '-'.code) take()
        digits(true)
        if (next == '.'.code) { take(); digits(false) }
        if (next == 'e'.code || next == 'E'.code) {
            take()
            if (next == '+'.code || next == '-'.code) take()
            digits(false)
        }
    }

    private fun digits(first: Boolean) {
        if (first && next == '0'.code) { take(); return }
        require(next in 49..57 || !first && next in 48..57) { "Invalid JSON number" }
        while (next in 48..57) take()
    }

    private fun depth(value: Int) {
        require(value <= limits.maxDepth) { "JSON nesting exceeds limit" }
    }
}
