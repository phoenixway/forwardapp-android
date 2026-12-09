package com.romankozak.forwardappmobile.sync

import java.io.File
import java.io.FilterReader

/**
 * Visit an immutable canonical spool inside the caller's disposable index transaction.
 * Callbacks are provisional until the complete raw wire inspection succeeds.
 * Domain closure and DTO validation belong to promotion.
 */
fun indexWifiEnvelope(
    file: File,
    checkActive: () -> Unit = {},
    onField: (String, Char, WifiJsonSpan) -> Unit,
    onRow: (String, Int, WifiJsonSpan) -> Unit,
): Int? {
    checkActive()
    requireWifiSnapshotSize(file.length())
    frameWifiJson(file, checkActive = checkActive, onField = { name, type, span ->
        // These are parsed as single metadata values even if the input is malformed.
        if (name == "snapshotVersion" || name == "version" || name == "canonicalSnapshotBaseVersion") {
            require(span.endExclusive - span.start <= 1024) { "Oversized snapshot version" }
        }
        onField(name, type, span)
    }, onRow = onRow)

    val header = file.bufferedReader(Charsets.UTF_8).use { source ->
        val cancellable = object : FilterReader(source) {
            override fun read(buffer: CharArray, offset: Int, length: Int): Int {
                checkActive()
                return super.read(buffer, offset, length)
            }
        }
        inspectWifiEnvelope(cancellable) ?: throw WifiSnapshotEnvelopeMissing()
    }
    checkActive()
    return header.baseVersion
}
