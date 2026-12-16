package com.romankozak.forwardappmobile.features.quickcapture

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.romankozak.forwardappmobile.R
import com.romankozak.forwardappmobile.domain.tags.extractHashTags

private const val CLOUD_PAGE = 48
private val spaces = Regex("""\s+""")

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickCaptureTagPicker(
    catalog: List<String>,
    draft: String,
    onDismiss: () -> Unit,
    onAdd: (List<String>) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf(listOf<String>()) }
    val used = remember(draft) { extractHashTags(draft).mapTo(hashSetOf()) { it.lowercase() } }
    val available = remember(catalog, used) { catalog.filterNot { it.lowercase() in used } }
    val term = query.trim().trimStart('#').trim().replace(spaces, "-")
    val candidate = "#$term"
    val duplicate = candidate.lowercase() in used
    val matches = remember(available, term) {
        if (term.isEmpty()) available else available.filter { it.contains(term, ignoreCase = true) }
    }
    val exact = matches.firstOrNull { it.equals(candidate, ignoreCase = true) }
    val typed = if (term.isBlank() || duplicate) null else exact ?: candidate
    val pending = selected.ifEmpty { listOfNotNull(typed) }
    val visible = remember(selected, matches) {
        (selected + matches).distinctBy { it.lowercase() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.capture_tag_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().testTag("capture-tag-search"),
                    singleLine = true,
                    label = { Text(stringResource(R.string.capture_tag_query)) },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = if (query.isEmpty()) null else {
                        { IconButton(onClick = { query = "" }) {
                            Icon(Icons.Default.Close, stringResource(R.string.capture_tag_clear))
                        } }
                    },
                )
                key(term) {
                    var limit by remember { mutableIntStateOf(CLOUD_PAGE) }
                    FlowRow(
                        Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (duplicate) {
                            Text(stringResource(R.string.capture_tag_exists))
                        } else if (typed != null && exact == null && selected.none { it.equals(typed, true) }) {
                            AssistChip(
                                onClick = { selected = selected + typed; query = "" },
                                leadingIcon = { Icon(Icons.Default.Add, stringResource(R.string.capture_tag_new)) },
                                label = { TagLabel(typed) },
                            )
                        } else if (visible.isEmpty() && term.isEmpty()) {
                            Text(stringResource(if (used.isEmpty()) R.string.capture_tag_empty else R.string.capture_tag_exists))
                        }
                        visible.take(limit).forEach { tag ->
                            val checked = tag in selected
                            FilterChip(
                                selected = checked,
                                onClick = {
                                    selected = if (checked) selected - tag else selected + tag
                                    if (checked && selected.isEmpty()) query = ""
                                },
                                label = { TagLabel(tag) },
                                leadingIcon = if (!checked) null else {
                                    { Icon(Icons.Default.Check, null, Modifier.size(18.dp)) }
                                },
                            )
                        }
                        if (visible.size > limit) {
                            TextButton(onClick = { limit += CLOUD_PAGE }) { Text(stringResource(R.string.capture_tag_more)) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(pending) }, enabled = pending.isNotEmpty()) {
                val add = stringResource(R.string.capture_tag_add)
                Text(if (selected.isEmpty()) add else "$add (${selected.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.capture_tag_cancel)) }
        },
    )
}

@Composable
private fun TagLabel(tag: String) {
    Text(tag, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
