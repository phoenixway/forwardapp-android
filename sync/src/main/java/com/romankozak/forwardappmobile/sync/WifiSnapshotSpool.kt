package com.romankozak.forwardappmobile.sync

import io.ktor.http.ContentType
import io.ktor.http.content.OutgoingContent
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FilterOutputStream

private const val WIFI_SNAPSHOT_LIMIT = 128L * 1024 * 1024
private const val STALE_SPOOL_AGE = 24L * 60 * 60 * 1000
class WifiSnapshotEnvelopeMissing : IllegalArgumentException("Canonical snapshotBundle section is required")

private const val TRANSFER_BUFFER_SIZE = 64 * 1024

/** Owns the temporary file from allocation to cleanup, including caller cancellation. */
suspend fun <T> withWifiSnapshotSpool(directory: File, block: suspend (File) -> T): T {
    var spool: File? = null
    try {
        val file = withContext(Dispatchers.IO) {
            check(directory.isDirectory || directory.mkdirs() || directory.isDirectory) { "Unable to create Wi-Fi sync cache" }
            val cutoff = System.currentTimeMillis() - STALE_SPOOL_AGE
            directory.listFiles()?.forEach {
                if (it.name.startsWith("wifi-snapshot-") && it.extension == "json" && it.lastModified() in 1 until cutoff) it.delete()
            }
            File.createTempFile("wifi-snapshot-", ".json", directory).also { spool = it }
        }
        return block(file)
    } finally {
        spool?.delete()
    }
}

fun requireWifiSnapshotSize(size: Long) {
    require(size in 1..WIFI_SNAPSHOT_LIMIT) { "Повний знімок Wi-Fi перевищує ліміт 128 МіБ або порожній" }
}

suspend fun ByteReadChannel.receiveWifiSnapshot(file: File, expectedLength: Long? = null): Long = withContext(Dispatchers.IO) {
    if (expectedLength != null) {
        requireWifiSnapshotSize(expectedLength)
        check(file.parentFile?.usableSpace?.let { it >= expectedLength } == true) { "Недостатньо місця для знімка Wi-Fi" }
    }
    var total = 0L
    file.outputStream().buffered().use { output ->
        val buffer = ByteArray(TRANSFER_BUFFER_SIZE)
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = readAvailable(buffer, 0, buffer.size)
            if (count < 0) break
            total += count
            requireWifiSnapshotSize(total)
            require(expectedLength == null || total <= expectedLength) { "Розмір отриманого Wi-Fi знімка не збігається" }
            output.write(buffer, 0, count)
        }
    }
    requireWifiSnapshotSize(total)
    require(expectedLength == null || total == expectedLength) { "Отримано неповний Wi-Fi знімок" }
    total
}

/** A POST body with the original wire content type and no full byte array. */
internal class WifiSnapshotFileContent(private val file: File) : OutgoingContent.WriteChannelContent() {
    override val contentType = ContentType.Application.Json
    override val contentLength = file.length().also(::requireWifiSnapshotSize)

    override suspend fun writeTo(channel: ByteWriteChannel) = withContext(Dispatchers.IO) {
        file.inputStream().use { input ->
            val buffer = ByteArray(TRANSFER_BUFFER_SIZE)
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                channel.writeFully(buffer, 0, count)
            }
        }
    }
}


internal fun File.wifiSnapshotWriter() = object : FilterOutputStream(outputStream()) {
    private var total = 0L

    private fun reserve(count: Int) {
        val next = total + count
        if (count != 0) requireWifiSnapshotSize(next)
        total = next
    }

    override fun write(value: Int) {
        reserve(1)
        out.write(value)
    }

    override fun write(buffer: ByteArray, offset: Int, length: Int) {
        reserve(length)
        out.write(buffer, offset, length)
    }
}.bufferedWriter(Charsets.UTF_8)
