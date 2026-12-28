package com.romankozak.forwardappmobile.data.planning

import androidx.room.withTransaction
import com.romankozak.forwardappmobile.core.data.models.entities.planning.*
import com.romankozak.forwardappmobile.data.orientation.CanonicalAspectRepository
import com.romankozak.forwardappmobile.data.orientation.CanonicalOrientationRepository
import com.romankozak.forwardappmobile.data.workspace.CanonicalWorkspaceRepository
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.features.entitybrowser.CanonicalEntityClass
import com.romankozak.forwardappmobile.features.semantic.creatableOrientationKinds
import com.romankozak.forwardappmobile.shared.core.models.orientation.OrientationKind
import javax.inject.Inject

/** New identity and its RELATED reference commit together, including normal Workspace placement. */
class PlanningRelatedEntityCreationRepository @Inject constructor(
    private val db: AppDatabase,
    private val orientations: CanonicalOrientationRepository,
    private val aspects: CanonicalAspectRepository,
    private val workspaces: CanonicalWorkspaceRepository,
    private val references: CanonicalPlanningReferenceRepository,
) {
    suspend fun createAndAttach(
        owner: PlanningReferenceOwner,
        entityClass: CanonicalEntityClass,
        title: String,
        orientationKind: OrientationKind?,
        forward: Boolean = false,
    ): String = db.withTransaction {
        require(owner.kind == PlanningReferenceOwnerKind.DAY_TASK) { "Expected a Day task" }
        references.requireOwner(owner, live = true)
        val name = title.trim()
        require(name.isNotEmpty()) { "Вкажіть назву" }
        val target = when (entityClass) {
            CanonicalEntityClass.ORIENTATION -> {
                require(orientationKind in creatableOrientationKinds) { "Оберіть тип орієнтира" }
                PlanningReferenceTarget(PlanningReferenceTargetKind.ORIENTATION,
                    orientations.createOrientation(requireNotNull(orientationKind), name))
            }
            CanonicalEntityClass.ASPECT -> PlanningReferenceTarget(PlanningReferenceTargetKind.ASPECT, aspects.create(name))
            CanonicalEntityClass.WORKSPACE -> PlanningReferenceTarget(PlanningReferenceTargetKind.WORKSPACE, workspaces.create(name))
        }
        references.attachTaskRelated(owner, target, forward)
        target.id
    }
}
