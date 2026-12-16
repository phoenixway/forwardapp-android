package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.entities.tactical.GENERAL_MISSION_STREAM_ID
import com.romankozak.forwardappmobile.core.data.models.entities.tactical.MissionStream
import com.romankozak.forwardappmobile.core.data.models.entities.tactical.TacticalIteration
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.data.planning.tactical.toDomainStrict
import com.romankozak.forwardappmobile.data.planning.tactical.toTacticalIteration
import com.romankozak.forwardappmobile.data.planning.toPlanningScopeStrict
import com.romankozak.forwardappmobile.data.planning.toPlanningScopeTransportStrict
import com.romankozak.forwardappmobile.database.AppDatabase

/** Called before merging Planning, while each side's projection can still be checked against its own scope. */
internal suspend fun AppDatabase.applyTacticalCheckpoint(image: SnapshotBundle) {
    check(inTransaction())
    mergeIterationCarriers(image)
    val dao = missionStreamDao()
    val seen = hashSetOf<String>()
    for (batch in image.missionStreams.asSequence().chunked(64)) {
        val ids = batch.map { it.id }
        require(ids.all { it.isNotBlank() && seen.add(it) }) { "Invalid or repeated mission stream identity" }
        val local = dao.getByIds(ids).associateBy { it.id }
        val changes = batch.filter { it.shouldApply(local[it.id]) }
        if (changes.isNotEmpty()) dao.insertAll(changes)
    }
}

private fun MissionStream.shouldApply(current: MissionStream?): Boolean {
    // Each phone seeds 'general' on its own clock. Only this reserved identity
    // may have multiple creation times. Its details can still be edited.
    require(isDefault == (id == GENERAL_MISSION_STREAM_ID) && (!isDefault || (!isArchived && !isDeleted))) {
        "Invalid default mission stream"
    }
    if (current == null) return true
    require(current.isDefault == isDefault && (isDefault || current.createdAt == createdAt)) {
        "Conflicting mission stream identity"
    }
    if (version != current.version) return version > current.version
    require(isDeleted == current.isDeleted && isArchived == current.isArchived) {
        "Conflicting mission stream lifecycle"
    }
    val order = (updatedAt ?: createdAt).compareTo(current.updatedAt ?: current.createdAt)
    require(order != 0 || current.copy(syncedAt = syncedAt) == this) { "Conflicting mission stream revision" }
    return order > 0
}

private suspend fun AppDatabase.mergeIterationCarriers(image: SnapshotBundle) {
    val dao = tacticalIterationDao()
    val local = dao.getAllSync().associateBy { it.id }
    val localScopes = planningDao().getTacticalScopes().associateBy { it.id }
    val localExtensions = tacticalPlanningScopeExtensionDao().getAll().associateBy { it.scopeId }
    val incomingScopes = image.planningScopes.orEmpty().asSequence()
        .filter { it.kind == "TACTICAL_CYCLE" }.associateBy { it.id }
    val incomingExtensions = image.tacticalPlanningScopeExtensions.orEmpty().associateBy { it.scopeId }

    // projectMergedPlanning refreshes every canonical cycle, even when only
    // an unrelated row was received. Do not erase an unexplained local edit.
    for ((id, row) in local) {
        val scope = localScopes[id]
        if (scope != null) {
            val extension = requireNotNull(localExtensions[id]) { "Missing local Tactical extension" }
            row.requireProjection(scope.toPlanningScopeStrict().toTacticalIteration(extension.toDomainStrict()))
        } else {
            require(id !in incomingScopes) { "Incoming Tactical scope collides with local standalone iteration" }
        }
    }

    val seen = hashSetOf<String>()
    val changes = image.tacticalIterations.filter { row ->
        require(row.id.isNotBlank() && seen.add(row.id)) { "Invalid or repeated Tactical iteration identity" }
        val scope = incomingScopes[row.id]
        if (scope != null) {
            val extension = requireNotNull(incomingExtensions[row.id]) { "Missing incoming Tactical extension" }
            row.requireProjection(scope.toPlanningScopeTransportStrict().toTacticalIteration(extension.toDomainStrict()))
            // Canonical stores arbitrate their own revisions. Writing the
            // incoming projection first would journal a stale write and undo.
            false
        } else {
            require(row.id !in localScopes) { "Standalone iteration collides with local Tactical scope" }
            row.shouldApply(local[row.id])
        }
    }
    if (changes.isNotEmpty()) dao.insertAll(changes)
}

private fun TacticalIteration.requireProjection(expected: TacticalIteration) {
    require(this == expected.copy(syncedAt = syncedAt)) { "Tactical iteration disagrees with its canonical scope" }
}

private fun TacticalIteration.shouldApply(current: TacticalIteration?): Boolean {
    if (current == null) return true
    require(createdAt == current.createdAt) { "Conflicting iteration identity" }
    if (version != current.version) return version > current.version
    require(isDeleted == current.isDeleted && status == current.status) { "Conflicting iteration lifecycle" }
    val order = (updatedAt ?: createdAt).compareTo(current.updatedAt ?: current.createdAt)
    require(order != 0 || current.copy(syncedAt = syncedAt) == this) { "Conflicting iteration revision" }
    return order > 0
}
