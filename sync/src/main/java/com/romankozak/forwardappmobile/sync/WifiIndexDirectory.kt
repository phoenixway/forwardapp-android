package com.romankozak.forwardappmobile.sync

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val ROOM_DISK_RESERVE = 16L * 1024 * 1024
private const val SESSION_PREFIX = "session-"

// File locks coordinate processes. The monitor also serializes overlapping JVM lock requests.
private val registryMonitor = Any()
private val localSessions = mutableSetOf<File>()

/** The caller caps its index, journals and scratch files together at maxIndexBytes. */
suspend fun <T> withWifiIndexDirectory(
    privateCache: File,
    maxIndexBytes: Long,
    block: suspend (File) -> T,
): T = withContext(Dispatchers.IO) {
    require(maxIndexBytes > 0)
    val root = File(privateCache, "wifi-index-sessions").canonicalFile
    check(root.isDirectory || root.mkdirs() || root.isDirectory) { "Cannot create Wi-Fi index cache" }
    val session = withRegistry(root) {
        var reserved = ROOM_DISK_RESERVE
        for (dir in root.listFiles() ?: throw IOException("Cannot enumerate Wi-Fi index cache")) {
            if (!dir.isDirectory || !dir.name.startsWith(SESSION_PREFIX)) continue
            if (dir !in localSessions && reclaimAbandoned(dir)) continue
            val budget = dir.name.removePrefix(SESSION_PREFIX).substringBefore('-').toLong()
            // Conservative admission, even if some of this allocation has already reached disk.
            reserved = Math.addExact(reserved, budget)
        }
        if (root.usableSpace - reserved < maxIndexBytes) throw IOException("Insufficient space for Wi-Fi index")
        createSession(root, maxIndexBytes)
    }
    try {
        currentCoroutineContext().ensureActive()
        block(session.dir)
    } finally {
        withRegistry(root) {
            localSessions.remove(session.dir)
            try {
                session.close()
            } finally {
                // A failed deletion remains reclaimable on the next admission.
                session.dir.deleteRecursively()
            }
        }
    }
}

private fun <T> withRegistry(root: File, block: () -> T): T = synchronized(registryMonitor) {
    RandomAccessFile(File(root, "registry.lock"), "rw").use { file ->
        file.channel.lock().use { block() }
    }
}

private class DirectoryLease(val dir: File, val file: RandomAccessFile, val lock: FileLock) {
    fun close() {
        try {
            lock.release()
        } finally {
            file.close()
        }
    }
}

private fun createSession(root: File, budget: Long): DirectoryLease {
    val dir = File(root, "$SESSION_PREFIX$budget-${UUID.randomUUID()}")
    check(dir.mkdir()) { "Cannot create Wi-Fi index session" }
    try {
        val file = RandomAccessFile(File(dir, "lease"), "rw")
        try {
            val lease = DirectoryLease(dir, file, file.channel.lock())
            localSessions.add(dir)
            return lease
        } catch (e: Throwable) {
            file.close()
            throw e
        }
    } catch (e: Throwable) {
        dir.deleteRecursively()
        throw e
    }
}

// The registry lock covers both publication and deletion. A process exit releases its lease.
private fun reclaimAbandoned(dir: File): Boolean {
    val file = File(dir, "lease")
    if (file.exists()) {
        RandomAccessFile(file, "rw").use {
            val lock = it.channel.tryLock() ?: return false
            lock.release()
        }
    }
    if (!dir.deleteRecursively()) throw IOException("Cannot reclaim abandoned Wi-Fi index")
    return true
}
