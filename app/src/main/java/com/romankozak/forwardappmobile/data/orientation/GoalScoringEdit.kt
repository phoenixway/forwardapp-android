package com.romankozak.forwardappmobile.data.orientation

import com.romankozak.forwardappmobile.core.data.models.entities.Goal
import com.romankozak.forwardappmobile.shared.core.models.orientation.LegacyOrientationSourceType
import com.romankozak.forwardappmobile.shared.core.models.orientation.LegacySubjectRef
import com.romankozak.forwardappmobile.shared.core.models.orientation.OrientationAssessment
import com.romankozak.forwardappmobile.shared.core.models.orientation.OrientationScoringOverride

/** A compatibility edit may change one coordinate of an assessment received from a peer.
 * Only a change of evaluation state requires interpreting the whole input again. */
internal fun projectGoalScoringEdit(
    before: Goal,
    edited: Goal,
    current: OrientationAssessment,
    policy: OrientationScoringOverride,
): CanonicalScoringProjection? {
    val status = before.scoringStatus != edited.scoringStatus
    val importance = before.valueImportance != edited.valueImportance
    val impact = before.valueImpact != edited.valueImpact
    val effort = before.effort != edited.effort
    val cost = before.cost != edited.cost
    val risk = before.risk != edited.risk
    val effortWeight = before.weightEffort != edited.weightEffort
    val costWeight = before.weightCost != edited.weightCost
    val riskWeight = before.weightRisk != edited.weightRisk
    if (!status && !importance && !impact && !effort && !cost && !risk &&
        !effortWeight && !costWeight && !riskWeight) return null

    val projection = projectLegacyScoringToCanonical(
        current = current,
        source = LegacySubjectRef(LegacyOrientationSourceType.GOAL, edited.id),
        input = LegacyScoringInput(
            importance = edited.valueImportance, impact = edited.valueImpact,
            effort = edited.effort, cost = edited.cost, risk = edited.risk,
            effortWeight = edited.weightEffort, costWeight = edited.weightCost,
            riskWeight = edited.weightRisk, scoringStatus = edited.scoringStatus,
        ),
        preserveCanonicalImportanceImpact = false,
    )
    if (status) return projection

    val axes = projection.assessment
    val overrides = projection.scoringOverride
    return CanonicalScoringProjection(
        assessment = current.copy(
            importance = if (importance) axes.importance else current.importance,
            impact = if (impact) axes.impact else current.impact,
            effort = if (effort) axes.effort else current.effort,
            cost = if (cost) axes.cost else current.cost,
            risk = if (risk) axes.risk else current.risk,
        ),
        scoringOverride = policy.copy(
            importanceCoordinate = if (importance) overrides.importanceCoordinate else policy.importanceCoordinate,
            impactCoordinate = if (impact) overrides.impactCoordinate else policy.impactCoordinate,
            effortWeight = if (effortWeight) overrides.effortWeight else policy.effortWeight,
            costWeight = if (costWeight) overrides.costWeight else policy.costWeight,
            riskWeight = if (riskWeight) overrides.riskWeight else policy.riskWeight,
        ),
    )
}
