package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.sync.WifiDeliveryDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Socket
import javax.net.ssl.SSLSocket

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
    private val capabilities: Int = PREFERENCE_DELIVERY,
) {
    suspend fun initiate(raw: Socket, rebaselineFromEpoch: String? = null): WifiDeliveryDirection =
        withContext(Dispatchers.IO) {
            pair.use(raw, true) { socket ->
                val wire = Wire(socket, pair.bindingId)
                val sender = store.negotiationState(pair.bindingId, WifiDeliveryStore.Role.SEND)
                wire.header(capabilities)
                wire.write(sender)
                wire.writeToken(rebaselineFromEpoch)
                wire.flush()
                wire.requireCommon(capabilities)
                val receiver = wire.read()
                val target = agree(sender, receiver, rebaselineFromEpoch)
                wire.writeToken(target.epoch)
                wire.flush()
                require(wire.readToken() == target.epoch) { "Receiver did not confirm negotiated epoch" }
                store.register(target, WifiDeliveryStore.Role.SEND, previous = sender.active)
                target
            }
        }

    suspend fun respond(raw: Socket): WifiDeliveryDirection = withContext(Dispatchers.IO) {
        pair.use(raw, false) { socket ->
            val wire = Wire(socket, pair.bindingId)
            wire.requireCommon(capabilities)
            val sender = wire.read()
            val reset = wire.readToken()
            val receiver = store.negotiationState(pair.bindingId, WifiDeliveryStore.Role.RECEIVE)
            val target = agree(sender, receiver, reset)
            wire.header(capabilities)
            wire.write(receiver)
            wire.flush()
            require(wire.readToken() == target.epoch) { "Initiator did not confirm negotiated epoch" }
            store.register(target, WifiDeliveryStore.Role.RECEIVE, previous = receiver.active)
            wire.writeToken(target.epoch)
            wire.flush()
            target
        }
    }

    private fun agree(sender: WifiEpochState, receiver: WifiEpochState, reset: String?): WifiDeliveryDirection {
        val previous = sender.active
        require(previous == null || previous.senderGeneration == sender.generation)
        require(receiver.active == null || receiver.active.receiverGeneration == receiver.generation)
        if (previous != null && previous == receiver.active && previous.coverageVersion == PREFERENCE_DELIVERY && reset != previous.epoch) return previous
        // The receiver may already have committed this successor while the sender still owns its predecessor.
        val transcript = ByteArrayOutputStream()
        DataOutputStream(transcript).use {
            listOf("FA-WIFI-EPOCH-1", pair.bindingId, sender.generation, receiver.generation).forEach(it::writeUTF)
            it.writeInt(PREFERENCE_DELIVERY)
            it.writeBoolean(previous != null)
            if (previous != null) it.writeUTF(previous.epoch)
        }
        val target = WifiDeliveryDirection(pair.bindingId, sender.generation, receiver.generation,
            PREFERENCE_DELIVERY, sha256Hex(transcript.toByteArray()))
        val remote = receiver.active
        require(remote == null || remote == previous || remote == target ||
            remote.senderGeneration != sender.generation) { "Divergent delivery epochs" }
        return target
    }

    private class Wire(socket: SSLSocket, private val binding: String) {
        private val input = DataInputStream(socket.inputStream.buffered())
        private val output = DataOutputStream(socket.outputStream.buffered())
        fun flush() = output.flush()
        fun header(bits: Int) {
            output.writeInt(MAGIC)
            output.writeInt(1)
            output.writeInt(bits)
        }

        fun requireCommon(local: Int) {
            require(input.readInt() == MAGIC && input.readInt() == 1) { "Unsupported negotiation format" }
            require((input.readInt() and local and PREFERENCE_DELIVERY) != 0) { "No common delivery capability" }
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

    private companion object {
        const val MAGIC = 0x4641574e // FAWN
        const val PREFERENCE_DELIVERY = 1
    }
}
