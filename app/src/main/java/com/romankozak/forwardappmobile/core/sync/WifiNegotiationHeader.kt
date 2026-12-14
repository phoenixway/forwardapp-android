package com.romankozak.forwardappmobile.core.sync

import java.io.DataInputStream
import java.io.DataOutputStream

// Room coverage is an exact contract version, not another independent feature.
// Format 1 peers must reject format 2 before reading any epoch or body bytes.
internal class WifiNegotiationHeader(
    private val mode: Int,
    private val capability: Int,
    private val roomCoverage: Int? = null,
) {
    private val format = if (roomCoverage == null) 1 else 2

    fun write(output: DataOutputStream, local: Int) {
        output.writeInt(MAGIC)
        output.writeInt(format)
        output.writeInt((local and capability) or mode)
        if (roomCoverage != null) output.writeInt(roomCoverage)
    }

    fun verify(input: DataInputStream, local: Int) {
        require(input.readInt() == MAGIC && input.readInt() == format) { "Unsupported negotiation format" }
        val remote = input.readInt()
        require((remote and MODE_MASK) == mode) { "Incompatible exchange mode" }
        require((remote and local and capability) != 0) { "No common delivery capability" }
        if (roomCoverage != null) require(input.readInt() == roomCoverage) { "Incompatible Room coverage" }
    }

    private companion object {
        const val MAGIC = 0x4641574e // FAWN
        const val MODE_MASK = 6
    }
}
