package com.romankozak.forwardappmobile.sync

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WifiJsonByteFramerTest {
    private fun withJson(json: String, block: (File) -> Unit) {
        val file = File.createTempFile("wifi-framing-", ".json")
        try {
            file.writeText(json)
            block(file)
        } finally {
            file.delete()
        }
    }

    @Test fun spansAreExactAcrossUtf8EscapesAndNestedFields() {
        val json = """{"snapshotBundle":{"day\u0054asks":[ {"name":"Київ \"day\""} ,{"nested":[1,{"a":true}]}],"other":{"deep":[0]}}}"""
        withJson(json) { file ->
            val rows = mutableListOf<Triple<String, Int, WifiJsonSpan>>()
            frameWifiJson(file, onRow = { field, ordinal, span -> rows += Triple(field, ordinal, span) })
            assertEquals(listOf("dayTasks", "dayTasks"), rows.map { it.first })
            assertEquals(listOf(0, 1), rows.map { it.second })
            val bytes = file.readBytes()
            assertEquals(
                listOf("""{"name":"Київ \"day\""}""", """{"nested":[1,{"a":true}]}"""),
                rows.map { String(bytes.copyOfRange(it.third.start.toInt(), it.third.endExclusive.toInt())) },
            )
        }
    }

    @Test fun limitsAndMalformedInputFail() {
        val valid = """{"snapshotBundle":{"dayTasks":[{"x":"abc"}]}}"""
        withJson(valid) { file ->
            val span = mutableListOf<WifiJsonSpan>()
            frameWifiJson(file, onRow = { _, _, row -> span += row })
            val size = span.single().endExclusive - span.single().start
            frameWifiJson(file, WifiJsonFramingLimits(maxValueBytes = size), onRow = { _, _, _ -> })
            assertThrows(IllegalArgumentException::class.java) {
                frameWifiJson(file, WifiJsonFramingLimits(maxValueBytes = size - 1), onRow = { _, _, _ -> })
            }
            assertThrows(IllegalArgumentException::class.java) {
                frameWifiJson(file, WifiJsonFramingLimits(maxRows = 1, maxTokenBytes = 2), onRow = { _, _, _ -> })
            }
        }
        for (json in listOf("{} trailing", """{"snapshotBundle":{"x":[1,]}}""", """{"snapshotBundle":{"x":[{"a":1}]}""")) {
            withJson(json) { file ->
                assertThrows(Exception::class.java) { frameWifiJson(file, onRow = { _, _, _ -> }) }
            }
        }
    }

    @Test fun boundsApplyToUnknownValuesNumbersAndMalformedUtf8() {
        val limits = WifiJsonFramingLimits(maxNodesPerValue = 3, maxTokenBytes = 16)
        withJson("""{"snapshotBundle":{"unknown":[[0,1]]}}""") { file ->
            frameWifiJson(file, limits, onRow = { _, _, _ -> })
            file.writeText("""{"snapshotBundle":{"unknown":[[0,1,2]]}}""")
            assertThrows(IllegalArgumentException::class.java) {
                frameWifiJson(file, limits, onRow = { _, _, _ -> })
            }
            file.writeText("""{"snapshotBundle":{"unknown":[12345678901234567]}}""")
            assertThrows(IllegalArgumentException::class.java) {
                frameWifiJson(file, limits, onRow = { _, _, _ -> })
            }
            file.writeBytes("""{"unknown":"X"}""".toByteArray().also { it[it.indexOf(88.toByte())] = 0xc0.toByte() })
            assertThrows(IllegalStateException::class.java) {
                frameWifiJson(file, limits, onRow = { _, _, _ -> })
            }
        }
    }

    @Test fun rowsAreDeliveredWithoutRetainingAnOffsetList() {
        val file = File.createTempFile("wifi-framing-many-", ".json")
        try {
            file.bufferedWriter().use { out ->
                out.write("""{"snapshotBundle":{"dayTasks":[""")
                repeat(10_000) { index ->
                    if (index > 0) out.write(",")
                    out.write("""{"n":$index}""")
                }
                out.write("]}}")
            }
            var count = 0
            frameWifiJson(file, onRow = { _, _, _ -> count++ })
            assertEquals(10_000, count)
        } finally {
            file.delete()
        }
    }
}
