package com.romankozak.forwardappmobile.core.sync

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import org.junit.Assert.*
import org.junit.Test

class WifiNegotiationHeaderTest {
    private val capability = 1 shl 28
    private val current = WifiNegotiationHeader(4, capability, RECOVERABLE_WORKSPACE_COVERAGE)

    private fun bytes(header: WifiNegotiationHeader, local: Int = capability): ByteArray =
        ByteArrayOutputStream().also { header.write(DataOutputStream(it), local) }.toByteArray()

    @Test fun roomRequiresExactCoverageBeforeReadingEpoch() {
        val data = bytes(current)
        assertEquals(16, data.size)
        val input = DataInputStream(data.inputStream())
        current.verify(input, capability)
        assertEquals(0, input.available())
        val other = WifiNegotiationHeader(4, capability, RECOVERABLE_WORKSPACE_COVERAGE + 1)
        val failure = runCatching { current.verify(DataInputStream(bytes(other).inputStream()), capability) }
        assertEquals("Incompatible Room coverage", failure.exceptionOrNull()?.message)
    }

    @Test fun oldRoomHeaderAndNewRoomHeaderRejectEachOtherEvenWithSameCapability() {
        val old = WifiNegotiationHeader(4, capability)
        assertEquals(12, bytes(old).size)
        for ((a, b) in listOf(old to current, current to old)) {
            val failure = runCatching { a.verify(DataInputStream(bytes(b).inputStream()), capability) }
            assertEquals("Unsupported negotiation format", failure.exceptionOrNull()?.message)
        }
    }

    @Test fun legacyModesKeepTheirOriginalThreeWords() {
        for ((mode, bit) in listOf(0 to 8, 2 to 8, 6 to 8, 4 to 256)) {
            val header = WifiNegotiationHeader(mode, bit)
            val input = DataInputStream(bytes(header, bit or capability).inputStream())
            assertEquals(0x4641574e, input.readInt())
            assertEquals(1, input.readInt())
            assertEquals(bit or mode, input.readInt())
            assertEquals(0, input.available())
        }
    }
}
