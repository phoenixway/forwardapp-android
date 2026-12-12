package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.data.workspace.WorkspacePreferenceConflicts
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspacePresentationPreferencesEntity

internal suspend fun AppDatabase.mergeWorkspacePresentationPreferences(
    incoming: List<com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSnapshot>?,
) {
    if (incoming.isNullOrEmpty()) return
    val ids = incoming.map { it.workspaceId }
    require(ids.distinct().size == ids.size) {
        "Workspace presentation preferences payload contains duplicate Workspace ids"
    }
    // Validate the complete owner set before applying any preference.
    for (batch in ids.chunked(900)) {
        val present = workspaceDao().existingIds(batch).toHashSet()
        require(present.size == batch.size) {
            "Workspace presentation preferences target missing Workspace ${batch.first { it !in present }}"
        }
    }

    incoming.forEach { candidate ->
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
