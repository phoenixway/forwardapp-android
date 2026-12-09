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

/** Records serial boundaries of one merge across suspensions and nested Room transactions. */
class SnapshotMergeTimings : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<SnapshotMergeTimings>

    private val elapsed = linkedMapOf<SnapshotMergeStep, Long>()
    private var current: SnapshotMergeStep? = null
    private var started = 0L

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
