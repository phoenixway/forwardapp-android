package com.romankozak.forwardappmobile.features.planning

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Topic
import androidx.compose.runtime.Composable
import com.romankozak.forwardappmobile.core.data.models.entities.planning.*
import com.romankozak.forwardappmobile.core.navigation.NavTarget
import com.romankozak.forwardappmobile.data.entitybrowser.CanonicalEntityCatalogRepository
import com.romankozak.forwardappmobile.data.orientation.OrientationDao
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningReferenceRepository
import com.romankozak.forwardappmobile.features.entitybrowser.*
import com.romankozak.forwardappmobile.ui.components.listitem.UnifiedMetaChip
import kotlinx.coroutines.flow.combine

/** Explicit SOURCE only; neither participation nor RELATED establishes the basis of an item. */
internal fun projectPlanningReferenceSources(
    rows: List<PlanningReferenceEntity>,
    catalog: List<CanonicalEntitySummary>,
    ownerKind: PlanningReferenceOwnerKind,
    targetKinds: Set<PlanningReferenceTargetKind> = setOf(PlanningReferenceTargetKind.ORIENTATION),
): Map<String, CanonicalEntitySummary> {
    val entities = catalog.associateBy { it.ref }
    return rows.filter {
        !it.isDeleted && it.ownerKind == ownerKind.name && it.role == PlanningReferenceRole.SOURCE.name
    }.groupBy { it.ownerId }.mapNotNull { (ownerId, candidates) ->
        if (ownerId.isBlank()) return@mapNotNull null
        if (ownerKind == PlanningReferenceOwnerKind.TACTICAL_MISSION &&
            ownerId.toLongOrNull()?.takeIf { it > 0 }?.toString() != ownerId) return@mapNotNull null
        val target = candidates.singleOrNull()?.badgeTarget(targetKinds) ?: return@mapNotNull null
        entities[target]?.let { ownerId to it }
    }.toMap()
}

internal data class PlanningReferenceBadgeSnapshot(
    val sources: Map<String, CanonicalEntitySummary> = emptyMap(),
    val embodiments: Map<CanonicalEntityRef, CanonicalEntityRef.Workspace> = emptyMap(),
    val related: Map<String, List<CanonicalEntitySummary>> = emptyMap(),
) {
    fun destination(ref: CanonicalEntityRef): NavTarget? {
        if (sources.values.none { it.ref == ref } && related.values.none { links -> links.any { it.ref == ref } }) return null
        return (embodiments[ref] ?: ref).planningNavigationTarget()
    }
}

/** RELATED is an explicit Properties reference, not inferred participation or semantic nesting. */
internal fun projectPlanningRelatedEntities(
    rows: List<PlanningReferenceEntity>,
    catalog: List<CanonicalEntitySummary>,
    ownerKind: PlanningReferenceOwnerKind,
    targetKinds: Set<PlanningReferenceTargetKind> = setOf(PlanningReferenceTargetKind.ORIENTATION),
): Map<String, List<CanonicalEntitySummary>> {
    val entities = catalog.associateBy { it.ref }
    return rows.filter {
        !it.isDeleted && it.ownerKind == ownerKind.name && it.role == PlanningReferenceRole.RELATED.name &&
            it.ownerId.isNotBlank() &&
            (ownerKind != PlanningReferenceOwnerKind.TACTICAL_MISSION ||
                it.ownerId.toLongOrNull()?.takeIf { id -> id > 0 }?.toString() == it.ownerId)
    }.groupBy { it.ownerId }.mapValues { (_, refs) ->
        refs.mapNotNull { row -> row.badgeTarget(targetKinds)?.let(entities::get) }.distinctBy { it.ref }
            .sortedWith(compareBy({ it.title.lowercase(java.util.Locale.ROOT) }, { it.ref.id }, { it.ref.entityClass.name }))
    }.filterValues { it.isNotEmpty() }
}

private fun PlanningReferenceEntity.badgeTarget(targetKinds: Set<PlanningReferenceTargetKind>): CanonicalEntityRef? {
    if (targetId.isBlank()) return null
    return targetKinds.firstOrNull { it.name == targetKind }?.let { PlanningReferenceTarget(it, targetId).toCanonicalRef() }
}

/** Three bulk reactive snapshots shared by all rows, never per-card queries. */
internal fun observePlanningReferenceBadges(
    references: CanonicalPlanningReferenceRepository,
    catalog: CanonicalEntityCatalogRepository,
    orientationDao: OrientationDao,
    ownerKind: PlanningReferenceOwnerKind,
    targetKinds: Set<PlanningReferenceTargetKind> = setOf(PlanningReferenceTargetKind.ORIENTATION),
) = combine(references.observeAll(), catalog.observeCatalog(), orientationDao.observeWorkspaceBindings()) { rows, entities, bindings ->
    PlanningReferenceBadgeSnapshot(
        projectPlanningReferenceSources(rows, entities, ownerKind, targetKinds),
        resolveOperationalEmbodiments(bindings, entities),
        projectPlanningRelatedEntities(rows, entities, ownerKind, targetKinds),
    )
}

@Composable
internal fun PlanningEntityReferenceBadge(entity: CanonicalEntitySummary, related: Boolean = false, onOpen: () -> Unit) {
    val icon = when (entity.ref.entityClass) {
        CanonicalEntityClass.ORIENTATION -> Icons.Outlined.Explore
        CanonicalEntityClass.ASPECT -> Icons.Outlined.Category
        CanonicalEntityClass.WORKSPACE -> Icons.Outlined.Topic
    }
    UnifiedMetaChip(text = "${if (related) "Пов’язано" else "На основі"} · ${entity.title}", icon = icon, onClick = onOpen)
}
