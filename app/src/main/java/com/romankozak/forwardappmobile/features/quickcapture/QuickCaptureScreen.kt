package com.romankozak.forwardappmobile.features.quickcapture

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

@Composable
fun QuickCaptureScreen(
    onClose: () -> Unit,
    viewModel: QuickCaptureViewModel = hiltViewModel(),
) {
    val text by viewModel.text.collectAsStateWithLifecycle()
    val saving by viewModel.saving.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    QuickCaptureContent(text, saving, message, viewModel::edit, viewModel::capture, onClose, viewModel.tagCatalog)
}

@Composable
internal fun QuickCaptureContent(
    text: String,
    saving: Boolean,
    message: String?,
    onEdit: (String) -> Unit,
    onCapture: () -> Unit,
    onClose: () -> Unit,
    tagCatalog: Flow<List<String>> = emptyFlow(),
) {
    val clipboard = LocalClipboardManager.current
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    var showTag by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(text) {
        if (field.text != text) field = TextFieldValue(text, TextRange(text.length))
    }

    fun insert(value: String) {
        val start = field.selection.min
        val updated = field.text.replaceRange(start, field.selection.max, value)
        field = TextFieldValue(updated, TextRange(start + value.length))
        onEdit(updated)
    }

    Dialog(
        onDismissRequest = { if (!saving) onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        QuickCaptureEditor(
            field = field,
            saving = saving,
            message = message,
            onFieldChange = { field = it; onEdit(it.text) },
            onCapture = onCapture,
            onClose = onClose,
            onPaste = { clipboard.getText()?.text?.let { insert(it) } },
            onCopy = { clipboard.setText(AnnotatedString(text)) },
            onClear = { field = TextFieldValue(""); onEdit("") },
            onAddTag = { showTag = true },
            modifier = Modifier.windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.ime)),
        )
        if (showTag) {
            val catalog by tagCatalog.collectAsStateWithLifecycle(initialValue = emptyList())
            QuickCaptureTagPicker(
                catalog = catalog,
                draft = field.text,
                onDismiss = { showTag = false },
                onAdd = { tags ->
                    val before = field.text.getOrNull(field.selection.min - 1)
                    val after = field.text.getOrNull(field.selection.max)
                    val prefix = if (before != null && !before.isWhitespace()) " " else ""
                    val suffix = if (after?.isWhitespace() == true) "" else " "
                    insert(tags.joinToString(" ", prefix, suffix))
                    showTag = false
                },
            )
        }
    }
}

/** Content is separate from the window so previews can exercise the available height. */
@Composable
internal fun QuickCaptureEditor(
    field: TextFieldValue,
    saving: Boolean,
    message: String?,
    onFieldChange: (TextFieldValue) -> Unit,
    onCapture: () -> Unit,
    onClose: () -> Unit,
    onPaste: () -> Unit,
    onCopy: () -> Unit,
    onClear: () -> Unit,
    onAddTag: () -> Unit,
    modifier: Modifier = Modifier,
    requestFocus: Boolean = true,
    contextLabel: String = "Inbox",
) {
    val focus = remember { FocusRequester() }
    val tags = remember(field.text) {
        Regex("""(?:^|\s)#([^\s#]+)""").findAll(field.text).map { it.groupValues[1] }.distinct().toList()
    }
    LaunchedEffect(requestFocus) { if (requestFocus) focus.requestFocus() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().then(modifier)) {
            Text(
                "Швидке захоплення",
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp, fontWeight = FontWeight.Medium),
            )
            if (message != null) {
                Text(
                    message,
                    Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val editorStyle = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 22.sp,
                lineHeight = 30.sp,
                color = MaterialTheme.colorScheme.onSurface,
            )
            BasicTextField(
                value = field,
                onValueChange = onFieldChange,
                enabled = !saving,
                modifier = Modifier.weight(1f).fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .verticalScroll(rememberScrollState()).focusRequester(focus),
                textStyle = editorStyle,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                decorationBox = { editor ->
                    Box {
                        if (field.text.isEmpty()) Text(
                            "Що хочеш зберегти?",
                            style = editorStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                        )
                        editor()
                    }
                },
            )
            QuickCaptureActions(
                text = field.text,
                tags = tags,
                contextLabel = contextLabel,
                saving = saving,
                onPaste = onPaste,
                onCopy = onCopy,
                onClear = onClear,
                onAddTag = onAddTag,
                onClose = onClose,
                onCapture = onCapture,
            )
        }
    }
}
