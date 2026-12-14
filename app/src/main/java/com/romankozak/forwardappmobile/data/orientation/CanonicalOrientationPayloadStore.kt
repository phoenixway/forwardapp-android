package com.romankozak.forwardappmobile.data.orientation

import com.romankozak.forwardappmobile.sync.datasource.SnapshotMergeOperation
import com.romankozak.forwardappmobile.sync.datasource.measureSnapshotMergeOperation
import com.romankozak.forwardappmobile.sync.datasource.SnapshotMergeCount
import com.romankozak.forwardappmobile.sync.datasource.countSnapshotMerge
import com.romankozak.forwardappmobile.core.context.ContextId
import com.romankozak.forwardappmobile.core.context.SystemContexts
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.hasCanonicalOrientationPayload
import com.romankozak.forwardappmobile.core.data.models.sync.requireValidCanonicalOrientationPayload
import com.romankozak.forwardappmobile.core.data.models.sync.toWorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.sync.withoutEmbeddedWorkspaceTopology
import com.romankozak.forwardappmobile.data.workspace.WorkspaceDao
import com.romankozak.forwardappmobile.shared.core.models.orientation.WorkspaceProvenance

internal suspend fun OrientationDao.storeCanonicalPayload(
    bundle: SnapshotBundle,
    merge: Boolean,
    workspaceDao: WorkspaceDao,
    validateEmbeddedWorkspaceTopology: Boolean,
    retireConvertedAspect: suspend (String) -> Unit = { retireAspectSubtypeForConversion(it) },
) {
    requireValidCanonicalOrientationPayload(bundle)
    if (!bundle.hasCanonicalOrientationPayload()) return
    measureSnapshotMergeOperation(SnapshotMergeOperation.ORIENTATION_VALIDATION) {
        validateCanonicalPayloadReferences(
            bundle = bundle,
            validateEmbeddedWorkspaceTopology = validateEmbeddedWorkspaceTopology,
        )
    }

    val incomingSubjects = requireNotNull(bundle.managedSubjects)
    val subjectsToWrite =
        if (merge) {
            mergeByFreshness(
                local = getAllManagedSubjects(),
                incoming = incomingSubjects,
                id = { it.id },
                version = { it.version },
                updatedAt = { it.updatedAt },
                isTombstone = { it.isDeleted },
            )
        } else {
            incomingSubjects
        }
    val acceptedSubjectIds = subjectsToWrite.mapTo(hashSetOf()) { it.id }
    val localSubjects = getAllManagedSubjects().associateBy { it.id }
    val existingConversions = getSubjectConversions().groupBy { it.subjectId }.mapValues { (_, rows) -> rows.maxBy { it.toSubjectVersion } }
    val incomingConversions = bundle.managedSubjectConversions.orEmpty().filter { it.fromType == "ASPECT" }.associateBy { it.subjectId }
    val localKinds = getAllOrientations().associateBy { it.subjectId }
    requireNotNull(bundle.orientations).filter { it.subjectId in acceptedSubjectIds }.forEach { target ->
        val oldKind = localKinds[target.subjectId]?.kind
        if (oldKind != null && oldKind != target.kind) {
            val oldVersion = requireNotNull(localSubjects[target.subjectId]).version
            require(bundle.managedSubjectConversions.orEmpty().any {
                it.subjectId == target.subjectId && it.formatVersion in setOf(2, 4) && it.fromOrientationKind == oldKind && it.fromSubjectVersion >= oldVersion
            }) { "Orientation kind change requires matching canonical history" }
        }
    }
    subjectsToWrite.forEach { target ->
        existingConversions[target.id]?.let { fact ->
            require(target.subjectType == fact.toType && target.version >= fact.toSubjectVersion) { "Converted subject cannot revert to its former type" }
        }
        localSubjects[target.id]?.takeIf { it.subjectType != target.subjectType }?.let { old ->
            val fact = requireNotNull(incomingConversions[target.id]) { "Subject type change requires conversion evidence" }
            require(old.subjectType == fact.fromType && target.subjectType == fact.toType && old.version <= fact.fromSubjectVersion) { "Conflicting conversion branch" }
            retireConvertedAspect(target.id)
        }
    }
    if (subjectsToWrite.isNotEmpty()) upsertManagedSubjects(subjectsToWrite)

    val orientations = requireNotNull(bundle.orientations).filter { !merge || it.subjectId in acceptedSubjectIds }
    val aspects = requireNotNull(bundle.aspects).filter { !merge || it.subjectId in acceptedSubjectIds }
    if (orientations.isNotEmpty()) upsertOrientations(orientations)
    if (aspects.isNotEmpty()) upsertAspects(aspects)

    bundle.workspaces?.let { rawIncoming ->
        val incoming =
            rawIncoming.map {
                it.withoutEmbeddedWorkspaceTopology()
                    .toWorkspaceEntity()
                    .normalizeProvenanceForPersistence()
            }
        val workspaces =
            mergeByFreshnessIfNeeded(
                merge,
                workspaceDao.getAll(),
                incoming,
                { it.id },
                { it.version },
                { it.updatedAt },
            )
        if (workspaces.isNotEmpty()) workspaceDao.upsert(workspaces)
    }

    val assessmentRows = requireNotNull(bundle.orientationAssessments)
    val revisionRows = requireNotNull(bundle.orientationAssessmentRevisions)
    val winners = if (merge && revisionRows is com.romankozak.forwardappmobile.sync.datasource.IndexedAssessmentRevisions) {
        countSnapshotMerge(SnapshotMergeCount.ASSESSMENT_ROWS, assessmentRows.size)
        countSnapshotMerge(SnapshotMergeCount.REVISION_ROWS, revisionRows.size)
        measureSnapshotMergeOperation(SnapshotMergeOperation.ASSESSMENT_FRESHNESS) {
            planAssessmentWinners(assessmentRows, revisionRows).also { (assessments, revisions) ->
                countSnapshotMerge(SnapshotMergeCount.ASSESSMENT_WINNERS, assessments.cardinality())
                countSnapshotMerge(SnapshotMergeCount.REVISION_WINNERS, revisions.cardinality())
            }
        }
    } else null
    val assessments = if (winners != null) emptyList() else mergeByFreshnessIfNeeded(
        merge, getAllAssessments(), assessmentRows, { it.orientationId }, { it.version }, { it.updatedAt }, { it.isDeleted },
    )
    val revisions = if (winners != null) emptyList() else mergeByFreshnessIfNeeded(
        merge, getAllAssessmentRevisions(), revisionRows, { it.id }, { it.version }, { it.updatedAt },
    )
    val scoringOverrides =
        bundle.orientationScoringOverrides?.let { incoming ->
            mergeByFreshnessIfNeeded(
                merge,
                getAllScoringOverrides(),
                incoming,
                { it.orientationId },
                { it.version },
                { it.updatedAt },
                { it.isDeleted },
            )
        }.orEmpty()
    val mappings =
        mergeByFreshnessIfNeeded(
            merge,
            getAllLegacyMappings(),
            requireNotNull(bundle.legacySubjectMappings),
            { it.id },
            { it.version },
            { it.updatedAt },
        )
    val relations =
        mergeByFreshnessIfNeeded(
            merge,
            getAllOrientationRelations(),
            requireNotNull(bundle.orientationRelations),
            { it.id },
            { it.version },
            { it.updatedAt },
            { it.isDeleted },
        )
    val aspectRefs =
        mergeByFreshnessIfNeeded(
            merge,
            getAllAspectOrientationRefs(),
            requireNotNull(bundle.aspectOrientationRefs),
            { it.id },
            { it.version },
            { it.updatedAt },
            { it.isDeleted },
        )
    val bindings =
        mergeByFreshnessIfNeeded(
            merge,
            getAllWorkspaceBindings(),
            requireNotNull(bundle.workspaceBindings),
            { it.id },
            { it.version },
            { it.updatedAt },
            { it.isDeleted },
        )
    val capabilities =
        mergeByFreshnessIfNeeded(
            merge,
            getAllWorkspaceCapabilities(),
            requireNotNull(bundle.workspaceCapabilityInstances),
            { it.id },
            { it.version },
            { it.updatedAt },
        )
    val views =
        mergeByFreshnessIfNeeded(
            merge,
            getAllSavedViews(),
            requireNotNull(bundle.savedOrientationViews),
            { it.id },
            { it.version },
            { it.updatedAt },
        )

    winners?.second?.let { selected ->
        measureSnapshotMergeOperation(SnapshotMergeOperation.ASSESSMENT_REVISION_REPLAY) {
            selected.writeSelected(revisionRows, ::upsertAssessmentRevisions)
        }
    }
    if (revisions.isNotEmpty()) upsertAssessmentRevisions(revisions)
    if (scoringOverrides.isNotEmpty()) upsertScoringOverrides(scoringOverrides)
    winners?.first?.let { selected ->
        measureSnapshotMergeOperation(SnapshotMergeOperation.CURRENT_ASSESSMENT_REPLAY) {
            selected.writeSelected(assessmentRows, ::upsertAssessments)
        }
    }
    if (assessments.isNotEmpty()) upsertAssessments(assessments)
    if (mappings.isNotEmpty()) upsertLegacyMappings(mappings)
    if (relations.isNotEmpty()) upsertOrientationRelations(relations)
    if (aspectRefs.isNotEmpty()) upsertAspectOrientationRefs(aspectRefs)
    if (bindings.isNotEmpty()) upsertWorkspaceBindings(bindings)
    if (capabilities.isNotEmpty()) upsertWorkspaceCapabilities(capabilities)
    if (views.isNotEmpty()) upsertSavedViews(views)
    // Incoming validity alone is insufficient: a peer may carry an older live
    // subject plus a new edge, while our newer local subject is tombstoned.
    // Production callers own the Room transaction, so rejection rolls back all writes.
    requireLiveSemanticEndpoints(getAllManagedSubjects(), getAllOrientationRelations(),
        getAllAspectOrientationRefs(), getAllWorkspaceBindings(), getAllAspects())
}

