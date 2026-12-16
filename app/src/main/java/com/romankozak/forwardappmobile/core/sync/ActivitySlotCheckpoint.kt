package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.entities.tactical.TacticalActivitySlot
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.features.missions.data.writeActivitySlots

/** The exporter still has local Context evidence here. The peer envelope omits it. */
internal fun SnapshotBundle.requireExportableActivitySlots() {
    if (tacticalActivitySlots.isEmpty()) return
    val liveTargets = hashSetOf<String>()
    for (slot in tacticalActivitySlots) {
        slot.requireOrdinaryTarget()
        if (!slot.isDeleted) liveTargets.add(slot.contextId)
    }
    // Full export already excludes live Contexts retired by a canonical Workspace.
    for (context in contexts) if (!context.isDeleted) liveTargets.remove(context.id)
    require(liveTargets.isEmpty()) { "Live activity slot has no live source Context" }
}

/** Run after the final Workspace refresh and before the receipt in the same Room transaction. */
internal suspend fun AppDatabase.applyActivitySlotCheckpoint(slots: List<TacticalActivitySlot>) {
    if (slots.isEmpty()) return
    check(inTransaction())
    for (batch in slots.asSequence().chunked(64)) {
        val ids = batch.map { it.contextId }
        val contexts = contextDao().getContextsByIds(ids).associateBy { it.id }
        val retired = canonicalRetiredContextIds(localWorkspaces = workspaceDao().getByIds(ids))
        for (slot in batch) {
            slot.requireOrdinaryTarget()
            // Even a tombstone needs its physical FK. Never create a Context
            // or substitute a Workspace with a matching string ID.
            val target = requireNotNull(contexts[slot.contextId]) { "Missing activity slot Context" }
            require(slot.isDeleted || (!target.isDeleted && slot.contextId !in retired)) {
                "Live activity slot targets a retired Context"
            }
        }
    }
    tacticalActivitySlotDao().writeActivitySlots(slots) { row, current ->
        if (current == null) return@writeActivitySlots true
        require(current.createdAt == row.createdAt) { "Conflicting activity slot creation time" }
        if (current.version != row.version) return@writeActivitySlots row.version > current.version
        require(current.isDeleted == row.isDeleted) { "Conflicting activity slot lifecycle" }
        val order = (row.updatedAt ?: row.createdAt).compareTo(current.updatedAt ?: current.createdAt)
        require(order != 0 || current.copy(syncedAt = row.syncedAt) == row) { "Conflicting activity slot revision" }
        order > 0
    }
}

private fun TacticalActivitySlot.requireOrdinaryTarget() {
    require(id.isNotBlank() && contextId.isNotBlank() && !isReservedSystemContextId(contextId)) {
        "Invalid or reserved activity slot target"
    }
}
