// Модуль :core-data-interfaces
package com.romankozak.forwardappmobile.sync.datasource

import com.romankozak.forwardappmobile.core.data.models.entities.Goal
import com.romankozak.forwardappmobile.core.data.models.entities.AttachmentEntity
import com.romankozak.forwardappmobile.core.data.models.entities.ContextAttachmentCrossRef
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.SyncChange

interface MergeLocalDataSource {
    suspend fun getGoals(): List<Goal>
    suspend fun insertGoals(goals: List<Goal>)
    suspend fun insertAttachments(attachments: List<AttachmentEntity>)
    suspend fun insertContextAttachmentLinks(links: List<ContextAttachmentCrossRef>)

    suspend fun applyChanges(changes: List<SyncChange>)
    suspend fun applySnapshotBundle(bundle: SnapshotBundle)
    /** Full image promoted in the same Room transaction as a negotiated delivery receipt. */
    suspend fun applyRoomCheckpoint(bundle: SnapshotBundle, prepare: suspend () -> Unit) {
        error("Room checkpoint merge is unavailable")
    }

    suspend fun applyIndexedSnapshot(bundle: SnapshotBundle, prepare: suspend () -> Unit) {
        error("Staged Wi-Fi merge is unavailable")
    }

    /**
     * Applies a user-selected snapshot subset through normal merge semantics.
     *
     * The only transport distinction is that coupled occurrence provenance is
     * a validated delta rather than a full peer snapshot.
     */
    suspend fun applySelectiveSnapshotBundle(bundle: SnapshotBundle)
}
