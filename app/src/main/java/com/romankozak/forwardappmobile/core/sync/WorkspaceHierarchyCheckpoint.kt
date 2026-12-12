package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.BigPictureContainerSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.BigPictureMembershipSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.BigPicturePresentationSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.HierarchyPlacementLinkedAppearanceSnapshot
import com.romankozak.forwardappmobile.data.hierarchy.CanonicalHierarchyPlacementLinkedAppearanceSyncStore
import com.romankozak.forwardappmobile.data.hierarchy.CanonicalHierarchyPlacementSyncStore
import com.romankozak.forwardappmobile.data.hierarchy.container.BigPicturePresentationRepository
import com.romankozak.forwardappmobile.database.AppDatabase

/** The sender must reject an oversized projection before persisting an undeliverable body. */
internal class WorkspacePresentationBudget {
    private var remaining = WORKSPACE_RECORD_CHARS
    private var rows = 2048

    fun include(branch: SnapshotBundle) {
        branch.hierarchyPlacementLinkedAppearances.orEmpty().forEach {
            remaining -= it.placementId.length
            rows--
        }
        branch.bigPicturePresentation?.memberships.orEmpty().forEach {
            remaining -= it.placementId.length + it.containerId.length
            rows--
        }
        requireWorkspaceCoverage(remaining >= 0 && rows >= 0) { "H1 checkpoint exceeds review budget" }
    }
}

/** Stage exact occurrences first. Validate the mixed H1 graph once all owners and containers are known. */
internal class WorkspaceHierarchyCheckpoint(private val db: AppDatabase) {
    private val sql = db.openHelper.writableDatabase
    private val placements = CanonicalHierarchyPlacementSyncStore(db)
    private val memberships = mutableListOf<BigPictureMembershipSnapshot>()
    private val linked = mutableListOf<HierarchyPlacementLinkedAppearanceSnapshot>()
    private val containers = mutableListOf<BigPictureContainerSnapshot>()
    private var savedBlockers = false
    private val budget = WorkspacePresentationBudget()
    private var validate = false

    fun localBlocker(id: String): Boolean {
        validate = true
        if (!savedBlockers) return sql.workspaceDeletionBlocked(id)
        return sql.query("SELECT 1 FROM temp.workspace_blockers WHERE id=?", arrayOf(id)).use { it.moveToFirst() }
    }

    suspend fun stage(id: String, branch: SnapshotBundle) {
        val rows = branch.hierarchyPlacements.orEmpty()
        if (rows.isEmpty()) return
        sql.requireUnscopedWorkspacePlacements(id)
        if (!savedBlockers) {
            // Later reviews must see the local graph as it was before any sibling in this packet moved.
            sql.execSQL("CREATE TEMP TABLE workspace_blockers(id TEXT PRIMARY KEY NOT NULL)")
            sql.execSQL("INSERT OR IGNORE INTO temp.workspace_blockers $BLOCKING_PLACEMENTS")
            savedBlockers = true
        }
        validate = true
        placements.stageWorkspacePlacements(rows)
        budget.include(branch)
        linked.addAll(branch.hierarchyPlacementLinkedAppearances.orEmpty())
        memberships.addAll(branch.bigPicturePresentation?.memberships.orEmpty())
    }

    fun container(row: DependencyRow) {
        require(containers.size < 2048)
        containers.add(BigPictureContainerSnapshot(row.required("id"), row.required("hierarchyId"), row.required("title"),
            row["anchorPlacementId"] as String?, row["parentContainerId"] as String?, row.required("siblingOrder"),
            row.required("createdAt"), row.required("updatedAt"), null, row.required("isDeleted"), row.required("version")))
        validate = true
    }

    suspend fun finish() {
        if (!validate) return
        placements.requireCurrentHierarchyValid()
        val presentation = BigPicturePresentationRepository(db)
        if (containers.isNotEmpty() || memberships.isNotEmpty()) {
            presentation.merge(BigPicturePresentationSnapshot(containers, memberships))
        }
        CanonicalHierarchyPlacementLinkedAppearanceSyncStore(db).mergeIncoming(linked)
        presentation.requireCurrentUnifiedStructuralGraphValid()
    }

    fun close() {
        if (savedBlockers) sql.execSQL("DROP TABLE temp.workspace_blockers")
    }
}
