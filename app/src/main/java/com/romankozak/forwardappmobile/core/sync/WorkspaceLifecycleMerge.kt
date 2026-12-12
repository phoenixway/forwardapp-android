package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.romankozak.forwardappmobile.core.context.ContextId
import com.romankozak.forwardappmobile.core.context.SystemContexts
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.toWorkspaceSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.withoutEmbeddedWorkspaceTopology
import com.romankozak.forwardappmobile.database.AppDatabase

private val proofPattern = Regex("1:[0-9a-f]{64}:[0-9a-f]{64}:[0-9a-f]{64}")

// The existing task and mission importers require a live owner even for historical records.
internal fun androidx.sqlite.db.SupportSQLiteDatabase.hasPlanningOwnerReference(id: String): Boolean =
    query("""SELECT EXISTS(
        SELECT 1 FROM day_tasks WHERE project_workspace_id=?1
        UNION ALL SELECT 1 FROM tactical_missions WHERE project_workspace_id=?1
    )""", arrayOf(id)).use { it.moveToFirst() && it.getInt(0) != 0 }

private fun String?.covers(winner: WorkspaceLifecycleBranch, other: WorkspaceLifecycleBranch): Boolean {
    if (this == null || !proofPattern.matches(this) || winner.owner.version <= other.owner.version) return false
    val hashes = split(':')
    return hashes[3] == winner.fingerprint && hashes[if (other.owner.isDeleted) 2 else 1] == other.fingerprint
}

/** All domain writes, including the resolution evidence, commit or roll back together. */
internal suspend fun AppDatabase.mergeWithWorkspaceReview(
    incoming: SnapshotBundle,
    dependencies: suspend () -> SnapshotBundle,
    localChild: Boolean = false,
    remoteChild: Boolean = false,
    apply: suspend (SnapshotBundle) -> Unit,
) {
    val nested = openHelper.writableDatabase.inTransaction()
    val choices = WorkspaceLifecycleChoices(this)
    val accepted = mutableMapOf<String, String>()
    try {
        withTransaction {
            val ids = incoming.workspaces.orEmpty().filter { it.provenance == "STANDALONE" }.map { it.id }
            val local = ids.chunked(900).flatMap { workspaceDao().getByIds(it) }.associateBy { it.id }
            val proofs = choices.resolutions()
            val decisions = choices.pending()
            val pending = mutableListOf<WorkspaceLifecycleConflict>()
            val planningOwners by lazy {
                incoming.dayTasks.mapNotNullTo(hashSetOf()) { it.projectId }.also { ids ->
                    incoming.tacticalMissions.mapNotNullTo(ids) { it.projectId }
                }
            }
            var current: SnapshotBundle? = null
            var planned = incoming
            val seen = hashSetOf<String>()
            for (raw in incoming.workspaces.orEmpty()) {
                if (raw.provenance != "STANDALONE") continue
                require(seen.add(raw.id) && raw.sourceContextId == null && !SystemContexts.isSystem(ContextId(raw.id)))
                val remote = raw.withoutEmbeddedWorkspaceTopology()
                val here = local[remote.id]
                if (here == null || here.isDeleted == remote.isDeleted) {
                    remote.lifecycleResolution?.takeIf { proofPattern.matches(it) }?.let {
                        if (it.substringAfterLast(':') == WorkspaceLifecycleBranch(incoming, remote, remoteChild).fingerprint) {
                            accepted[remote.id] = it
                        }
                    }
                    continue
                }
                require(here.provenance == "STANDALONE" && here.sourceContextId == null)
                val snapshot = current ?: dependencies().also { current = it }
                val left = WorkspaceLifecycleBranch(snapshot, here.toWorkspaceSnapshot(), localChild)
                val right = WorkspaceLifecycleBranch(incoming, remote, remoteChild)
                val live = if (here.isDeleted) right else left
                val dead = if (here.isDeleted) left else right
                val blocked = live.blocked || remote.id in planningOwners ||
                    openHelper.writableDatabase.hasPlanningOwnerReference(remote.id)
                if ((!right.owner.isDeleted || !blocked) && remote.lifecycleResolution.covers(right, left)) {
                    accepted[remote.id] = requireNotNull(remote.lifecycleResolution)
                    continue
                }
                if ((!left.owner.isDeleted || !blocked) && proofs[remote.id].covers(left, right)) {
                    planned = left.publishInto(planned, right, replay = true)
                    continue
                }
                val conflict = WorkspaceLifecycleConflict(
                    remote.id, live.fingerprint, dead.fingerprint, live.owner.nameOverride ?: remote.id,
                    dead.owner.nameOverride, here.isDeleted, live.contentCount, live.linkCount, live.placementCount,
                    live.example, blocked,
                )
                val delete = decisions.singleOrNull { it.copy(choice = null) == conflict }?.choice
                if (delete == null || (delete && blocked)) {
                    pending.add(conflict)
                    continue
                }
                val winner = if (delete) dead else live
                planned = winner.publishInto(planned, if (delete) live else dead, replay = false)
                val result = requireNotNull(planned.workspaces).single { it.id == remote.id }
                val resultHash = WorkspaceLifecycleBranch(planned, result, !delete && live.blocked).fingerprint
                accepted[remote.id] = "1:${live.fingerprint}:${dead.fingerprint}:$resultHash"
            }
            if (pending.isNotEmpty()) throw WorkspaceReviewRequired(pending)
            apply(planned)
            for ((id, proof) in accepted) {
                val owner = requireNotNull(planned.workspaces).single { it.id == id }
                val persisted = workspaceDao().getById(id) ?: continue
                if (persisted.toWorkspaceSnapshot().copy(syncedAt = null) ==
                    owner.withoutEmbeddedWorkspaceTopology().copy(syncedAt = null, lifecycleResolution = null)) {
                    choices.remember(id, owner.version, owner.isDeleted, proof)
                }
            }
        }
    } catch (review: WorkspaceReviewRequired) {
        // Publish only the review rows after rollback, never partial domain changes.
        if (!nested) choices.queue(review.conflicts)
        throw review
    }
    if (!nested && accepted.isNotEmpty()) WorkspaceLifecycleChoices.changed()
}
