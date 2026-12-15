package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.entities.Goal
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toEntity
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toSnapshot
import com.romankozak.forwardappmobile.database.AppDatabase

/** Merge only the Goal carrier. Canonical assessment admission runs later in this transaction. */
internal suspend fun AppDatabase.applyGoalCheckpoint(image: SnapshotBundle) {
    check(inTransaction())
    val goals = goalDao()
    val seen = hashSetOf<String>()
    // Build the lookup only if a tied Goal differs. Its projection can change without
    // a Goal revision when canonical scoring updates the compatibility columns.
    val scoringOwners by lazy {
        val overrides = image.orientationScoringOverrides.orEmpty().asSequence()
            .filterNot { it.isDeleted }.map { it.orientationId }.toHashSet()
        image.legacySubjectMappings.orEmpty().asSequence().filter {
            it.sourceType == "GOAL" && it.state == "CUT_OVER" && !it.isDeleted && it.subjectId in overrides
        }.associate { it.sourceId to it.subjectId }
    }
    for (batch in image.goals.asSequence().chunked(64)) {
        val ids = batch.map { it.id }
        require(ids.all { it.isNotBlank() && seen.add(it) }) { "Invalid or repeated Goal identity" }
        val local = goals.getGoalsByIdsSuspend(ids).associateBy { it.id }
        val changes = batch.mapNotNull { row ->
            val current = local[row.id] ?: return@mapNotNull row.toEntity()
            val order = row.version.compareTo(current.version).takeIf { it != 0 }
                ?: row.updatedAt.compareTo(current.updatedAt ?: current.createdAt)
            if (order == 0 && row != current.toSnapshot()) {
                val subjectId = scoringOwners[row.id]
                require(subjectId != null && !current.isDeleted &&
                    current.differsOnlyInProjectedScoring(row.toEntity()) &&
                    hasScoringOwner(row.id, subjectId)) { "Conflicting Goal revision" }
            }
            if (order <= 0 || (current.isDeleted && row.version == current.version)) null else row.toEntity()
        }
        if (changes.isNotEmpty()) goals.insertAll(changes)
    }
}

private suspend fun AppDatabase.hasScoringOwner(goalId: String, subjectId: String): Boolean {
    val dao = orientationDao()
    val mapping = dao.getLegacyMapping("GOAL", goalId) ?: return false
    return !mapping.isDeleted && mapping.state == "CUT_OVER" && mapping.subjectId == subjectId &&
        dao.getOrientation(subjectId) != null && dao.getScoringOverride(subjectId)?.isDeleted == false
}

// Exactly the columns written by GoalDao.projectCanonicalScoring. The scoring
// activator validates the winning assessment, immutable revision and override
// before it rebuilds these columns. Any other difference blocks the receipt.
private fun Goal.differsOnlyInProjectedScoring(other: Goal): Boolean =
    copy(
        valueImportance = other.valueImportance, valueImpact = other.valueImpact,
        effort = other.effort, cost = other.cost, risk = other.risk,
        weightEffort = other.weightEffort, weightCost = other.weightCost, weightRisk = other.weightRisk,
        rawScore = other.rawScore, displayScore = other.displayScore, scoringStatus = other.scoringStatus,
    ).toSnapshot() == other.toSnapshot()
