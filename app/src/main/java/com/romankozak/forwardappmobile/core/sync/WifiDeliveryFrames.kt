package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.sync.WifiDeliveryDirection
import com.romankozak.forwardappmobile.sync.WifiDeliveryManifest
import com.romankozak.forwardappmobile.sync.WifiDeliveryReceipt
import com.romankozak.forwardappmobile.sync.requireWifiSnapshotSize
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** One request and one receipt under the direction negotiated on the same authenticated socket. */
internal object WifiDeliveryFrames {
    private const val BODY = 0x46414231 // FAB1
    private const val RECEIPT = 0x46415231 // FAR1

    suspend fun send(output: DataOutputStream, manifest: WifiDeliveryManifest, body: File) {
        val length = body.length().also(::requireWifiSnapshotSize)
        output.writeInt(BODY)
        writeManifest(output, manifest)
        output.writeLong(length)
        body.inputStream().use { copyExactly(it, output, length) }
        output.flush()
    }

    suspend fun receive(
        input: DataInputStream,
        direction: WifiDeliveryDirection,
        store: WifiDeliveryStore,
        directory: File,
        apply: suspend (File) -> Unit,
    ): WifiDeliveryReceipt {
        require(input.readInt() == BODY) { "Expected frozen body frame" }
        val manifest = readManifest(input, direction)
        val length = input.readLong().also(::requireWifiSnapshotSize)
        return store.receiveStream(manifest, directory, stage = { incoming ->
            incoming.outputStream().use { copyExactly(input, it, length) }
        }, apply = apply)
    }

    fun writeReceipt(output: DataOutputStream, receipt: WifiDeliveryReceipt) {
        output.writeInt(RECEIPT)
        writeManifest(output, receipt.manifest)
        output.flush()
    }

    fun readReceipt(input: DataInputStream, direction: WifiDeliveryDirection): WifiDeliveryReceipt {
        require(input.readInt() == RECEIPT) { "Expected committed receipt frame" }
        return WifiDeliveryReceipt(readManifest(input, direction))
    }

    private fun writeManifest(output: DataOutputStream, manifest: WifiDeliveryManifest) {
        // Pair, generations and coverage are already fixed by this connection's epoch.
        output.writeUTF(manifest.direction.epoch)
        output.writeUTF(manifest.transferId)
        output.writeLong(manifest.fromExclusive ?: -1L)
        output.writeLong(manifest.throughInclusive)
        output.writeUTF(manifest.sha256)
    }

    private fun readManifest(input: DataInputStream, direction: WifiDeliveryDirection): WifiDeliveryManifest {
        require(input.readUTF() == direction.epoch) { "Unmatched delivery epoch" }
        val id = input.readUTF()
        val start = input.readLong()
        return WifiDeliveryManifest(direction, id, start.takeUnless { it == -1L }, input.readLong(), input.readUTF())
    }

    private suspend fun copyExactly(input: InputStream, output: OutputStream, length: Long) {
        var remaining = length
        val buffer = ByteArray(64 * 1024)
        while (remaining > 0) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
            if (read < 0) throw EOFException("Truncated frozen transfer")
            output.write(buffer, 0, read)
            remaining -= read
        }
    }
}
