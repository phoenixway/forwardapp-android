package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.toEntity
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.toSnapshot
import com.romankozak.forwardappmobile.features.missions.data.TacticalMissionDao

/** Runs after Workspace and attachment admission inside the enclosing merge transaction. */
internal suspend fun TacticalMissionDao.mergeMissionImage(
    image: SnapshotBundle,
    checkpoint: Boolean,
    validateWorkspace: (String) -> Unit,
) {
    // Wire projectId is a logical owner only. Even stale rows must pass the
    // same Workspace policy as ordinary merge before we acknowledge the image.
    image.tacticalMissions.forEach { it.projectId?.let(validateWorkspace) }
    if (!checkpoint) {
        if (image.tacticalMissions.isNotEmpty()) insertMissions(image.tacticalMissions.map { it.toEntity() })
        insertMissionAttachments(image.tacticalMissionAttachments.map { it.toEntity() })
        return
    }

    val missionIds = hashSetOf<Long>()
    for (batch in image.tacticalMissions.asSequence().chunked(64)) {
        val ids = batch.map { it.id }
        // Zero asks Room to allocate a new identity. It is never a persisted peer ID.
        require(ids.all { it != 0L && missionIds.add(it) }) { "Invalid or repeated mission identity" }
        val local = getMissionsByIds(ids).associateBy { it.id }
        val changes = batch.mapNotNull { row ->
            val incoming = row.toEntity()
            require(incoming.toSnapshot() == row) { "Unsupported mission payload" }
            val current = local[row.id] ?: return@mapNotNull incoming
            // Independent devices can allocate the same integer. A different
            // creation time cannot be resolved by comparing revision counters.
            require(current.createdAt == row.createdAt) { "Conflicting mission identity" }
            // Choosing by time here could either resurrect a tombstone or
            // let peers acknowledge opposite lifecycle states indefinitely.
            require(current.version != row.version || current.isDeleted == row.isDeleted) {
                "Conflicting mission lifecycle"
            }
            val order = row.version.compareTo(current.version).takeIf { it != 0 }
                ?: (row.updatedAt ?: row.createdAt).compareTo(current.updatedAt ?: current.createdAt)
            require(order != 0 || current.toSnapshot().copy(syncedAt = row.syncedAt) == row) {
                "Conflicting mission revision"
            }
            if (order <= 0) null else incoming
        }
        if (changes.isNotEmpty()) insertMissions(changes)
    }

    // A full image must carry both endpoints even when the receiver already
    // has them. Missing pairs have no deletion authority. Retain local links.
    if (image.tacticalMissionAttachments.isEmpty()) return
    val attachmentIds = image.attachments.mapTo(hashSetOf()) { it.id }
    val seen = hashSetOf<Pair<Long, String>>()
    for (batch in image.tacticalMissionAttachments.asSequence().chunked(64)) {
        insertMissionAttachments(batch.map { link ->
            require(link.missionId in missionIds && link.attachmentId in attachmentIds &&
                seen.add(link.missionId to link.attachmentId)) { "Invalid or repeated mission attachment" }
            link.toEntity()
        })
    }
}
