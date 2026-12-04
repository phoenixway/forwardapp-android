package com.romankozak.forwardappmobile.features.sync

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SyncDiagnosticsFileProvider : FileProvider()

internal suspend fun prepareSyncDiagnosticsShare(context: Context, dump: SyncDiagnosticsDump): Intent = withContext(Dispatchers.IO) {
    val directory = File(context.cacheDir, "sync-diagnostics").apply { check(isDirectory || mkdirs()) }
    // Keep recent reports available to share targets; bound cache retention independently of journal history.
    directory.listFiles()?.filter { it.isFile && it.lastModified() < System.currentTimeMillis() - 7 * 24 * 60 * 60 * 1000L }
        ?.forEach { it.delete() }
    val file = File(directory, "sync-diagnostics-${dump.createdAt}-${UUID.randomUUID()}.json")
    file.writeText(encodeSyncDiagnostics(dump), Charsets.UTF_8)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.sync-diagnostics", file)
    Intent(Intent.ACTION_SEND).apply {
        type = "application/json"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri("Дамп синхронізації", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
