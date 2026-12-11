package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.sync.WifiDeliveryDirection
import com.romankozak.forwardappmobile.sync.WifiDeliveryReceiver
import java.io.DataInputStream
import java.io.DataOutputStream

internal enum class WifiCheckpointCommand(val code: Int) {
    SEND_BODY(1),
    RECOVERED(2),
    IDLE(3),
    REBASELINE(4),
    DELETION_EVIDENCE(5),
}

/** Control frames for one checkpoint round on its negotiated socket. */
internal object WifiCheckpointFrames {
    private const val CHECKPOINT = 0x46414331 // FAC1
    private const val COMMAND = 0x46414431 // FAD1
    private const val CONFIRMED = 0x46414B31 // FAK1

    fun writeCheckpoint(output: DataOutputStream, receiver: WifiDeliveryReceiver) {
        output.writeInt(CHECKPOINT)
        val receipt = receiver.lastReceipt
        if (receipt == null) {
            output.writeByte(0)
            output.writeUTF(receiver.direction.epoch)
            output.flush()
        } else {
            output.writeByte(1)
            WifiDeliveryFrames.writeReceipt(output, receipt)
        }
    }

    fun readCheckpoint(input: DataInputStream, direction: WifiDeliveryDirection): WifiDeliveryReceiver {
        require(input.readInt() == CHECKPOINT) { "Expected receiver checkpoint" }
        val receipt = when (input.readUnsignedByte()) {
            0 -> {
                require(input.readUTF() == direction.epoch) { "Unmatched checkpoint epoch" }
                null
            }
            1 -> WifiDeliveryFrames.readReceipt(input, direction)
            else -> throw IllegalArgumentException("Invalid checkpoint receipt flag")
        }
        return WifiDeliveryReceiver(direction, receipt)
    }

    fun writeCommand(output: DataOutputStream, command: WifiCheckpointCommand) {
        output.writeInt(COMMAND)
        output.writeByte(command.code)
        output.flush()
    }

    fun readCommand(input: DataInputStream): WifiCheckpointCommand {
        require(input.readInt() == COMMAND) { "Expected checkpoint command" }
        val code = input.readUnsignedByte()
        return requireNotNull(WifiCheckpointCommand.entries.find { it.code == code }) { "Unknown checkpoint command" }
    }

    fun writeConfirmed(output: DataOutputStream) {
        output.writeInt(CONFIRMED)
        output.flush()
    }

    fun requireConfirmed(input: DataInputStream) {
        require(input.readInt() == CONFIRMED) { "Expected checkpoint confirmation" }
    }
}
