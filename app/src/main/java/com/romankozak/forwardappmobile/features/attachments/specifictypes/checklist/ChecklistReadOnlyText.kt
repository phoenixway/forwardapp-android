package com.romankozak.forwardappmobile.features.attachments.specifictypes.checklist

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle

@Composable
internal fun ChecklistReadOnlyText(
    text: String,
    onWikiLinkClick: (String) -> Unit,
    onLongPress: () -> Unit,
    onPlainTextClick: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentOnWikiLinkClick by rememberUpdatedState(onWikiLinkClick)
    val currentOnPlainTextClick by rememberUpdatedState(onPlainTextClick)
    val accentColor = MaterialTheme.colorScheme.primary
    val textColor = MaterialTheme.colorScheme.onSurface
    val wikiLinkRegex = Regex("\\[\\[([^\\[\\]]+)\\]\\]")

    val annotatedText =
        remember(text, accentColor, textColor) {
            buildAnnotatedString {
                var cursor = 0
                for (match in wikiLinkRegex.findAll(text)) {
                    if (match.range.first > cursor) {
                        withStyle(SpanStyle(color = textColor)) {
                            append(text.substring(cursor, match.range.first))
                        }
                    }
                    val linkValue = match.groupValues[1]
                    val start = length
                    append(extractChecklistWikiDisplay(linkValue))
                    val end = length
                    addStyle(
                        style = SpanStyle(color = accentColor, textDecoration = TextDecoration.Underline),
                        start = start,
                        end = end,
                    )
                    addStringAnnotation(
                        tag = "wikilink",
                        annotation = linkValue,
                        start = start,
                        end = end,
                    )
                    cursor = match.range.last + 1
                }
                if (cursor < text.length) {
                    withStyle(SpanStyle(color = textColor)) {
                        append(text.substring(cursor))
                    }
                }
            }
        }

    Text(
        text = annotatedText,
        modifier =
            modifier.pointerInput(text, annotatedText) {
                detectTapGestures(
                    onLongPress = { currentOnLongPress() },
                    onTap = { position ->
                        val offset = textLayout?.getOffsetForPosition(position) ?: return@detectTapGestures
                        val link = annotatedText.getStringAnnotations("wikilink", offset, offset).firstOrNull()
                        if (link != null) {
                            currentOnWikiLinkClick(link.item)
                        } else {
                            currentOnPlainTextClick(sourceOffsetForRenderedOffset(text, offset, wikiLinkRegex))
                        }
                    },
                )
            },
        style = MaterialTheme.typography.bodyMedium.copy(color = textColor),
        onTextLayout = { textLayout = it },
    )
}

private fun sourceOffsetForRenderedOffset(
    text: String,
    renderedOffset: Int,
    wikiLinkRegex: Regex,
): Int {
    var hiddenCharacters = 0
    for (match in wikiLinkRegex.findAll(text)) {
        val displayLength = extractChecklistWikiDisplay(match.groupValues[1]).length
        val displayEnd = match.range.first - hiddenCharacters + displayLength
        if (renderedOffset < displayEnd) break
        hiddenCharacters += match.value.length - displayLength
    }
    return (renderedOffset + hiddenCharacters).coerceIn(0, text.length)
}

