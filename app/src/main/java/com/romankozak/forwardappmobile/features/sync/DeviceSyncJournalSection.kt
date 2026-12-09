package com.romankozak.forwardappmobile.features.sync

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.romankozak.forwardappmobile.sync.WifiSnapshotPhase
import com.romankozak.forwardappmobile.sync.datasource.SnapshotMergeStep
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun DeviceSyncJournalSection(
    events: List<WifiSyncEvent>,
    onShareDiagnostics: () -> Unit,
    diagnosticsBusy: Boolean,
    modifier: Modifier = Modifier,
) {
    var showAll by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<WifiSyncEvent?>(null) }
    val clipboard = LocalClipboardManager.current
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Журнал", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { showAll = true }, enabled = events.isNotEmpty(), modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Усі записи")
                }
            }
            if (events.isEmpty()) Text("Операцій поки немає", style = MaterialTheme.typography.bodySmall)
            val recent = events.take(3)
            recent.forEachIndexed { index, event ->
                JournalRow(event, showDivider = index < recent.lastIndex) { selected = event }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("Дамп цього телефона: журнал, час етапів і технічні подробиці помилок. Без вмісту задач і ключів.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp))
            TextButton(onClick = onShareDiagnostics, enabled = !diagnosticsBusy, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(Icons.Outlined.Share, null, Modifier.size(18.dp))
                Text("Поділитися дампом", Modifier.padding(start = 6.dp))
            }
        }
    }
    if (showAll) AlertDialog(
        onDismissRequest = { showAll = false }, title = { Text("Журнал синхронізації") },
        text = { Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
            events.forEachIndexed { index, event ->
                JournalRow(event, showDivider = index < events.lastIndex) { showAll = false; selected = event }
            }
        } },
        confirmButton = { TextButton(onClick = {
            clipboard.setText(AnnotatedString(events.joinToString("\n\n", transform = ::formatTechnicalEvent)))
        }) { Icon(Icons.Outlined.ContentCopy, null); Text("Копіювати журнал") } },
        dismissButton = { TextButton(onClick = { showAll = false }) { Text("Закрити") } },
    )
    selected?.let { event -> AlertDialog(
        onDismissRequest = { selected = null }, title = { Text(syncEventTitle(event)) },
        text = { Text(formatTechnicalEvent(event), style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { clipboard.setText(AnnotatedString(formatTechnicalEvent(event))) }) {
            Icon(Icons.Outlined.ContentCopy, null); Text("Копіювати діагностику")
        } },
        dismissButton = { TextButton(onClick = { selected = null }) { Text("Закрити") } },
    ) }
}

@Composable
private fun JournalRow(event: WifiSyncEvent, showDivider: Boolean, onClick: () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SyncStatusIcon(event.outcome, null, Modifier.size(18.dp))
            Column(Modifier.weight(1f)) {
                Text(syncEventTitle(event), style = MaterialTheme.typography.bodySmall, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                Text(event.peerName, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(journalTime(event.startedAt), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (showDivider) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

private fun journalTime(value: Long): String {
    val dayFormat = SimpleDateFormat("yyyyMMdd", Locale.getDefault())
    val pattern = if (dayFormat.format(Date(value)) == dayFormat.format(Date())) "HH:mm" else "dd.MM HH:mm"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(value))
}

private fun formatTechnicalEvent(event: WifiSyncEvent): String = buildString {
    append(SimpleDateFormat("dd.MM HH:mm:ss", Locale.getDefault()).format(Date(event.startedAt)))
    append(" · ").append(event.mode)
    append(" · ").append(event.peerName).append(" (").append(event.address).append(")")
    append("\nЕтап: ").append(event.stage)
    append("\nСтан: ").append(event.outcome)
    event.finishedAt?.let { append(" · ").append((it - event.startedAt).coerceAtLeast(0) / 1000).append(" с") }
    event.detail?.let { append("\nДеталі: ").append(it) }
    event.stages.orEmpty().forEach { mark ->
        append("\n+").append((mark.at - event.startedAt).coerceAtLeast(0) / 1000).append(" с: ").append(mark.stage)
    }
    event.measurements.orEmpty().forEach { sample ->
        val label = when (sample.phase) {
            WifiSnapshotPhase.EXPORT -> "Підготовка знімка"
            WifiSnapshotPhase.DECODE -> "Декодування"
            WifiSnapshotPhase.MERGE -> "Злиття"
        }
        val peakMiB = String.format(Locale.getDefault(), "%.1f", sample.peakJavaHeapBytes / 1_048_576.0)
        append("\n").append(label).append(" · ").append(sample.durationMs).append(" мс")
        append(" · Java heap ").append(peakMiB).append(" МіБ · замірів ").append(sample.sampleCount)
        SnapshotMergeStep.entries.forEach { step ->
            sample.mergeStepMillis?.get(step.code)?.let { millis ->
                append("\n  ").append(step.journalLabel()).append(" · ").append(millis).append(" мс")
            }
        }
    }
    event.trace?.let { append("\n\n").append(it) }
}

private fun SnapshotMergeStep.journalLabel(): String = when (this) {
    SnapshotMergeStep.PREPARE -> "Підготовка бази"
    SnapshotMergeStep.VALIDATE_AND_PLAN -> "Перевірка та планування злиття"
    SnapshotMergeStep.WRITE -> "Запис і перевірки в Room"
    SnapshotMergeStep.PROJECT_AND_VALIDATE -> "Оновлення проєкцій і перевірка зв’язків"
    SnapshotMergeStep.RECONCILE -> "Узгодження повторень і фінальні перевірки"
    SnapshotMergeStep.FINALIZE -> "Підготовка бази після злиття"
}
