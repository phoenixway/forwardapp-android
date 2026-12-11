package com.romankozak.forwardappmobile.features.sync

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.romankozak.forwardappmobile.R
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSnapshot
import com.romankozak.forwardappmobile.data.workspace.WorkspacePreferenceConflict

@Composable
internal fun DeviceSyncPreferenceConflict(
    conflict: WorkspacePreferenceConflict,
    onChoose: (WorkspacePreferenceConflict, WorkspacePresentationPreferencesSnapshot) -> Unit,
) {
    val title = stringResource(R.string.sync_preference_conflict, conflict.workspaceName ?: conflict.workspaceId)
    var open by remember(conflict.workspaceId) { mutableStateOf(false) }
    var selection by remember(conflict, open) { mutableStateOf<WorkspacePresentationPreferencesSnapshot?>(null) }

    TextButton(onClick = { open = true }) { Text(title, color = MaterialTheme.colorScheme.error) }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = {
            val choices = listOf(conflict.local) + conflict.alternatives
            val showCreated = choices.any { it.createdAt != conflict.local.createdAt }
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                Text(stringResource(R.string.sync_preference_prompt))
                choices.forEachIndexed { index, row ->
                    Row(
                        modifier = Modifier.fillMaxWidth().selectable(selected = selection == row,
                            role = Role.RadioButton, onClick = { selection = row }).padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selection == row, onClick = null)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(if (index == 0) stringResource(R.string.sync_preference_local)
                                else stringResource(R.string.sync_preference_incoming, index),
                                style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(R.string.sync_preference_view,
                                row.defaultViewModeName ?: stringResource(R.string.sync_preference_default)))
                            Text(stringResource(R.string.sync_preference_attachments, yesNo(row.isAttachmentsExpanded)))
                            Text(stringResource(R.string.sync_preference_checks, yesNo(row.showCheckboxes)))
                            if (showCreated) Text(stringResource(R.string.sync_preference_created, row.createdAt))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = selection != null, onClick = {
            selection?.let { onChoose(conflict, it) }
            open = false
        }) { Text(stringResource(R.string.sync_preference_choose)) } },
        dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.sync_preference_later)) } },
    )
}

@Composable
private fun yesNo(value: Boolean) = stringResource(if (value) R.string.sync_preference_yes else R.string.sync_preference_no)
