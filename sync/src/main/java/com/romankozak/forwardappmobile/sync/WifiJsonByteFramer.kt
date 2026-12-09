package com.romankozak.forwardappmobile.sync

import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

data class WifiJsonSpan(val start: Long, val endExclusive: Long)

internal data class WifiJsonFramingLimits(
    val maxValueBytes: Long = 8L * 1024 * 1024,
    val maxTokenBytes: Int = 1024 * 1024,
    val maxDepth: Int = 64,
    val maxFields: Int = 4_000_000,
    val maxRows: Int = 400_000,
    val maxNodesPerValue: Int = 65_536,
    val maxEnvelopeFields: Int = 4_096,
    val maxEnvelopeNameBytes: Int = 1024 * 1024,
)

/** Frames array records in an immutable UTF-8 spool without retaining them. */
internal fun frameWifiJson(
    file: File,
    limits: WifiJsonFramingLimits = WifiJsonFramingLimits(),
    checkActive: () -> Unit = {},
    onField: (String, Char, WifiJsonSpan) -> Unit = { _, _, _ -> },
    onRow: (String, Int, WifiJsonSpan) -> Unit,
) {
    require(limits.maxValueBytes > 0 && limits.maxTokenBytes > 0 &&
        limits.maxDepth in 1..256 && limits.maxFields > 0 && limits.maxRows > 0 &&
        limits.maxNodesPerValue > 0 && limits.maxEnvelopeFields > 0 && limits.maxEnvelopeNameBytes > 0)
    file.inputStream().buffered().use { input ->
        WifiJsonByteFramer(input, limits, checkActive, onField, onRow).read()
    }
}

private class WifiJsonByteFramer(
    private val input: InputStream,
    private val limits: WifiJsonFramingLimits,
    private val checkActive: () -> Unit,
    private val onField: (String, Char, WifiJsonSpan) -> Unit,
    private val onRow: (String, Int, WifiJsonSpan) -> Unit,
) {
    private var next = input.read()
    private var offset = 0L
    private var valueEndLimit = Long.MAX_VALUE
    private var fieldCount = 0
    private var rowCount = 0
    private var envelopeNameBytes = 0L
    private var envelopeFields = 0
    private var nodesInValue = 0

    fun read() {
        checkActive()
        spaces()
        require(next == '{'.code)
        objectValue(1, root = true)
        spaces()
        require(next == -1) { "Trailing JSON content" }
    }

    private fun take(): Int {
        require(next != -1) { "Truncated JSON" }
        require(offset < valueEndLimit) { "JSON value exceeds byte limit" }
        val result = next
        next = input.read()
        offset++
        if ((offset and 0xffffL) == 0L) checkActive()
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
            require(++fieldCount <= limits.maxFields) { "Too many JSON fields" }
            val captureName = root || snapshot
            if (captureName) {
                require(++envelopeFields <= limits.maxEnvelopeFields) { "Too many envelope fields" }
            }
            val nameStart = offset
            val name = stringValue(captureName)
            require(offset - nameStart <= 4098) { "JSON property name exceeds staging limit" }
            if (captureName) {
                envelopeNameBytes += offset - nameStart
                require(envelopeNameBytes <= limits.maxEnvelopeNameBytes) { "Envelope names exceed byte limit" }
            }
            spaces()
            expect(':')
            spaces()
            val start = offset
            val kind = next.toChar()
            when {
                root && name == "snapshotBundle" && next == '{'.code ->
                    objectValue(depth + 1, snapshot = true)
                snapshot && next == '['.code -> arrayValue(depth + 1, name)
                else -> value(depth + 1)
            }
            if (snapshot) onField(name, kind, WifiJsonSpan(start, offset))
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
        val enclosingLimit = valueEndLimit
        if (enclosingLimit == Long.MAX_VALUE) {
            nodesInValue = 0
            valueEndLimit = offset + minOf(limits.maxValueBytes, Long.MAX_VALUE - offset)
        }
        require(++nodesInValue <= limits.maxNodesPerValue) { "JSON value exceeds node limit" }
        when (next) {
            '{'.code -> objectValue(depth)
            '['.code -> arrayValue(depth)
            '"'.code -> stringValue(false)
            't'.code -> literal("true")
            'f'.code -> literal("false")
            'n'.code -> literal("null")
            else -> number()
        }
        valueEndLimit = enclosingLimit
    }

    private fun stringValue(capture: Boolean): String {
        expect('"')
        val start = offset
        val bytes = if (capture) ByteArrayOutputStream() else null
        while (next != '"'.code) {
            val first = tokenByte(start, bytes)
            require(first >= 0x20) { "Control character in JSON string" }
            when {
                first == '\\'.code -> when (tokenByte(start, bytes)) {
                    '"'.code, '\\'.code, '/'.code, 'b'.code,
                    'f'.code, 'n'.code, 'r'.code, 't'.code -> Unit
                    'u'.code -> repeat(4) {
                        val hex = tokenByte(start, bytes)
                        require(hex in 48..57 || hex in 65..70 || hex in 97..102) { "Invalid Unicode escape" }
                    }
                    else -> error("Invalid JSON escape")
                }
                first >= 0x80 -> utf8Tail(first, start, bytes)
            }
        }
        expect('"')
        if (bytes == null) return ""
        val rawName = bytes.toString("UTF-8")
        return if ('\\' in rawName) JsonParser.parseString("\"$rawName\"").asString else rawName
    }

    private fun tokenByte(start: Long, bytes: ByteArrayOutputStream?): Int {
        require(offset - start < limits.maxTokenBytes) { "JSON token exceeds byte limit" }
        val result = take()
        bytes?.write(result)
        return result
    }

    // Reject overlong encodings, surrogate code points and values above U+10FFFF.
    private fun utf8Tail(first: Int, start: Long, bytes: ByteArrayOutputStream?) {
        val count = when (first) {
            in 0xc2..0xdf -> 1
            in 0xe0..0xef -> 2
            in 0xf0..0xf4 -> 3
            else -> error("Invalid UTF-8 leading byte")
        }
        val second = tokenByte(start, bytes)
        val valid = when (first) {
            0xe0 -> second in 0xa0..0xbf
            0xed -> second in 0x80..0x9f
            0xf0 -> second in 0x90..0xbf
            0xf4 -> second in 0x80..0x8f
            else -> second in 0x80..0xbf
        }
        require(valid) { "Invalid UTF-8 continuation" }
        repeat(count - 1) {
            require(tokenByte(start, bytes) in 0x80..0xbf) { "Invalid UTF-8 continuation" }
        }
    }

    private fun literal(word: String) {
        require(word.length <= limits.maxTokenBytes) { "JSON token exceeds byte limit" }
        word.forEach(::expect)
    }

    private fun number() {
        val start = offset
        if (next == '-'.code) tokenByte(start, null)
        digits(true, start)
        if (next == '.'.code) { tokenByte(start, null); digits(false, start) }
        if (next == 'e'.code || next == 'E'.code) {
            tokenByte(start, null)
            if (next == '+'.code || next == '-'.code) tokenByte(start, null)
            digits(false, start)
        }
    }

    private fun digits(first: Boolean, start: Long) {
        if (first && next == '0'.code) { tokenByte(start, null); return }
        require(next in 49..57 || !first && next in 48..57) { "Invalid JSON number" }
        while (next in 48..57) tokenByte(start, null)
    }

    private fun depth(value: Int) {
        require(value <= limits.maxDepth) { "JSON nesting exceeds limit" }
    }
}
