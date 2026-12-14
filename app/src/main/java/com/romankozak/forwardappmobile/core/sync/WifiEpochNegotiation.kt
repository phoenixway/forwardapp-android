package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.sync.WifiDeliveryManifest
import com.romankozak.forwardappmobile.sync.WifiDeliveryReceipt
import com.romankozak.forwardappmobile.sync.WifiRoomCheckpointSnapshot
import com.romankozak.forwardappmobile.sync.WifiDeliveryDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.Socket
import javax.net.ssl.SSLSocket

internal const val PREFERENCE_COVERAGE = 2

internal data class WifiEpochState(val generation: String, val active: WifiDeliveryDirection?)
/** A saved alias selects the authenticated route even if its credential is missing or rejected. */
internal suspend fun negotiateWifiOrRunLegacy(
    alias: String?,
    store: WifiDeliveryStore,
    loadPair: (String) -> WifiPairChannel,
    connect: () -> Socket,
    legacyExchange: suspend () -> Unit,
): WifiDeliveryDirection? {
    if (alias == null) {
        legacyExchange()
        return null
    }
    val pair = loadPair(alias)
    return withContext(Dispatchers.IO) { WifiEpochNegotiation(store, pair).initiate(connect()) }
}

/** One short-lived mutually authenticated connection negotiates the direction initiated by the client. */
internal class WifiEpochNegotiation(
    private val store: WifiDeliveryStore,
    private val pair: WifiPairChannel,
    private val capabilities: Int = PREFERENCE_DELIVERY or OWNER_DELIVERY or ROOM_DELIVERY,
    /** Plaintext protocol bytes written by this endpoint in a completed session, including negotiation. */
    private val onApplicationBytesSent: ((Int) -> Unit)? = null,
) {
    suspend fun initiate(raw: Socket, rebaselineFromEpoch: String? = null): WifiDeliveryDirection =
        initiateSession(raw, rebaselineFromEpoch, mode = Mode.NEGOTIATE) { direction, _ -> direction }

    suspend fun respond(raw: Socket): WifiDeliveryDirection =
        respondSession(raw, mode = Mode.NEGOTIATE) { direction, _ -> direction }

    /** Sends only a previously frozen transfer for the direction agreed on this socket. */
    suspend fun sendPending(raw: Socket, directory: File): WifiDeliveryReceipt =
        initiateSession(raw, null, mode = Mode.BODY) { direction, wire ->
            val manifest = requireNotNull(store.sender(direction).pending) { "No frozen transfer" }
            sendBody(direction, wire, manifest, directory)
        }

    suspend fun receivePending(raw: Socket, directory: File, apply: suspend (File) -> Unit): WifiDeliveryReceipt =
        respondForDelivery(raw) { direction, input, output ->
            val receipt = WifiDeliveryFrames.receive(input, direction, store, directory, apply)
            WifiDeliveryFrames.writeReceipt(output, receipt)
            receipt
        }

    suspend fun exchangePreferences(raw: Socket, directory: File): WifiPreferenceRound =
        exchangeCheckpoint(raw, directory, Mode.CHECKPOINT, null)

    suspend fun exchangeWorkspaceOwners(raw: Socket, directory: File, rebaselineFromEpoch: String? = null): WifiPreferenceRound =
        exchangeCheckpoint(raw, directory, Mode.OWNER_CHECKPOINT, rebaselineFromEpoch)

    suspend fun exchangeRecoverableWorkspaces(
        raw: Socket, directory: File, full: WifiRoomCheckpointSnapshot, rebaselineFromEpoch: String? = null,
    ): WifiPreferenceRound = exchangeCheckpoint(raw, directory, Mode.ROOM_CHECKPOINT, rebaselineFromEpoch, full)

    private suspend fun exchangeCheckpoint(
        raw: Socket, directory: File, mode: Mode, reset: String?, full: WifiRoomCheckpointSnapshot? = null,
    ): WifiPreferenceRound =
        initiateSession(raw, reset, mode) { direction, wire ->
            val remote = WifiCheckpointFrames.readCheckpoint(wire.input, direction)
            val preparation = when {
                full != null -> store.prepareRecoverable(direction, directory, remote, full)
                mode == Mode.OWNER_CHECKPOINT -> store.prepareWorkspaceOwners(direction, directory, remote)
                else -> store.preparePreferences(direction, directory, remote)
            }
            val command = when (preparation) {
                is WifiPreferencePreparation.Ready -> WifiCheckpointCommand.SEND_BODY
                is WifiPreferencePreparation.Committed -> WifiCheckpointCommand.RECOVERED
                WifiPreferencePreparation.NoChanges -> WifiCheckpointCommand.IDLE
                WifiPreferencePreparation.RebaselineRequired -> WifiCheckpointCommand.REBASELINE
                WifiPreferencePreparation.DeletionEvidenceRequired -> WifiCheckpointCommand.DELETION_EVIDENCE
            }
            WifiCheckpointFrames.writeCommand(wire.output, command)
            if (preparation is WifiPreferencePreparation.Ready) {
                val receipt = if (full == null) sendBody(direction, wire, preparation.manifest, directory)
                    else WifiDeliveryFrames.sendRecoverable(wire.input, wire.output, preparation.manifest, store, directory, full)
                WifiPreferenceRound.Delivered(receipt)
            } else {
                WifiCheckpointFrames.requireConfirmed(wire.input)
                if (preparation is WifiPreferencePreparation.Committed) {
                    check(store.acknowledge(preparation.receipt)) { "Pending transfer changed during recovery" }
                }
                if (preparation == WifiPreferencePreparation.NoChanges) store.confirmIdle(remote)
                command.controlResult(remote)
            }
        }

    suspend fun acceptPreferences(raw: Socket, directory: File, apply: suspend (File) -> Unit): WifiPreferenceRound =
        acceptCheckpoint(raw, directory, Mode.CHECKPOINT, apply)

    suspend fun acceptWorkspaceOwners(raw: Socket, directory: File): WifiPreferenceRound =
        acceptCheckpoint(raw, directory, Mode.OWNER_CHECKPOINT, store::applyWorkspaceOwners)

    suspend fun acceptRecoverableWorkspaces(
        raw: Socket, directory: File, full: WifiRoomCheckpointSnapshot,
    ): WifiPreferenceRound = acceptCheckpoint(raw, directory, Mode.ROOM_CHECKPOINT, store::applyRoomDelta, full)

    private suspend fun acceptCheckpoint(
        raw: Socket, directory: File, mode: Mode, apply: suspend (File) -> Unit, full: WifiRoomCheckpointSnapshot? = null,
    ): WifiPreferenceRound =
        respondSession(raw, mode) { direction, wire ->
            val input = wire.input
            val output = wire.output
            val offered = store.receiver(direction)
            WifiCheckpointFrames.writeCheckpoint(output, offered)
            val command = WifiCheckpointFrames.readCommand(input)
            if (command == WifiCheckpointCommand.SEND_BODY) {
                val receipt = if (full == null) WifiDeliveryFrames.receive(input, direction, store, directory, apply)
                    else WifiDeliveryFrames.receiveRecoverable(input, output, direction, store, directory, full)
                WifiDeliveryFrames.writeReceipt(output, receipt)
                WifiPreferenceRound.Delivered(receipt)
            } else {
                check(store.receiver(direction) == offered) { "Receiver checkpoint changed during round" }
                val result = command.controlResult(offered)
                WifiCheckpointFrames.writeConfirmed(output)
                result
            }
        }

    internal suspend fun <T> respondForCheckpoint(
        raw: Socket,
        workspaceOwners: Boolean = false,
        exchange: suspend (WifiDeliveryDirection, DataInputStream, DataOutputStream) -> T,
    ): T = respondSession(raw, mode = if (workspaceOwners) Mode.OWNER_CHECKPOINT else Mode.CHECKPOINT) { direction, wire -> exchange(direction, wire.input, wire.output) }

    private suspend fun sendBody(
        direction: WifiDeliveryDirection, wire: Wire, manifest: WifiDeliveryManifest, directory: File,
    ): WifiDeliveryReceipt {
        store.withFrozenBody(manifest, directory) { file -> WifiDeliveryFrames.send(wire.output, manifest, file) }
        val receipt = WifiDeliveryFrames.readReceipt(wire.input, direction)
        require(receipt.manifest == manifest && store.acknowledge(receipt)) { "Unmatched delivery receipt" }
        return receipt
    }

    internal suspend fun <T> respondForDelivery(
        raw: Socket,
        exchange: suspend (WifiDeliveryDirection, DataInputStream, DataOutputStream) -> T,
    ): T = respondSession(raw, mode = Mode.BODY) { direction, wire -> exchange(direction, wire.input, wire.output) }

    private suspend fun <T> initiateSession(
        raw: Socket, reset: String?, mode: Mode, exchange: suspend (WifiDeliveryDirection, Wire) -> T,
    ): T = withContext(Dispatchers.IO) {
        pair.use(raw, true) { socket ->
            val wire = Wire(socket, pair.bindingId)
            val sender = store.negotiationState(pair.bindingId, WifiDeliveryStore.Role.SEND, mode.owners)
            wire.header(capabilities, mode)
            val requested = reset ?: if (mode == Mode.ROOM_CHECKPOINT) store.expiredRoomEpoch(sender.active) else null
            wire.write(sender)
            wire.writeToken(requested)
            wire.flush()
            wire.requireCommon(capabilities, mode)
            val target = agree(sender, wire.read(), requested, mode)
            if (mode.owners && sender.active != null && sender.active != target) {
                require(store.sender(sender.active).pending == null) { "Reconcile pending owner transfer before rebaseline" }
            }
            wire.writeToken(target.epoch)
            wire.flush()
            require(wire.readToken() == target.epoch) { "Receiver did not confirm negotiated epoch" }
            store.register(target, WifiDeliveryStore.Role.SEND, previous = sender.active)
            exchange(target, wire).also { onApplicationBytesSent?.invoke(wire.output.size()) }
        }
    }

    private suspend fun <T> respondSession(
        raw: Socket, mode: Mode, exchange: suspend (WifiDeliveryDirection, Wire) -> T,
    ): T = withContext(Dispatchers.IO) {
        pair.use(raw, false) { socket ->
            val wire = Wire(socket, pair.bindingId)
            wire.requireCommon(capabilities, mode)
            val sender = wire.read()
            val reset = wire.readToken()
            val receiver = store.negotiationState(pair.bindingId, WifiDeliveryStore.Role.RECEIVE, mode.owners)
            val target = agree(sender, receiver, reset, mode)
            wire.header(capabilities, mode)
            wire.write(receiver)
            wire.flush()
            require(wire.readToken() == target.epoch) { "Initiator did not confirm negotiated epoch" }
            store.register(target, WifiDeliveryStore.Role.RECEIVE, previous = receiver.active)
            wire.writeToken(target.epoch)
            wire.flush()
            exchange(target, wire).also { onApplicationBytesSent?.invoke(wire.output.size()) }
        }
    }

    private fun agree(sender: WifiEpochState, receiver: WifiEpochState, reset: String?, mode: Mode): WifiDeliveryDirection {
        val coverage = when (mode) {
            Mode.ROOM_CHECKPOINT -> RECOVERABLE_WORKSPACE_COVERAGE
            Mode.OWNER_CHECKPOINT -> WorkspaceOwnerJournal.COVERAGE
            else -> PREFERENCE_COVERAGE
        }
        for (active in listOfNotNull(sender.active, receiver.active)) {
            val supported = if (mode.owners) {
                active.coverageVersion in 3..coverage
            } else active.coverageVersion in 1..PREFERENCE_COVERAGE
            require(supported) {
                "Active direction has incompatible Workspace coverage"
            }
        }
        val previous = sender.active
        require(previous == null || previous.senderGeneration == sender.generation)
        require(receiver.active == null || receiver.active.receiverGeneration == receiver.generation)
        if (previous != null && previous == receiver.active && previous.coverageVersion == coverage && reset != previous.epoch) return previous
        // The receiver may already have committed this successor while the sender still owns its predecessor.
        val transcript = ByteArrayOutputStream()
        DataOutputStream(transcript).use {
            listOf("FA-WIFI-EPOCH-1", pair.bindingId, sender.generation, receiver.generation).forEach(it::writeUTF)
            it.writeInt(coverage)
            it.writeBoolean(previous != null)
            if (previous != null) it.writeUTF(previous.epoch)
        }
        val target = WifiDeliveryDirection(pair.bindingId, sender.generation, receiver.generation,
            coverage, sha256Hex(transcript.toByteArray()))
        val remote = receiver.active
        require(remote == null || remote == previous || remote == target ||
            remote.senderGeneration != sender.generation) { "Divergent delivery epochs" }
        return target
    }

    private class Wire(socket: SSLSocket, private val binding: String) {
        val input = DataInputStream(socket.inputStream.buffered())
        val output = DataOutputStream(socket.outputStream.buffered())
        fun flush() = output.flush()
        fun header(bits: Int, mode: Mode) {
            output.writeInt(MAGIC)
            output.writeInt(1)
            output.writeInt((bits and mode.capability) or mode.bits)
        }

        fun requireCommon(local: Int, mode: Mode) {
            require(input.readInt() == MAGIC && input.readInt() == 1) { "Unsupported negotiation format" }
            val remote = input.readInt()
            require((remote and MODE_MASK) == mode.bits) { "Incompatible exchange mode" }
            require((remote and local and mode.capability) != 0) { "No common delivery capability" }
        }

        fun writeToken(value: String?) {
            output.writeBoolean(value != null)
            if (value != null) {
                require(value.length in 1..256)
                output.writeUTF(value)
            }
        }

        fun readToken(): String? = if (input.readBoolean()) {
            input.readUTF().also { require(it.length in 1..256) }
        } else null

        fun write(state: WifiEpochState) {
            writeToken(state.generation)
            val active = state.active
            output.writeBoolean(active != null)
            if (active != null) {
                writeToken(active.senderGeneration)
                writeToken(active.receiverGeneration)
                output.writeInt(active.coverageVersion)
                writeToken(active.epoch)
            }
        }

        fun read(): WifiEpochState {
            val generation = requireNotNull(readToken())
            val active = if (input.readBoolean()) WifiDeliveryDirection(binding, requireNotNull(readToken()),
                requireNotNull(readToken()), input.readInt(), requireNotNull(readToken())) else null
            return WifiEpochState(generation, active)
        }
    }

    private enum class Mode(val bits: Int, val capability: Int = PREFERENCE_DELIVERY) {
        NEGOTIATE(0), BODY(2), CHECKPOINT(6), OWNER_CHECKPOINT(4, OWNER_DELIVERY),
        ROOM_CHECKPOINT(4, ROOM_DELIVERY);

        val owners get() = this == OWNER_CHECKPOINT || this == ROOM_CHECKPOINT
    }

    private companion object {
        const val MAGIC = 0x4641574e // FAWN
        const val PREFERENCE_DELIVERY = 8 // Manual conflict resolution and a fresh baseline for old cursors.
        const val OWNER_DELIVERY = 256
        const val ROOM_DELIVERY = 134217728
        const val MODE_MASK = 6
    }
}
