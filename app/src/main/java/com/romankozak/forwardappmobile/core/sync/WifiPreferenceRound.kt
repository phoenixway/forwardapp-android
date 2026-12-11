package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.sync.WifiDeliveryReceipt
import com.romankozak.forwardappmobile.sync.WifiDeliveryReceiver

/** Outcome for one negotiated direction and preference scope. */
internal sealed interface WifiPreferenceRound {
    data class Delivered(val receipt: WifiDeliveryReceipt) : WifiPreferenceRound
    data class Recovered(val receipt: WifiDeliveryReceipt) : WifiPreferenceRound
    object Idle : WifiPreferenceRound
    object RebaselineRequired : WifiPreferenceRound
    object DeletionEvidenceRequired : WifiPreferenceRound
}

internal fun WifiCheckpointCommand.controlResult(remote: WifiDeliveryReceiver): WifiPreferenceRound = when (this) {
    WifiCheckpointCommand.RECOVERED -> WifiPreferenceRound.Recovered(requireNotNull(remote.lastReceipt))
    WifiCheckpointCommand.IDLE -> {
        require(remote.lastReceipt != null) { "Cannot confirm idle before baseline" }
        WifiPreferenceRound.Idle
    }
    WifiCheckpointCommand.REBASELINE -> WifiPreferenceRound.RebaselineRequired
    WifiCheckpointCommand.DELETION_EVIDENCE -> WifiPreferenceRound.DeletionEvidenceRequired
    WifiCheckpointCommand.SEND_BODY -> error("A body requires a committed delivery receipt")
}
