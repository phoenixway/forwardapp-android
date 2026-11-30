package com.romankozak.forwardappmobile.features.quickcapture

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickCaptureActions(
    text: String,
    tags: List<String>,
    contextLabel: String,
    saving: Boolean,
    onPaste: () -> Unit,
    onCopy: () -> Unit,
    onClear: () -> Unit,
    onAddTag: () -> Unit,
    onClose: () -> Unit,
    onCapture: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (text.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                FlowRow(
                    Modifier.weight(1f).heightIn(max = 80.dp).verticalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    tags.forEach { tag ->
                        Surface(
                            modifier = Modifier.padding(vertical = 3.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text("#$tag", Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                IconButton(onClick = onClear, enabled = !saving, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.DeleteOutline, "Очистити", Modifier.size(24.dp))
                }
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // Capture currently targets the system Inbox through InboxRepository.
            Surface(
                modifier = Modifier.weight(1f).heightIn(min = 36.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(10.dp),
            ) {
                Row(
                    Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Default.Inbox, null, Modifier.size(18.dp))
                    Text(contextLabel, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            AssistChip(
                onClick = onAddTag,
                enabled = !saving,
                label = { Text("+ Тег", maxLines = 1) },
                shape = RoundedCornerShape(10.dp),
                border = AssistChipDefaults.assistChipBorder(
                    enabled = !saving, borderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
            )
            IconButton(onClick = onPaste, enabled = !saving, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.ContentPaste, "Вставити", Modifier.size(24.dp))
            }
            IconButton(onClick = onCopy, enabled = text.isNotEmpty(), modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.ContentCopy, "Копіювати", Modifier.size(24.dp))
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(
                onClick = onClose,
                enabled = !saving,
                modifier = Modifier.width(52.dp).height(48.dp),
                shape = RoundedCornerShape(15.dp),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            ) {
                Icon(Icons.Default.Close, "Закрити", Modifier.size(24.dp))
            }
            Button(
                onClick = onCapture,
                enabled = text.isNotBlank() && !saving,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                shape = RoundedCornerShape(15.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            ) {
                if (saving) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Icon(Icons.Default.Check, null, Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (saving) "Збереження…" else "Захопити")
            }
        }
    }
}
