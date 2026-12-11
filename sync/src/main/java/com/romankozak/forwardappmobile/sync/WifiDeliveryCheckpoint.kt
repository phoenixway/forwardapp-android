package com.romankozak.forwardappmobile.sync

/** The binding identifies the authenticated pair. The ordered generations identify its direction. */
data class WifiDeliveryDirection(
    val bindingId: String,
    val senderGeneration: String,
    val receiverGeneration: String,
    val coverageVersion: Int,
    val epoch: String,
) {
    init {
        require(bindingId.isNotBlank() && epoch.isNotBlank())
        require(senderGeneration.isNotBlank() && receiverGeneration.isNotBlank())
        require(senderGeneration != receiverGeneration)
        require(coverageVersion > 0)
    }
}

/** A missing start sequence denotes a baseline. Sequence zero is a valid baseline. */
data class WifiDeliveryManifest(
    val direction: WifiDeliveryDirection,
    val transferId: String,
    val fromExclusive: Long?,
    val throughInclusive: Long,
    val sha256: String,
) {
    init {
        require(transferId.isNotBlank())
        require(throughInclusive >= 0)
        require(fromExclusive == null || (fromExclusive >= 0 && throughInclusive > fromExclusive))
        require(sha256.length == 64 && sha256.all { it in '0'..'9' || it in 'a'..'f' })
    }
}

data class WifiDeliveryReceipt(val manifest: WifiDeliveryManifest)

data class WifiDeliverySender(
    val direction: WifiDeliveryDirection,
    val acknowledgedThrough: Long? = null,
    val pending: WifiDeliveryManifest? = null,
) {
    init {
        require(acknowledgedThrough == null || acknowledgedThrough >= 0)
        require(pending == null || (pending.direction == direction && pending.fromExclusive == acknowledgedThrough))
    }

    /** Persist the new state with the frozen file reference before starting transmission. */
    fun freeze(manifest: WifiDeliveryManifest, history: WifiJournalWindow): WifiDeliverySender {
        require(direction.senderGeneration == history.generation)
        if (pending == manifest) return this
        require(pending == null)
        val from = manifest.fromExclusive
        require((from ?: 0L) >= history.lastUnprovenRemoval)
        require(manifest.throughInclusive <= history.head)
        if (from == null) require(manifest.throughInclusive == history.head) else require(from >= history.floor)
        return copy(pending = manifest)
    }

    /** An authenticated receipt can recover progress even if the frozen file has been lost. */
    fun acknowledge(receipt: WifiDeliveryReceipt): WifiDeliverySender? {
        val manifest = pending ?: return null
        if (receipt.manifest != manifest) return null
        return copy(acknowledgedThrough = manifest.throughInclusive, pending = null)
    }

    fun isCaughtUp(
        remoteDirection: WifiDeliveryDirection,
        remoteAppliedThrough: Long?,
        snapshotHighWater: Long,
    ): Boolean =
        direction == remoteDirection &&
            pending == null &&
            acknowledgedThrough == remoteAppliedThrough &&
            acknowledgedThrough == snapshotHighWater
}

enum class WifiDeliveryRejection {
    WRONG_DIRECTION,
    TRANSFER_ID_CONFLICT,
    BASELINE_REQUIRED,
    BASELINE_ALREADY_APPLIED,
    GAP,
    OVERLAP,
}

sealed interface WifiDeliveryAdmission {
    /** Persist this state with the domain writes. Publish its receipt only after commit. */
    data class Apply(val next: WifiDeliveryReceiver) : WifiDeliveryAdmission

    data class Replay(val receipt: WifiDeliveryReceipt) : WifiDeliveryAdmission

    data class Reject(val reason: WifiDeliveryRejection) : WifiDeliveryAdmission
}

data class WifiDeliveryReceiver(
    val direction: WifiDeliveryDirection,
    val lastReceipt: WifiDeliveryReceipt? = null,
) {
    init {
        require(lastReceipt == null || lastReceipt.manifest.direction == direction)
    }

    val appliedThrough: Long?
        get() = lastReceipt?.manifest?.throughInclusive

    /** Call after wire validation and under the same writer that would commit an Apply. */
    fun admit(manifest: WifiDeliveryManifest): WifiDeliveryAdmission {
        if (manifest.direction != direction) {
            return WifiDeliveryAdmission.Reject(WifiDeliveryRejection.WRONG_DIRECTION)
        }
        if (lastReceipt != null && manifest.transferId == lastReceipt.manifest.transferId) {
            return if (manifest == lastReceipt.manifest) {
                WifiDeliveryAdmission.Replay(lastReceipt)
            } else {
                WifiDeliveryAdmission.Reject(WifiDeliveryRejection.TRANSFER_ID_CONFLICT)
            }
        }
        val from = manifest.fromExclusive
        val applied = appliedThrough
        val rejection = when {
            from == null && applied != null -> WifiDeliveryRejection.BASELINE_ALREADY_APPLIED
            from != null && applied == null -> WifiDeliveryRejection.BASELINE_REQUIRED
            from != null && applied != null && from > applied -> WifiDeliveryRejection.GAP
            from != null && applied != null && from < applied -> WifiDeliveryRejection.OVERLAP
            else -> null
        }
        return if (rejection == null) {
            WifiDeliveryAdmission.Apply(copy(lastReceipt = WifiDeliveryReceipt(manifest)))
        } else {
            WifiDeliveryAdmission.Reject(rejection)
        }
    }
}
