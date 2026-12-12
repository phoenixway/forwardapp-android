package com.romankozak.forwardappmobile.core.sync

import com.google.gson.Gson
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.BigPicturePresentationSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceSnapshot
import java.security.MessageDigest

/** A Workspace lifecycle decision includes only records retired by the canonical deletion command. */
internal class WorkspaceLifecycleBranch(bundle: SnapshotBundle, val owner: WorkspaceSnapshot) {
    private val id = owner.id
    private val problemIds = bundle.workspaceProblems.orEmpty().filter { it.workspaceId == id }.mapTo(hashSetOf()) { it.id }
    private val placements = bundle.hierarchyPlacements.orEmpty()
        .filter { it.targetType == "WORKSPACE" && it.targetId == id }.mapTo(hashSetOf()) { it.id }

    val blocked = bundle.hierarchyPlacements.orEmpty().any {
        !it.isDeleted && it.parentPlacementId in placements && it.id !in placements
    } || bundle.bigPicturePresentation?.containers.orEmpty().any { !it.isDeleted && it.anchorPlacementId in placements }
    private val preference = bundle.workspacePresentationPreferences.orEmpty().singleOrNull { it.workspaceId == id }
    private val workspaceBindings = bundle.workspaceBindings.orEmpty()
        .filter { it.workspaceId == id }.map { it.copy(syncedAt = null) }.sortedBy { it.id }
    private val workspaceCapabilityInstances = bundle.workspaceCapabilityInstances.orEmpty()
        .filter { it.workspaceId == id }.map { it.copy(syncedAt = null) }.sortedBy { it.id }
    private val workspaceTagRefs = bundle.workspaceTagRefs.orEmpty()
        .filter { it.workspaceId == id }.map { it.copy(syncedAt = null) }.sortedBy { it.normalizedTag }
    private val workspaceInboxRecords = bundle.workspaceInboxRecords.orEmpty()
        .filter { it.workspaceId == id }.sortedBy { it.id }
    private val workspaceBacklogEntries = bundle.workspaceBacklogEntries.orEmpty()
        .filter { it.workspaceId == id }.sortedBy { it.id }
    private val workspaceConnections = bundle.workspaceConnections.orEmpty()
        .filter { it.workspaceId == id }.sortedBy { it.id }
    private val canonicalExecutionLogs = bundle.canonicalExecutionLogs.orEmpty()
        .filter { it.workspaceId == id }.sortedBy { it.id }
    private val workspaceDirectionEntries = bundle.workspaceDirectionEntries.orEmpty()
        .filter { it.workspaceId == id || it.targetWorkspaceId == id }.sortedBy { it.id }
    private val workspaceProblems = bundle.workspaceProblems.orEmpty()
        .filter { it.workspaceId == id }.sortedBy { it.id }
    private val workspaceProblemWorkspaceRefs = bundle.workspaceProblemWorkspaceRefs.orEmpty()
        .filter { it.problemId in problemIds }.sortedBy { it.id }
    private val workspaceProblemAttachmentRefs = bundle.workspaceProblemAttachmentRefs.orEmpty()
        .filter { it.problemId in problemIds }.sortedBy { it.id }
    private val hierarchyPlacements = bundle.hierarchyPlacements.orEmpty()
        .filter { it.id in placements }.map { it.copy(syncedAt = null) }.sortedBy { it.id }
    private val hierarchyPlacementGroupScopes = bundle.hierarchyPlacementGroupScopes.orEmpty()
        .filter { it.placementId in placements }.map { it.copy(syncedAt = null) }.sortedBy { it.placementId }
    private val hierarchyPlacementLinkedAppearances = bundle.hierarchyPlacementLinkedAppearances.orEmpty()
        .filter { it.placementId in placements }.map { it.copy(syncedAt = null) }.sortedBy { it.placementId }
    private val memberships = bundle.bigPicturePresentation?.memberships.orEmpty()
        .filter { it.placementId in placements }.map { it.copy(syncedAt = null) }.sortedBy { it.placementId }

    val contentCount = workspaceInboxRecords.count { !it.isDeleted } + workspaceBacklogEntries.count { !it.isDeleted } +
        workspaceProblems.count { !it.isDeleted } + canonicalExecutionLogs.count { !it.isDeleted }
    val linkCount = workspaceBindings.count { !it.isDeleted } + workspaceTagRefs.count { !it.isDeleted } +
        workspaceDirectionEntries.count { !it.isDeleted } + workspaceConnections.count { !it.isDeleted } +
        workspaceCapabilityInstances.count { !it.isDeleted } + workspaceProblemWorkspaceRefs.count { !it.isDeleted } +
        workspaceProblemAttachmentRefs.count { !it.isDeleted }
    val placementCount = hierarchyPlacements.count { !it.isDeleted }
    val example = workspaceInboxRecords.firstOrNull { !it.isDeleted }?.text?.take(120)
        ?: workspaceProblems.firstOrNull { !it.isDeleted }?.title?.take(120)
        ?: canonicalExecutionLogs.firstOrNull { !it.isDeleted }?.description?.take(120)

