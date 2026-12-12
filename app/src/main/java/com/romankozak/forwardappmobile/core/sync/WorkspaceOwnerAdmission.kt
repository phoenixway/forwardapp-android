package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.database.AppDatabase
import java.io.File
import com.romankozak.forwardappmobile.data.workspace.CanonicalWorkspaceTagTransportStore
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.data.orientation.mergeByFreshness
import com.romankozak.forwardappmobile.data.workspace.CanonicalWorkspaceInboxSyncStore
import com.romankozak.forwardappmobile.shared.core.models.orientation.WorkspaceCapabilityState
import com.romankozak.forwardappmobile.shared.core.models.orientation.WorkspaceCapabilityType
import androidx.sqlite.db.SupportSQLiteDatabase
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.toWorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.sync.toWorkspaceSnapshot

/** Called inside the same Room transaction as the committed receipt. */
internal suspend fun AppDatabase.applyWorkspaceOwnerBody(file: File, includeDay: Boolean = false) {
    val sql = openHelper.writableDatabase
    check(sql.inTransaction())
    WorkspaceOwnerJournal(sql).window()
    // The connection-local table bounds JVM memory and enforces evidence within this exact body.
    sql.execSQL("CREATE TEMP TABLE incoming_workspace_owners(id TEXT PRIMARY KEY NOT NULL, used INTEGER NOT NULL DEFAULT 0)")
    val hierarchy = WorkspaceHierarchyCheckpoint(this)
    val links = WorkspaceLinkCheckpoint(this)
    try {
        links.begin()
        val seen = mutableSetOf<Pair<String, String>>()
        val day: (suspend (Map<String, Any?>) -> Unit)? =
            if (includeDay) { row -> applyDayTextChange(row, seen) } else null
        readWorkspaceOwnerBody(file, hierarchy::container, day, acceptOwner = { candidate, complete, blocked, proof, rows ->
            rows.validateWorkspaceDependencies(candidate)
            require(complete || proof == null)
            sql.execSQL("INSERT INTO temp.incoming_workspace_owners(id) VALUES (?)", arrayOf(candidate.id))
            val current = workspaceDao().getById(candidate.id)
            val conflict = current != null && current.isDeleted != candidate.isDeleted
            links.evidence(candidate.id, rows)
            if (current != null) {
                require(current.provenance == "STANDALONE" && current.sourceContextId == null) { "Workspace provenance conflict" }
                if (current.isDeleted != candidate.isDeleted) {
                    requireWorkspaceCoverage(complete && !sql.hasExternalWorkspaceDependencies(candidate.id)) {
                        "Workspace lifecycle requires full dependency exchange"
                    }
                }
                if (current.isDeleted == candidate.isDeleted && current.version == candidate.version && current.updatedAt == candidate.updatedAt) {
                    require(current.copy(syncedAt = null) == candidate) { "Divergent Workspace revision" }
                }
            }
            mergeWorkspaceSubjects(rows, links)
            val snapshot = candidate.toWorkspaceSnapshot().copy(lifecycleResolution = proof)
            val incoming = rows.copy(workspaces = listOf(snapshot))
            if (conflict || proof != null) {
                mergeWithWorkspaceReview(incoming, { sql.workspaceDependencyRows(candidate.id).snapshot(candidate.id) },
                    localChild = conflict && hierarchy.localBlocker(candidate.id), remoteChild = blocked) {
                    applyWorkspaceBranch(current, it, links, hierarchy, conflict)
                }
            } else {
                applyWorkspaceBranch(current, incoming, links, hierarchy, false)
            }
        }, acceptPreference = { preference ->
            sql.compileStatement("UPDATE temp.incoming_workspace_owners SET used=1 WHERE id=? AND used=0").use { statement ->
                statement.bindString(1, preference.workspaceId)
                require(statement.executeUpdateDelete() == 1) { "Missing owner evidence or duplicate preference" }
            }
            mergeWorkspacePresentationPreferences(listOf(preference))
        })
        links.finish()
        hierarchy.finish()
    } finally {
        hierarchy.close()
        links.close()
        sql.execSQL("DROP TABLE temp.incoming_workspace_owners")
    }
}

