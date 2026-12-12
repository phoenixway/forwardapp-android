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
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.romankozak.forwardappmobile.R
import com.romankozak.forwardappmobile.core.sync.WorkspaceLifecycleConflict

@Composable
internal fun DeviceSyncWorkspaceConflict(
    row: WorkspaceLifecycleConflict,
    choose: (WorkspaceLifecycleConflict, Boolean) -> Unit,
) {
    var open by remember(row) { mutableStateOf(false) }
    var delete by remember(row, open) { mutableStateOf<Boolean?>(null) }
    val title = stringResource(R.string.sync_owner_title, row.name)
    TextButton(onClick = { open = true }) {
        Column {
            Text(title, color = MaterialTheme.colorScheme.error)
            row.choice?.let {
                Text(stringResource(if (it) R.string.sync_owner_will_delete else R.string.sync_owner_will_keep))
            }
        }
    }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                Text(stringResource(if (row.localDeleted) R.string.sync_owner_local_delete else R.string.sync_owner_remote_delete,
                    row.deletedName ?: row.name))
                Text(stringResource(R.string.sync_owner_counts, row.records, row.links, row.placements),
                    Modifier.padding(vertical = 8.dp))
                row.example?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (row.blocked) Text(stringResource(R.string.sync_owner_children), color = MaterialTheme.colorScheme.error)
                for (option in listOf(false, true)) {
                    val enabled = !option || !row.blocked
                    Row(Modifier.fillMaxWidth().selectable(selected = delete == option, enabled = enabled,
                        role = Role.RadioButton, onClick = { delete = option }).padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = delete == option, enabled = enabled, onClick = null)
                        Text(stringResource(if (option) R.string.sync_owner_delete else R.string.sync_owner_keep),
                            Modifier.padding(start = 12.dp))
                    }
                }
                Text(stringResource(R.string.sync_owner_retry), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(enabled = delete != null, onClick = {
                delete?.let { choose(row, it) }
                open = false
            }) { Text(stringResource(R.string.sync_preference_choose)) }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.sync_preference_later)) } },
    )
}