    val fingerprint by lazy {
        val digest = MessageDigest.getInstance("SHA-256")
        fun add(value: Any?) {
            digest.update(gson.toJson(value).toByteArray(Charsets.UTF_8))
            digest.update(0.toByte())
        }
        add(owner.copy(syncedAt = null, lifecycleResolution = null))
        add(preference)
        add(blocked)
        add(workspaceBindings.size)
        workspaceBindings.forEach(::add)
        add(workspaceCapabilityInstances.size)
        workspaceCapabilityInstances.forEach(::add)
        add(workspaceTagRefs.size)
        workspaceTagRefs.forEach(::add)
        add(workspaceInboxRecords.size)
        workspaceInboxRecords.forEach(::add)
        add(workspaceBacklogEntries.size)
        workspaceBacklogEntries.forEach(::add)
        add(workspaceConnections.size)
        workspaceConnections.forEach(::add)
        add(canonicalExecutionLogs.size)
        canonicalExecutionLogs.forEach(::add)
        add(workspaceDirectionEntries.size)
        workspaceDirectionEntries.forEach(::add)
        add(workspaceProblems.size)
        workspaceProblems.forEach(::add)
        add(workspaceProblemWorkspaceRefs.size)
        workspaceProblemWorkspaceRefs.forEach(::add)
        add(workspaceProblemAttachmentRefs.size)
        workspaceProblemAttachmentRefs.forEach(::add)
        add(hierarchyPlacements.size)
        hierarchyPlacements.forEach(::add)
        add(hierarchyPlacementGroupScopes.size)
        hierarchyPlacementGroupScopes.forEach(::add)
        add(hierarchyPlacementLinkedAppearances.size)
        hierarchyPlacementLinkedAppearances.forEach(::add)
        add(memberships.size)
        memberships.forEach(::add)
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Use existing domain merge stores for validation and persistence. Never synthesize placement identity. */
    fun publishInto(incoming: SnapshotBundle, other: WorkspaceLifecycleBranch, replay: Boolean): SnapshotBundle {
        require(id == other.id && owner.isDeleted != other.owner.isDeleted)
        val deleting = owner.isDeleted
        require(!deleting || !other.blocked) { "Workspace has surviving hierarchy children" }
        val stamp = if (replay) owner.updatedAt else maxOf(System.currentTimeMillis(), owner.updatedAt, other.owner.updatedAt)
        val version = if (replay) owner.version else Math.addExact(maxOf(owner.version, other.owner.version), 1L)
        val selected = owner.copy(version = version, updatedAt = stamp, syncedAt = null, lifecycleResolution = null)
        val presentation = incoming.bigPicturePresentation ?: BigPicturePresentationSnapshot()
        val result = incoming.copy(
            workspaces = incoming.workspaces.orEmpty().map { if (it.id == id) selected else it },
            workspaceBindings = project(incoming.workspaceBindings, workspaceBindings, other.workspaceBindings,
                deleting, replay, { it.id }, { it.version }) { row, revision ->
                row.copy(version = revision, updatedAt = maxOf(stamp, row.updatedAt), syncedAt = null, isDeleted = deleting || row.isDeleted)
            },
            workspaceCapabilityInstances = project(incoming.workspaceCapabilityInstances, workspaceCapabilityInstances, other.workspaceCapabilityInstances,
                deleting, replay, { it.id }, { it.version }) { row, revision ->
                row.copy(version = revision, updatedAt = maxOf(stamp, row.updatedAt), syncedAt = null, isDeleted = deleting || row.isDeleted)
            },
            workspaceTagRefs = project(incoming.workspaceTagRefs, workspaceTagRefs, other.workspaceTagRefs,
                deleting, replay, { it.workspaceId to it.normalizedTag }, { it.version }) { row, revision ->
                row.copy(version = revision, updatedAt = maxOf(stamp, row.updatedAt), syncedAt = null, isDeleted = deleting || row.isDeleted)
            },
            workspaceInboxRecords = project(incoming.workspaceInboxRecords, workspaceInboxRecords, other.workspaceInboxRecords,
                deleting, replay, { it.id }, { it.version }) { row, revision ->
                row.copy(version = revision, updatedAt = maxOf(stamp, row.updatedAt), isDeleted = deleting || row.isDeleted)
            },
            workspaceBacklogEntries = project(incoming.workspaceBacklogEntries, workspaceBacklogEntries, other.workspaceBacklogEntries,
                deleting, replay, { it.id }, { it.version }) { row, revision ->
                row.copy(version = revision, updatedAt = maxOf(stamp, row.updatedAt), isDeleted = deleting || row.isDeleted)
            },
            workspaceConnections = project(incoming.workspaceConnections, workspaceConnections, other.workspaceConnections,
                deleting, replay, { it.id }, { it.version }) { row, revision ->
                row.copy(version = revision, updatedAt = maxOf(stamp, row.updatedAt), isDeleted = deleting || row.isDeleted)
            },
            canonicalExecutionLogs = project(incoming.canonicalExecutionLogs, canonicalExecutionLogs, other.canonicalExecutionLogs,
                deleting, replay, { it.id }, { it.version }) { row, revision ->
                row.copy(version = revision, updatedAt = maxOf(stamp, row.updatedAt), isDeleted = deleting || row.isDeleted)
            },
            workspaceDirectionEntries = project(incoming.workspaceDirectionEntries, workspaceDirectionEntries, other.workspaceDirectionEntries,
                deleting, replay, { it.id }, { it.version }) { row, revision ->
                row.copy(version = revision, updatedAt = maxOf(stamp, row.updatedAt), isDeleted = deleting || row.isDeleted)
            },
            workspaceProblems = project(incoming.workspaceProblems, workspaceProblems, other.workspaceProblems,
                deleting, replay, { it.id }, { it.version }) { row, revision ->
                row.copy(version = revision, updatedAt = maxOf(stamp, row.updatedAt), isDeleted = deleting || row.isDeleted)
            },
            workspaceProblemWorkspaceRefs = project(incoming.workspaceProblemWorkspaceRefs, workspaceProblemWorkspaceRefs, other.workspaceProblemWorkspaceRefs,
                deleting, replay, { it.id }, { it.version }) { row, revision ->
                row.copy(version = revision, updatedAt = maxOf(stamp, row.updatedAt), isDeleted = deleting || row.isDeleted)
            },
            workspaceProblemAttachmentRefs = project(incoming.workspaceProblemAttachmentRefs, workspaceProblemAttachmentRefs, other.workspaceProblemAttachmentRefs,
                deleting, replay, { it.id }, { it.version }) { row, revision ->
                row.copy(version = revision, updatedAt = maxOf(stamp, row.updatedAt), isDeleted = deleting || row.isDeleted)
            },
            hierarchyPlacements = project(incoming.hierarchyPlacements, hierarchyPlacements, other.hierarchyPlacements,
                deleting, replay, { it.id }, { it.version }) { row, revision ->
                row.copy(version = revision, updatedAt = maxOf(stamp, row.updatedAt), syncedAt = null, isDeleted = deleting || row.isDeleted)
            },
            hierarchyPlacementGroupScopes = project(incoming.hierarchyPlacementGroupScopes, hierarchyPlacementGroupScopes, other.hierarchyPlacementGroupScopes,
                deleting, replay, { it.placementId }, { it.version }) { row, revision ->
                row.copy(version = revision, updatedAt = maxOf(stamp, row.updatedAt), syncedAt = null, isDeleted = deleting || row.isDeleted)
            },
            hierarchyPlacementLinkedAppearances = project(incoming.hierarchyPlacementLinkedAppearances, hierarchyPlacementLinkedAppearances, other.hierarchyPlacementLinkedAppearances,
                deleting, replay, { it.placementId }, { it.version }) { row, revision ->
                row.copy(version = revision, updatedAt = maxOf(stamp, row.updatedAt), syncedAt = null, isDeleted = deleting || row.isDeleted)
            },
            bigPicturePresentation = presentation.copy(
                memberships = project(presentation.memberships, memberships, other.memberships,
                    deleting, replay, { it.placementId }, { it.version }) { row, revision ->
                    row.copy(version = revision, updatedAt = maxOf(stamp, row.updatedAt), syncedAt = null, isDeleted = deleting || row.isDeleted)
                }.orEmpty(),
            ),
        )
        return result
    }

    private fun <T : Any, K> project(
        incoming: List<T>?, selected: List<T>, alternative: List<T>, deleting: Boolean, replay: Boolean,
        key: (T) -> K, version: (T) -> Long, stamp: (T, Long) -> T,
    ): List<T>? {
        if (selected.isEmpty() && alternative.isEmpty()) return incoming
        val chosen = selected.associateBy(key)
        val other = alternative.associateBy(key)
        require(chosen.size == selected.size && other.size == alternative.size)
        val keys = chosen.keys + other.keys
        val result = incoming.orEmpty().filterTo(mutableListOf()) { key(it) !in keys }
        for (id in keys) {
            val current = chosen[id]
            val previous = other[id]
            if (replay) {
                if (current != null) result.add(current)
                continue
            }
            val row = current ?: requireNotNull(previous)
            if (!deleting && (current == null || previous == null)) {
                result.add(row)
                continue
            }
            val latest = maxOf(version(row), previous?.let(version) ?: 0L)
            result.add(stamp(row, Math.addExact(latest, 1L)))
        }
        return result
    }

    private companion object {
        val gson = Gson()
    }
}