internal fun SnapshotBundle.validateWorkspaceDependencies(owner: WorkspaceEntity) {
    val capabilities = workspaceCapabilityInstances.orEmpty().associateBy { it.id }
    val keys = hashSetOf<Pair<String, String>>()
    for (capability in capabilities.values) {
        require(capability.workspaceId == owner.id && capability.instanceKey.isNotBlank())
        require(keys.add(capability.capabilityType to capability.instanceKey)) { "Duplicate logical capability" }
        WorkspaceCapabilityType.valueOf(capability.capabilityType)
        WorkspaceCapabilityState.valueOf(capability.state)
        require(!owner.isDeleted || capability.isDeleted)
    }
    for (item in workspaceInboxRecords.orEmpty()) {
        require(item.workspaceId == owner.id && (!owner.isDeleted || item.isDeleted))
        require(capabilities[item.capabilityInstanceId]?.capabilityType == WorkspaceCapabilityType.INBOX.name) {
            "Missing INBOX capability in Workspace branch"
        }
    }
    require(workspaceBindings.orEmpty().all { it.workspaceId == owner.id && (!owner.isDeleted || it.isDeleted) })
    require(workspaceTagRefs.orEmpty().all { it.workspaceId == owner.id && (!owner.isDeleted || it.isDeleted) })
    for (link in workspaceDirectionEntries.orEmpty()) {
        require(!owner.isDeleted || link.isDeleted)
        if (link.workspaceId == owner.id) {
            require(capabilities[link.capabilityInstanceId]?.capabilityType == WorkspaceCapabilityType.DIRECTION.name)
        } else {
            require(link.targetWorkspaceId == owner.id && link.orientationId == null && link.workspaceId.isNotBlank())
        }
    }
    val placements = hierarchyPlacements.orEmpty().associateBy { it.id }
    for (row in hierarchyPlacementLinkedAppearances.orEmpty()) {
        val placement = requireNotNull(placements[row.placementId])
        require(row.hierarchyId == placement.hierarchyId && (!placement.isDeleted || row.isDeleted))
    }
    for (row in bigPicturePresentation?.memberships.orEmpty()) {
        val placement = requireNotNull(placements[row.placementId])
        // H1 preserves membership history for retired occurrences as an inactive edge.
        require(row.hierarchyId == placement.hierarchyId)
    }
    for (placement in placements.values) {
        require(placement.targetId == owner.id && (!owner.isDeleted || placement.isDeleted))
    }
}

private suspend fun AppDatabase.applyWorkspaceBranch(
    current: WorkspaceEntity?, plan: SnapshotBundle, links: WorkspaceLinkCheckpoint,
    hierarchy: WorkspaceHierarchyCheckpoint, reviewed: Boolean,
) {
    val owner = requireNotNull(plan.workspaces).single().toWorkspaceEntity()
    plan.validateWorkspaceDependencies(owner)
    if (current == null || owner.version > current.version ||
        (owner.version == current.version && owner.updatedAt > current.updatedAt)) {
        workspaceDao().upsert(listOf(owner))
    }
    CanonicalWorkspaceTagTransportStore(this).mergeIncoming(plan.workspaceTagRefs)
    links.stage(plan, reviewed)
    val incoming = plan.workspaceCapabilityInstances.orEmpty()
    if (incoming.isNotEmpty()) {
        val existing = incoming.map { it.id }.chunked(900).flatMap { orientationDao().getWorkspaceCapabilitiesByIds(it) }
        val byId = existing.associateBy { it.id }
        for (row in incoming) {
            val local = byId[row.id] ?: continue
            require(local.workspaceId == owner.id && local.capabilityType == row.capabilityType &&
                local.instanceKey == row.instanceKey && local.createdAt == row.createdAt) { "Capability identity changed" }
            if (local.version == row.version && local.updatedAt == row.updatedAt) {
                require(local.copy(syncedAt = null) == row) { "Divergent capability revision" }
            }
        }
        val winners = mergeByFreshness(existing, incoming, { it.id }, { it.version }, { it.updatedAt })
        if (winners.isNotEmpty()) orientationDao().upsertWorkspaceCapabilities(winners)
    }
    if (!plan.workspaceInboxRecords.isNullOrEmpty()) {
        CanonicalWorkspaceInboxSyncStore(this, workspaceInboxRecordDao(), workspaceDao(), orientationDao())
            .mergeIncoming(plan.workspaceInboxRecords)
    }
    hierarchy.stage(owner.id, plan)
}

/** A live/deleted decision may only cover dependencies represented on both peers. */
internal fun SupportSQLiteDatabase.hasExternalWorkspaceDependencies(id: String): Boolean =
    query("""SELECT EXISTS(
        SELECT 1 FROM workspace_backlog_entries WHERE workspaceId=?1
        UNION ALL SELECT 1 FROM workspace_connections WHERE workspaceId=?1
        UNION ALL SELECT 1 FROM context_execution_logs WHERE workspaceId=?1
        UNION ALL SELECT 1 FROM workspace_direction_entries e JOIN workspaces w ON w.id=e.workspaceId
            WHERE e.targetWorkspaceId=?1 AND w.provenance!='STANDALONE'
        UNION ALL SELECT 1 FROM workspace_problems WHERE workspaceId=?1
    )""", arrayOf(id)).use { rows -> rows.moveToFirst() && rows.getInt(0) != 0 } || hasPlanningOwnerReference(id)
