package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.entities.ArcQuestEntity
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.data.planning.strategic.ARC_QUEST_PROVENANCE_SOURCE
import com.romankozak.forwardappmobile.data.planning.strategic.projectStrategicArcQuest
import com.romankozak.forwardappmobile.data.planning.toPlanningCommitmentStrict
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.shared.core.domain.planning.PlanningRoleRegistry

/** Inside the receipt transaction, after Orientation and Planning merge, before Strategic admission. */
internal suspend fun AppDatabase.applyArcQuestCheckpoint(bundle: SnapshotBundle) {
    val incoming = bundle.arcQuests.associateBy { it.id }
    require(incoming.size == bundle.arcQuests.size) { "Duplicate ArcQuest carrier" }
    val participants = mutableSetOf<String>()
    for (focus in bundle.planningCommitments.orEmpty()) {
        if (focus.role != "FOCUS" || focus.provenanceSourceType != ARC_QUEST_PROVENANCE_SOURCE) continue
        val id = requireNotNull(focus.provenanceSourceId)
        require(participants.add(id) && incoming[id]?.isDeleted == focus.isDeleted) {
            "Missing or inconsistent Strategic participation for ArcQuest $id"
        }
    }

    for (batch in bundle.arcQuests.chunked(64)) {
        val ids = batch.map { it.id }
        val current = arcQuestDao().getByIds(ids).associateBy { it.id }
        val commitments = planningDao().getArcQuestCommitments(ids)
        val byQuest = commitments.associateBy { requireNotNull(it.provenanceSourceId) }
        require(byQuest.size == commitments.size) { "Ambiguous Strategic participation" }
        val subjects = orientationDao().getManagedSubjectsByIds(commitments.map { it.orientationId }).associateBy { it.id }
        val changes = batch.mapNotNull { row ->
            require(row.id.isNotBlank() && row.arcKey.isNotBlank() && row.version >= 0L)
            val focus = byQuest[row.id]?.toPlanningCommitmentStrict(PlanningRoleRegistry.INITIAL)
            require((row.id in participants) == (focus != null)) {
                "Unproven change of Strategic ownership for ArcQuest ${row.id}"
            }
            // Common fields can change independently of the carrier clock. Compare only after
            // projecting both copies from the same winners. Deferred rows own their entire payload.
            fun project(value: ArcQuestEntity) = if (focus == null) value else
                projectStrategicArcQuest(value, focus, requireNotNull(subjects[focus.orientationId]))
            val local = current[row.id]
            val candidate = project(row)
            val winner = if (local == null) candidate else project(local).mergeCarrier(candidate)
            winner.takeUnless { it == local }
        }
        if (changes.isNotEmpty()) arcQuestDao().insertAll(changes)
    }
}

private fun ArcQuestEntity.mergeCarrier(peer: ArcQuestEntity): ArcQuestEntity {
    require(arcKey == peer.arcKey && sourceType == peer.sourceType && sourceId == peer.sourceId &&
        createdAt == peer.createdAt) { "Incompatible ArcQuest identity $id" }
    require(version != peer.version || isDeleted == peer.isDeleted) {
        "Conflicting ArcQuest retirement at the same version $id"
    }
    val revision = compareValuesBy(this, peer, { it.version }, { it.updatedAt ?: it.createdAt })
    if (revision == 0) {
        require(copy(syncedAt = peer.syncedAt) == peer) { "Conflicting ArcQuest revision $id" }
        return this
    }
    val newer = if (revision > 0) this else peer
    val older = if (revision > 0) peer else this
    require(!older.isDeleted || newer.isDeleted) { "ArcQuest resurrection $id" }
    return newer
}
