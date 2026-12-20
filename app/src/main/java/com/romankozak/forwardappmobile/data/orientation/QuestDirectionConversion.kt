package com.romankozak.forwardappmobile.data.orientation

import com.romankozak.forwardappmobile.core.data.models.entities.ArcQuestSourceType
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.*
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.shared.core.domain.orientation.historicalAssessmentKinds
import com.romankozak.forwardappmobile.shared.core.models.orientation.*

/** Compatibility carriers keep their identity; only verified semantic history admits a new kind. */
internal fun hasQuestSemanticKind(
    subject: ManagedSubjectEntity,
    orientation: OrientationEntity,
    conversions: List<ManagedSubjectConversionEntity>,
): Boolean {
    val facts = conversions.filter { it.subjectId == subject.id }
    if (orientation.kind == OrientationKind.QUEST.name) return facts.isEmpty()
    if (orientation.kind != OrientationKind.DIRECTION.name) return false
    val fact = facts.singleOrNull()?.takeIf { it.formatVersion == 4 } ?: return false
    return runCatching {
        historicalAssessmentKinds(listOf(fact.toConversionEvidence()), OrientationKind.DIRECTION, subject.version)
    }.isSuccess
}

/** Caller owns the read/write transaction. Other historical provenance is never adopted. */
internal suspend fun canConvertQuestSource(db: AppDatabase, id: String): Boolean {
    val mappings = db.orientationDao().getAllLegacyMappings().filter { it.subjectId == id }
    if (mappings.isEmpty()) return true
    val mapping = mappings.singleOrNull() ?: return false
    if (mapping.sourceType != LegacyOrientationSourceType.ARC_QUEST.name ||
        mapping.state != LegacySubjectMappingState.CUT_OVER.name || mapping.isDeleted ||
        id != LegacySubjectUuid.resolve(LegacySubjectRef(LegacyOrientationSourceType.ARC_QUEST, mapping.sourceId))
    ) return false
    val carrier = db.arcQuestDao().getById(mapping.sourceId) ?: return false
    // Removing the original participation does not retire the reusable semantic Quest.
    return carrier.sourceType == ArcQuestSourceType.MANUAL.name
}

/** Coherent semantic frame for compatibility observers. */
data class QuestSemanticState(
    val subjects: List<ManagedSubjectEntity>,
    val orientations: List<OrientationEntity>,
    val mappings: List<LegacySubjectMappingEntity>,
    val conversions: List<ManagedSubjectConversionEntity>,
)
