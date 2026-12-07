package com.romankozak.forwardappmobile.ui.common.editor

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.sp

internal data class EditorEditModeState(
    val content: TextFieldValue,
    val isEditing: Boolean,
    val highlightColor: Color,
    val textColor: Color,
)

/** Keep cursor and layout from the same text revision until the next layout is ready. */
internal class EditorLineHighlightSnapshot(val layout: TextLayoutResult, selection: TextRange) {
    private var lastLaidOutSelection = selection

    fun bounds(content: TextFieldValue, width: Float): Rect? {
        if (layout.lineCount == 0) return null
        val laidOutText = layout.layoutInput.text.text
        // Drawing may see a new value before its layout. Retain the last coherent
        // selection, including cursor-only moves that do not trigger onTextLayout.
        if (content.text == laidOutText) lastLaidOutSelection = content.selection
        val line = layout.getLineForOffset(lastLaidOutSelection.start.coerceIn(0, laidOutText.length))
        return Rect(0f, layout.getLineTop(line), width, layout.getLineBottom(line))
    }
}

@Composable
internal fun EditorEditModeContent(
    state: EditorEditModeState,
    modifier: Modifier,
    onContentChange: (TextFieldValue) -> Unit,
    onToggleCheckbox: (Int) -> Unit,
    onTextLayout: (TextLayoutResult) -> Unit,
) {
    val currentContent by rememberUpdatedState(state.content)
    var highlightSnapshot by remember { mutableStateOf<EditorLineHighlightSnapshot?>(null) }
    BasicTextField(
        value = state.content,
        onValueChange = onContentChange,
        onTextLayout = { layout ->
            if (layout.layoutInput.text.text == currentContent.text) {
                highlightSnapshot = EditorLineHighlightSnapshot(layout, currentContent.selection)
            }
            onTextLayout(layout)
        },
        modifier =
            modifier
                .pointerInput(state.content.text, state.isEditing) {
                    detectTapGestures { offset ->
                        handleCheckboxTap(
                            content = state.content,
                            textLayoutResult = highlightSnapshot?.layout,
                            offset = offset,
                            onToggleCheckbox = onToggleCheckbox,
                        )
                    }
                }
                .drawBehind {
                    if (!state.isEditing) return@drawBehind
                    highlightSnapshot?.bounds(currentContent, size.width)?.let { bounds ->
                        drawRect(color = state.highlightColor, topLeft = bounds.topLeft, size = bounds.size)
                    }
                },
        textStyle = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, color = state.textColor),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        visualTransformation = VisualTransformation.None,
        readOnly = false,
        interactionSource = remember { MutableInteractionSource() },
        singleLine = false,
        maxLines = Int.MAX_VALUE,
    )
}

private fun handleCheckboxTap(
    content: TextFieldValue,
    textLayoutResult: TextLayoutResult?,
    offset: Offset,
    onToggleCheckbox: (Int) -> Unit,
) {
    val layout = textLayoutResult ?: return
    val clickedOffset = layout.getOffsetForPosition(offset)
    val lineIndex = layout.getLineForOffset(clickedOffset)
    val lines = content.text.lines()
    if (lineIndex >= lines.size) return

    val line = lines[lineIndex]
    val trimmedLine = line.trimStart()
    val checkboxRegex = Regex("""^\s*-\s\[[ x]\]\s?.*""", RegexOption.IGNORE_CASE)
    if (!checkboxRegex.matches(trimmedLine)) return

    val lineStartOffset = layout.getLineStart(lineIndex)
    val originalIndentLength = line.takeWhile { it.isWhitespace() }.length
    val offsetInLine = clickedOffset - lineStartOffset
    val checkboxStart = originalIndentLength
    val checkboxEnd = originalIndentLength + 8

    if (offsetInLine in checkboxStart until checkboxEnd) {
        onToggleCheckbox(lineIndex)
    }
}
