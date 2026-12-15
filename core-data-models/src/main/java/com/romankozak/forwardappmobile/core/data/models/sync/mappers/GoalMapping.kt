package com.romankozak.forwardappmobile.core.data.models.sync.mappers

import com.romankozak.forwardappmobile.core.data.models.entities.Goal
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.context.GoalSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.context.GoalScoreCoordinates
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.toEntity
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.toSnapshot

fun Goal.toSnapshot(): GoalSnapshot = GoalSnapshot(
    id = this.id,
    text = this.text,
    description = this.description,
    isCompleted = this.completed, // Entity: completed -> Snapshot: isCompleted
    goalStatus = this.goalStatus,
    createdAt = this.createdAt,
    // Використовуємо логіку пріоритетності часових міток
    updatedAt = this.updatedAt ?: this.createdAt,
    version = this.version,
    isDeleted = this.isDeleted,
    tags = this.tags ?: emptyList(),
    relatedLinks = relatedLinks?.map { it.toSnapshot() },
    exactScores = exactCoordinates(),
    scoringStatus = this.scoringStatus,

    // Явне перетворення Float -> Int для Snapshot
    valueImportance = this.valueImportance.toInt(),
    valueImpact = this.valueImpact.toInt(),
    effort = this.effort.toInt(),
    cost = this.cost.toInt(),
    risk = this.risk.toInt(),

    weightEffort = this.weightEffort,
    weightCost = this.weightCost,
    weightRisk = this.weightRisk,

    // Double для збереження точності розрахунків
    rawScore = this.rawScore.toDouble(),
    displayScore = this.displayScore.toDouble(),
    relativeSize = this.relativeSize,

    parentValueImportance = this.parentValueImportance,
    impactOnParentGoal = this.impactOnParentGoal,
    timeCost = this.timeCost,
    financialCost = this.financialCost,
)

fun GoalSnapshot.toEntity(): Goal = Goal(
    id = this.id,
    text = this.text,
    description = this.description,
    completed = this.isCompleted,
    goalStatus = this.goalStatus,
    createdAt = this.createdAt,
    updatedAt = this.updatedAt,
    version = this.version,
    isDeleted = this.isDeleted,
    tags = this.tags,
    relatedLinks = relatedLinks?.map { it.toEntity() },
    scoringStatus = this.scoringStatus,

    // Повертаємо типи до Float, які очікує Entity
    valueImportance = exactScores?.valueImportance ?: this.valueImportance.toFloat(),
    valueImpact = exactScores?.valueImpact ?: this.valueImpact.toFloat(),
    effort = exactScores?.effort ?: this.effort.toFloat(),
    cost = exactScores?.cost ?: this.cost.toFloat(),
    risk = exactScores?.risk ?: this.risk.toFloat(),

    parentValueImportance = this.parentValueImportance,
    impactOnParentGoal = this.impactOnParentGoal,
    timeCost = this.timeCost,
    financialCost = this.financialCost,

    weightEffort = this.weightEffort,
    weightCost = this.weightCost,
    weightRisk = this.weightRisk,

    rawScore = this.rawScore.toFloat(),
    displayScore = this.displayScore.toInt(), // Конвертація Double назад в Int
    relativeSize = this.relativeSize,
).also {
    exactScores?.let { scores ->
        require(scores.valueImportance.matches(valueImportance) && scores.valueImpact.matches(valueImpact) &&
            scores.effort.matches(effort) && scores.cost.matches(cost) && scores.risk.matches(risk)) {
            "Inconsistent Goal score coordinates"
        }
    }
}

private fun Float.matches(legacy: Int) = isFinite() && toInt() == legacy

private fun Goal.exactCoordinates(): GoalScoreCoordinates? {
    fun Float.needsPrecision() = toInt().toFloat() != this
    if (!valueImportance.needsPrecision() && !valueImpact.needsPrecision() &&
        !effort.needsPrecision() && !cost.needsPrecision() && !risk.needsPrecision()) return null
    return GoalScoreCoordinates(valueImportance, valueImpact, effort, cost, risk)
}
