package com.romankozak.forwardappmobile.features.quickcapture

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun QuickCaptureScreen(
    onClose: () -> Unit,
    viewModel: QuickCaptureViewModel = hiltViewModel(),
) {
    val text by viewModel.text.collectAsStateWithLifecycle()
    val saving by viewModel.saving.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    QuickCaptureContent(text, saving, message, viewModel::edit, viewModel::capture, onClose)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickCaptureContent(
    text: String,
    saving: Boolean,
    message: String?,
    onEdit: (String) -> Unit,
    onCapture: () -> Unit,
    onClose: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val focus = remember { FocusRequester() }
    var field by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    var showTag by remember { mutableStateOf(false) }
    var tag by remember { mutableStateOf("") }
    LaunchedEffect(text) {
        if (field.text != text) field = TextFieldValue(text, TextRange(text.length))
    }

    fun insert(value: String) {
        val start = field.selection.min
        val end = field.selection.max
        val updated = field.text.replaceRange(start, end, value)
        field = TextFieldValue(updated, TextRange(start + value.length))
        onEdit(updated)
    }

    Dialog(
        onDismissRequest = { if (!saving) onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        LaunchedEffect(Unit) { focus.requestFocus() }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 16.dp)) {
                Text(
                    "Швидке захоплення",
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    message ?: "Чернетка",
                    Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                BasicTextField(
                    value = field,
                    onValueChange = { field = it; onEdit(it.text) },
                    enabled = !saving,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                        .padding(8.dp).verticalScroll(rememberScrollState()).focusRequester(focus),
                    textStyle = MaterialTheme.typography.headlineSmall.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    decorationBox = { editor ->
                        Box {
                            if (field.text.isEmpty()) Text(
                                "Що хочеш зберегти?",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            editor()
                        }
                    },
                )
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Inbox, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Inbox")
                    }
                    AssistChip(onClick = { showTag = true }, enabled = !saving, label = { Text("+ Тег") })
                    Row {
                        TextButton(onClick = { clipboard.getText()?.text?.let { insert(it) } }, enabled = !saving) {
                            Icon(Icons.Default.ContentPaste, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Вставити")
                        }
                        TextButton(
                            onClick = { clipboard.setText(AnnotatedString(text)) },
                            enabled = text.isNotEmpty(),
                        ) {
                            Icon(Icons.Default.ContentCopy, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Копіювати")
                        }
                    }
                    if (text.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                field = TextFieldValue("")
                                onEdit("")
                            },
                            enabled = !saving,
                        ) {
                            Icon(Icons.Default.DeleteOutline, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Очистити")
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedIconButton(
                        onClick = onClose,
                        enabled = !saving,
                        modifier = Modifier.size(52.dp),
                        shape = MaterialTheme.shapes.extraLarge,
                    ) {
                        Icon(Icons.Default.Close, "Закрити")
                    }
                    Button(
                        onClick = onCapture,
                        enabled = text.isNotBlank() && !saving,
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    ) {
                        if (saving) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Default.Check, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (saving) "Збереження…" else "Захопити")
                    }
                }
            }
        }
        if (showTag) {
            AlertDialog(
                onDismissRequest = { showTag = false },
                title = { Text("Додати тег") },
                text = { OutlinedTextField(tag, { tag = it }, label = { Text("Тег") }, singleLine = true) },
                confirmButton = {
                    TextButton(
                        enabled = tag.trim().trimStart('#').isNotBlank(),
                        onClick = {
                            val normalized = tag.trim().trimStart('#').replace(Regex("""\s+"""), "-")
                            insert(" #$normalized ")
                            tag = ""
                            showTag = false
                        },
                    ) { Text("Додати") }
                },
                dismissButton = { TextButton(onClick = { showTag = false }) { Text("Скасувати") } },
            )
        }
    }
}
