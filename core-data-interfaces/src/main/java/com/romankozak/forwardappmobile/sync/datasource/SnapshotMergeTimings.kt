package com.romankozak.forwardappmobile.sync.datasource

import kotlinx.coroutines.currentCoroutineContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

enum class SnapshotMergeStep(val code: String) {
    PREPARE("prepare"),
    VALIDATE_AND_PLAN("validateAndPlan"),
    WRITE("write"),
    PROJECT_AND_VALIDATE("projectAndValidate"),
    RECONCILE("reconcile"),
    FINALIZE("finalize"),
}

enum class SnapshotMergeOperation(val code: String) {
    ORIENTATION_PAYLOAD("orientationPayload"),
    ORIENTATION_VALIDATION("orientationValidation"),
    ASSESSMENT_FRESHNESS("assessmentFreshness"),
    ASSESSMENT_REVISION_REPLAY("assessmentRevisionReplay"),
    CURRENT_ASSESSMENT_REPLAY("currentAssessmentReplay"),
    SUBJECT_CONVERSIONS("subjectConversions"),
    PLANNING_PAYLOAD("planningPayload"),
    DAY_TASKS("dayTasks"),
    WORKSPACE_BACKLOG("workspaceBacklog"),
    HIERARCHY_ADMISSION("hierarchyAdmission"),
    WORKSPACE_REFRESH("workspaceRefresh"),
    SCORING_ADMISSION("scoringAdmission"),
    SYSTEM_TAG_PROJECTION("systemTagProjection"),
    LEGACY_CAPABILITY_PROJECTION("legacyCapabilityProjection"),
    TAG_ASSOCIATION_REPAIR("tagAssociationRepair"),
    LEGACY_ORIENTATION_BOOTSTRAP("legacyOrientationBootstrap"),
    SCORING_ACTIVATION("scoringActivation"),
    DAY_PLANNING_PROJECTION("dayPlanningProjection"),
    TACTICAL_PLANNING_PROJECTION("tacticalPlanningProjection"),
    STRATEGIC_PLANNING_PROJECTION("strategicPlanningProjection"),
    PLANNING_REFERENCE_MERGE("planningReferenceMerge"),
    DAY_RUNTIME_MERGE("dayRuntimeMerge"),
    CONVERSION_CLOSURE("conversionClosure"),
}

enum class SnapshotMergeCount(val code: String) {
    ASSESSMENT_ROWS("assessmentRows"),
    REVISION_ROWS("revisionRows"),
    ASSESSMENT_LOOKUP_BATCHES("assessmentLookupBatches"),
    REVISION_LOOKUP_BATCHES("revisionLookupBatches"),
    ASSESSMENT_WINNERS("assessmentWinners"),
    REVISION_WINNERS("revisionWinners"),
}

/** Records serial boundaries of one merge across suspensions and nested Room transactions. */
class SnapshotMergeTimings : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<SnapshotMergeTimings>

    private val elapsed = linkedMapOf<SnapshotMergeStep, Long>()
    private var current: SnapshotMergeStep? = null
    private var started = 0L

    private val operations = linkedMapOf<SnapshotMergeOperation, Long>()
    private val counts = linkedMapOf<SnapshotMergeCount, Long>()

    internal fun record(operation: SnapshotMergeOperation, nanos: Long) {
        operations[operation] = (operations[operation] ?: 0L) + nanos
    }

    internal fun count(metric: SnapshotMergeCount, value: Int) {
        counts[metric] = (counts[metric] ?: 0L) + value
    }

    fun operationMillis(): Map<String, Long> =
        operations.entries.associate { (operation, nanos) -> operation.code to nanos / 1_000_000 }

    fun operationCounts(): Map<String, Long> =
        counts.entries.associate { (metric, value) -> metric.code to value }

    internal fun advance(next: SnapshotMergeStep?) {
        val now = System.nanoTime()
        current?.let { elapsed[it] = (elapsed[it] ?: 0L) + (now - started) }
        current = next
        started = now
    }

    fun finish(): Map<String, Long> {
        advance(null)
        return elapsed.entries.associate { (step, nanos) -> step.code to (nanos / 1_000_000) }
    }
}

suspend fun markSnapshotMergeStep(step: SnapshotMergeStep) {
    currentCoroutineContext()[SnapshotMergeTimings]?.advance(step)
}

/** Operation durations can be nested. They overlap their enclosing operation and merge step. */
suspend fun <T> measureSnapshotMergeOperation(operation: SnapshotMergeOperation, block: suspend () -> T): T {
    val timings = currentCoroutineContext()[SnapshotMergeTimings] ?: return block()
    val started = System.nanoTime()
    try {
        return block()
    } finally {
        timings.record(operation, System.nanoTime() - started)
    }
}

suspend fun countSnapshotMerge(metric: SnapshotMergeCount, value: Int) {
    currentCoroutineContext()[SnapshotMergeTimings]?.count(metric, value)
}