private fun WorkspaceEntity.normalizeProvenanceForPersistence(): WorkspaceEntity {
    val rawProvenance: String? = provenance
    return when (rawProvenance) {
        null ->
            copy(
                provenance = WorkspaceProvenance.CONTEXT_BACKED.name,
                sourceContextId = id,
            )

        WorkspaceProvenance.CONTEXT_BACKED.name -> {
            require(sourceContextId == null || sourceContextId == id) {
                "Context-backed Workspace $id must use itself as sourceContextId"
            }
            if (sourceContextId == null) copy(sourceContextId = id) else this
        }

        WorkspaceProvenance.CANONICAL_ONLY.name -> {
            require(sourceContextId == null) {
                "Canonical-only Workspace $id must not have sourceContextId"
            }
            this
        }

        WorkspaceProvenance.STANDALONE.name -> {
            require(!SystemContexts.isSystem(ContextId(id))) {
                "Reserved System Workspace $id cannot use standalone provenance"
            }
            require(sourceContextId == null) {
                "Standalone Workspace $id must not have sourceContextId"
            }
            this
        }

        else -> throw IllegalArgumentException("Unknown Workspace provenance '$rawProvenance' for $id")
    }
}

private fun <T> mergeByFreshnessIfNeeded(
    merge: Boolean,
    local: List<T>,
    incoming: List<T>,
    id: (T) -> String,
    version: (T) -> Long,
    updatedAt: (T) -> Long,
    isTombstone: (T) -> Boolean = { false },
): List<T> = if (merge) mergeByFreshness(local, incoming, id, version, updatedAt, isTombstone) else incoming

/** Returns only incoming winners, so local rows are never rewritten or re-acknowledged. */
internal fun <T> mergeByFreshness(
    local: List<T>,
    incoming: List<T>,
    id: (T) -> String,
    version: (T) -> Long,
    updatedAt: (T) -> Long,
    isTombstone: (T) -> Boolean = { false },
): List<T> {
    val localById = local.associateBy(id)
    return incoming.filter { candidate ->
        val current = localById[id(candidate)] ?: return@filter true
        // Wall-clock skew cannot resurrect a semantic tombstone at the same version.
        if (isTombstone(current) && !isTombstone(candidate) && version(candidate) <= version(current)) return@filter false
        version(candidate) > version(current) ||
            (version(candidate) == version(current) && updatedAt(candidate) > updatedAt(current))
    }
}
