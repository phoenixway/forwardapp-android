package com.romankozak.forwardappmobile.data.orientation

import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationAssessmentEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationAssessmentRevisionEntity
import com.romankozak.forwardappmobile.sync.datasource.SnapshotMergeCount
import com.romankozak.forwardappmobile.sync.datasource.countSnapshotMerge
import java.util.BitSet

data class AssessmentFreshness(val id: String, val version: Long, val updatedAt: Long, val isDeleted: Boolean)

internal suspend fun OrientationDao.planAssessmentWinners(
    current: List<OrientationAssessmentEntity>,
    history: List<OrientationAssessmentRevisionEntity>,
): Pair<BitSet, BitSet> =
    winners(current.asSequence().map { AssessmentFreshness(it.orientationId, it.version, it.updatedAt, it.isDeleted) }, ::assessmentFreshness, SnapshotMergeCount.ASSESSMENT_LOOKUP_BATCHES) to
        winners(history.asSequence().map { AssessmentFreshness(it.id, it.version, it.updatedAt, false) }, ::revisionFreshness, SnapshotMergeCount.REVISION_LOOKUP_BATCHES)

private suspend fun winners(
    incoming: Sequence<AssessmentFreshness>,
    load: suspend (List<String>) -> List<AssessmentFreshness>,
    metric: SnapshotMergeCount,
): BitSet {
    val result = BitSet()
    var offset = 0
    var lookupBatches = 0
    for (batch in incoming.chunked(64)) {
        val local = load(batch.map { it.id })
        lookupBatches++
        val accepted = mergeByFreshness(local, batch, { it.id }, { it.version }, { it.updatedAt }, { it.isDeleted })
        // Equal projections have equal admission against this frozen baseline.
        val acceptedSet = accepted.toHashSet()
        batch.forEach { if (it in acceptedSet) result.set(offset); offset++ }
    }
    countSnapshotMerge(metric, lookupBatches)
    return result
}

internal suspend fun <T> BitSet.writeSelected(rows: List<T>, write: suspend (List<T>) -> Unit) {
    if (isEmpty) return
    // Replay winners in wire order, including duplicates and unique-index replacements.
    rows.forEachIndexed { ordinal, row -> if (get(ordinal)) write(listOf(row)) }
}
