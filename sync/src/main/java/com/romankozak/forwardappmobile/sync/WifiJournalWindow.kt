package com.romankozak.forwardappmobile.sync

/** Only cursors in [floor, head] have a complete retained suffix. Read with the data at one committed cut. */
data class WifiJournalWindow(
    val generation: String,
    val floor: Long,
    val head: Long,
    val lastUnprovenRemoval: Long = 0,
) {
    init {
        require(generation.isNotBlank() && floor in 0..head && lastUnprovenRemoval in 0..head)
    }
}

enum class WifiDeliveryAction {
    FREEZE_BASELINE,
    FREEZE_DELTA,
    CAUGHT_UP,
    CONFIRM_PENDING,
    RESEND_FROZEN,
    NEGOTIATE_NEW_EPOCH,
    RECEIPT_CONFLICT,
    REQUIRE_DELETION_EVIDENCE,
}

/** The receiver state must come from the authenticated peer. Reconcile frozen work before pruning matters. */
fun WifiDeliverySender.nextAction(
    history: WifiJournalWindow,
    receiver: WifiDeliveryReceiver,
    frozenFileAvailable: Boolean,
): WifiDeliveryAction {
    if (direction.senderGeneration != history.generation || receiver.direction != direction) {
        return WifiDeliveryAction.NEGOTIATE_NEW_EPOCH
    }
    val committed = receiver.lastReceipt?.manifest
    if (pending != null && committed != null && committed.transferId == pending.transferId) {
        return if (committed == pending) {
            WifiDeliveryAction.CONFIRM_PENDING
        } else {
            WifiDeliveryAction.RECEIPT_CONFLICT
        }
    }
    if (receiver.appliedThrough != acknowledgedThrough) return WifiDeliveryAction.NEGOTIATE_NEW_EPOCH
    if (pending != null) {
        return if (frozenFileAvailable) WifiDeliveryAction.RESEND_FROZEN else WifiDeliveryAction.NEGOTIATE_NEW_EPOCH
    }
    return nextFreezeAction(history)
}

/** Local capture decision once any pending transfer has been reconciled. */
fun WifiDeliverySender.nextFreezeAction(history: WifiJournalWindow): WifiDeliveryAction {
    require(pending == null)
    if (history.generation != direction.senderGeneration) return WifiDeliveryAction.NEGOTIATE_NEW_EPOCH
    val cursor = acknowledgedThrough
    return when {
        (cursor ?: 0L) < history.lastUnprovenRemoval -> WifiDeliveryAction.REQUIRE_DELETION_EVIDENCE
        cursor == null -> WifiDeliveryAction.FREEZE_BASELINE
        cursor !in history.floor..history.head -> WifiDeliveryAction.NEGOTIATE_NEW_EPOCH
        cursor == history.head -> WifiDeliveryAction.CAUGHT_UP
        else -> WifiDeliveryAction.FREEZE_DELTA
    }
}
