package com.romankozak.forwardappmobile.sync

import com.google.gson.annotations.SerializedName
import com.romankozak.forwardappmobile.sync.datasource.SnapshotMergeTimings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

enum class WifiSnapshotPhase(val code: String) {
    @SerializedName("export") EXPORT("export"),
    @SerializedName("decode") DECODE("decode"),
    @SerializedName("merge") MERGE("merge"),
}

data class WifiSnapshotMeasurement(
    @SerializedName("phase") val phase: WifiSnapshotPhase,
    @SerializedName("durationMs") val durationMs: Long,
    @SerializedName("peakJavaHeapBytes") val peakJavaHeapBytes: Long,
    @SerializedName("sampleCount") val sampleCount: Int,
    @SerializedName("mergeStepMillis") val mergeStepMillis: Map<String, Long>? = null,
    @SerializedName("mergeOperationMillis") val mergeOperationMillis: Map<String, Long>? = null,
    @SerializedName("mergeCounts") val mergeCounts: Map<String, Long>? = null,
)

typealias WifiMeasurementListener = suspend (WifiSnapshotMeasurement) -> Unit

/** Process Java heap, sampled independently of blocking JSON/Room work. */
internal suspend fun <T> measureWifiSnapshotPhase(
    phase: WifiSnapshotPhase,
    listener: WifiMeasurementListener?,
    block: suspend () -> T,
): T {
    if (listener == null) return block()
    return coroutineScope {
        val started = System.nanoTime()
        var peak = sampleHeap()
        var samples = 1
        val sampler = launch(Dispatchers.Default) {
            while (true) {
                delay(100)
                peak = maxOf(peak, sampleHeap())
                samples++
            }
        }
        val mergeTimings = if (phase == WifiSnapshotPhase.MERGE) SnapshotMergeTimings() else null
        try {
            if (mergeTimings == null) block() else withContext(mergeTimings) { block() }
        } finally {
            val steps = mergeTimings?.finish()?.takeUnless { it.isEmpty() }
            val duration = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
            val finalHeap = sampleHeap()
            withContext(NonCancellable) {
                sampler.cancelAndJoin()
                listener(
                    WifiSnapshotMeasurement(
                        phase, duration, maxOf(peak, finalHeap), samples + 1, steps,
                        mergeTimings?.operationMillis()?.takeUnless { it.isEmpty() },
                        mergeTimings?.operationCounts()?.takeUnless { it.isEmpty() },
                    ),
                )
            }
        }
    }
}

private fun sampleHeap(): Long = Runtime.getRuntime().run { (totalMemory() - freeMemory()).coerceAtLeast(0) }
