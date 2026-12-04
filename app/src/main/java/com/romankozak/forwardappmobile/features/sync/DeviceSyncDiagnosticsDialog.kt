package com.romankozak.forwardappmobile.features.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun DeviceSyncDiagnosticsProgress(peer: String?) {
    Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        Text(if (peer == null) "Підготовка дампу…" else "Отримання дампу: $peer…",
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun DeviceSyncDiagnosticsDialog(
    preview: SyncDiagnosticsPreview,
    sharing: Boolean,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    val dump = preview.dump
    val failures = dump.events.filter { it.outcome == "error" }
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text("Дамп синхронізації") },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(preview.source, style = MaterialTheme.typography.titleSmall)
                Text(dump.device, style = MaterialTheme.typography.bodySmall)
                Text("ForwardApp ${dump.appVersion}\nAndroid ${dump.androidVersion}", style = MaterialTheme.typography.bodySmall)
                Text(SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()).format(Date(dump.createdAt)),
                    style = MaterialTheme.typography.labelSmall)
                HorizontalDivider()
                Text("Записів: ${dump.events.size} · Помилок: ${failures.size}", style = MaterialTheme.typography.bodyMedium)
                if (dump.events.isEmpty()) Text("На іншому пристрої ще немає записів синхронізації.",
                    style = MaterialTheme.typography.bodySmall)
                failures.take(3).forEach { event ->
                    Text("${event.mode} · ${event.stage}", style = MaterialTheme.typography.labelLarge)
                    event.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
                Spacer(Modifier.height(4.dp))
                Text("Файл містить повний журнал останніх 50 операцій і доступні стеки помилок. Вміст задач і ключі не додаються.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = onShare, enabled = !sharing) {
            Icon(Icons.Outlined.Share, null)
            Text("Поділитися")
        } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Закрити") } },
    )
}
