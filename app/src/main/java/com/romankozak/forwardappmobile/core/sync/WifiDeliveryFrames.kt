package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.sync.WifiDeliveryDirection
import com.romankozak.forwardappmobile.sync.WifiDeliveryManifest
import com.romankozak.forwardappmobile.sync.WifiDeliveryReceipt
import com.romankozak.forwardappmobile.sync.WifiRoomCheckpointSnapshot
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
    private const val NEED_FULL = 0x46414631 // FAF1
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
        return receiveContent(input, manifest, store, directory, apply)
    }

    private suspend fun receiveContent(
        input: DataInputStream, manifest: WifiDeliveryManifest, store: WifiDeliveryStore,
        directory: File, apply: (suspend (File) -> Unit)? = null, full: WifiRoomCheckpointSnapshot? = null,
    ): WifiDeliveryReceipt {
        val length = input.readLong().also(::requireWifiSnapshotSize)
        return store.receiveStream(manifest, directory, stage = { incoming ->
            incoming.outputStream().use { copyExactly(input, it, length) }
        }, apply = apply, full = full)
    }

    /** At most one replacement on this authenticated connection. No exception-based retry of full images. */
    suspend fun receiveRecoverable(
        input: DataInputStream, output: DataOutputStream, direction: WifiDeliveryDirection,
        store: WifiDeliveryStore, directory: File, full: WifiRoomCheckpointSnapshot,
    ): WifiDeliveryReceipt {
        require(direction.coverageVersion == RECOVERABLE_WORKSPACE_COVERAGE)
        require(input.readInt() == BODY)
        val manifest = readManifest(input, direction)
        if (manifest.isFullRoomImage) return receiveContent(input, manifest, store, directory, full = full)
        require(manifest.fromExclusive != null) { "First checkpoint requires a full Room image" }
        try {
            return receiveContent(input, manifest, store, directory, store::applyWorkspaceOwners)
        } catch (limit: WorkspaceFullRequired) {
            // The apply transaction rolled back. Fence this exact transfer before replying.
            store.rejectForFull(manifest)
            output.writeInt(NEED_FULL)
            writeManifest(output, manifest)
            output.flush()
        }
        require(input.readInt() == BODY)
        val retry = readManifest(input, direction)
        require(retry.isFullRoomImage && retry.fromExclusive == manifest.fromExclusive &&
            retry.throughInclusive >= manifest.throughInclusive) { "Invalid full replacement" }
        return receiveContent(input, retry, store, directory, full = full)
    }

    suspend fun sendRecoverable(
        input: DataInputStream, output: DataOutputStream, manifest: WifiDeliveryManifest,
        store: WifiDeliveryStore, directory: File, full: WifiRoomCheckpointSnapshot,
    ): WifiDeliveryReceipt {
        val direction = manifest.direction
        require(direction.coverageVersion == RECOVERABLE_WORKSPACE_COVERAGE)
        store.withFrozenBody(manifest, directory) { send(output, manifest, it) }
        val response = input.readInt()
        require(response == NEED_FULL || response == RECEIPT) { "Unexpected Workspace delivery response" }
        require(readManifest(input, direction) == manifest) { "Unmatched Workspace delivery response" }
        val receipt = if (response == NEED_FULL) {
            require(!manifest.isFullRoomImage)
            val replacement = store.replaceRejected(manifest, directory, full)
            store.withFrozenBody(replacement, directory) { send(output, replacement, it) }
            readReceipt(input, direction).also { require(it.manifest == replacement) }
        } else WifiDeliveryReceipt(manifest)
        require(store.acknowledge(receipt)) { "Pending transfer changed during full recovery" }
        return receipt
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
