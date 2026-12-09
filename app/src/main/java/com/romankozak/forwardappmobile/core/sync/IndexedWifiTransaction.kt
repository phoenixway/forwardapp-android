package com.romankozak.forwardappmobile.core.sync

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Set inside the outer Room writer. Waiting for a bootstrap mutex here could deadlock
 * with a normal bootstrap holding that mutex while it waits for the same Room writer. */
internal class IndexedWifiTransaction : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<IndexedWifiTransaction>
}

internal suspend inline fun <T> Mutex.withBootstrapLock(action: () -> T): T =
    if (coroutineContext[IndexedWifiTransaction] != null) action() else withLock { action() }
