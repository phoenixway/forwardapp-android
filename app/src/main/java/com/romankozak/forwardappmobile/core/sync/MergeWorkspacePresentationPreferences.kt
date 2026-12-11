package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.data.workspace.WorkspacePreferenceConflicts
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspacePresentationPreferencesEntity

internal suspend fun AppDatabase.mergeWorkspacePresentationPreferences(
    incoming: List<com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSnapshot>?,
) {
    if (incoming == null) return

    val workspaceIds =
        workspaceDao()
            .getAll()
            .asSequence()
            .mapTo(hashSetOf()) { it.id }

    require(incoming.map { it.workspaceId }.distinct().size == incoming.size) {
        "Workspace presentation preferences payload contains duplicate Workspace ids"
    }

    incoming.forEach { candidate ->
        require(candidate.workspaceId in workspaceIds) {
            "Workspace presentation preferences target missing Workspace ${candidate.workspaceId}"
        }

        val local =
            workspacePresentationPreferencesDao()
                .getRaw(candidate.workspaceId)

        val shouldApply =
            local == null ||
                candidate.version > local.version ||
                (
                    candidate.version == local.version &&
                        candidate.updatedAt > local.updatedAt
                )

        if (local != null && candidate.version == local.version && candidate.updatedAt == local.updatedAt &&
            candidate != local.toTransportSnapshot()) {
            workspacePreferenceConflictDao().remember(WorkspacePreferenceConflicts.candidate(candidate))
        } else if (shouldApply) {
            workspacePresentationPreferencesDao().upsert(
                WorkspacePresentationPreferencesEntity(
                    workspaceId = candidate.workspaceId,
                    defaultViewModeName = candidate.defaultViewModeName,
                    isAttachmentsExpanded = candidate.isAttachmentsExpanded,
                    showCheckboxes = candidate.showCheckboxes,
                    createdAt = candidate.createdAt,
                    updatedAt = candidate.updatedAt,
                    syncedAt = null,
                    version = candidate.version,
                ),
            )
        }
    }
}
