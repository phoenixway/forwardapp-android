package com.romankozak.forwardappmobile.features.reminders.list

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.romankozak.forwardappmobile.core.data.models.entities.Reminder
import com.romankozak.forwardappmobile.core.navigation.EnhancedNavigationManager
import com.romankozak.forwardappmobile.core.navigation.navigateOrFallback
import com.romankozak.forwardappmobile.features.contexts.ui.context_screen.capabilities.backlog.backlogitems.ProjectItem
import com.romankozak.forwardappmobile.features.contexts.ui.context_screen.components.backlogitems.GoalItem
import com.romankozak.forwardappmobile.features.reminders.components.ReminderAction
import com.romankozak.forwardappmobile.features.reminders.components.ReminderActionsDialog
import com.romankozak.forwardappmobile.features.reminders.dialogs.ReminderPropertiesDialog
import com.romankozak.forwardappmobile.features.reminders.util.ReminderTextUtil
import com.romankozak.forwardappmobile.features.reminders.viewmodel.ReminderListItem
import com.romankozak.forwardappmobile.features.reminders.viewmodel.ReminderViewModel
import com.romankozak.forwardappmobile.features.reminders.viewmodel.RemindersUiEvent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemindersScreen(
    navController: NavController,
    navigationManager: EnhancedNavigationManager? = null,
    viewModel: ReminderViewModel = hiltViewModel(),
) {
    val reminders by viewModel.reminders.collectAsStateWithLifecycle()
    val showPropertiesDialog by viewModel.showPropertiesDialog.collectAsStateWithLifecycle()
    val editingReminder by viewModel.editingReminder.collectAsStateWithLifecycle()
    val currentTimeMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var showActionsDialogForItem by remember { mutableStateOf<ReminderListItem?>(null) }

    LaunchedEffect(Unit) {
        viewModel.loadReminders()
        viewModel.uiEvent.collect { event ->
            when (event) {
                is RemindersUiEvent.Navigate -> {
                    navigationManager.navigateOrFallback(
                        navController = navController,
                        target = event.target,
                    )
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Reminders") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.clearAllReminders() }) {
                        Icon(Icons.Default.ClearAll, contentDescription = "Clear all reminders")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { viewModel.onShowPropertiesDialog() }) {
                Icon(Icons.Default.Add, contentDescription = "Add reminder")
            }
        },
    ) { paddingValues ->
        if (reminders.isEmpty()) {
            EmptyRemindersView(modifier = Modifier.padding(paddingValues))
        } else {
            LazyColumn(modifier = Modifier.padding(paddingValues)) {
                items(reminders) { reminderItem ->
                    when (reminderItem) {
                        is ReminderListItem.GoalReminder -> {
                            GoalItem(
                                goal = reminderItem.goal,
                                obsidianVaultName = "",
                                onCheckedChange = { _ -> },
                                onItemClick = { viewModel.onEditReminder(reminderItem.reminder) },
                                onLongClick = { },
                                onTagClick = { },
                                onRelatedLinkClick = { },
                                emojiToHide = null,
                                contextMarkerToEmojiMap = emptyMap(),
                                isSelected = false,
                                reminders = listOf(reminderItem.reminder),
                                endAction = {
                                    IconButton(onClick = { showActionsDialogForItem = reminderItem }) {
                                        Icon(Icons.Default.MoreHoriz, "...")
                                    }
                                },
                            )
                        }
                        is ReminderListItem.ProjectReminder -> {
                            androidx.compose.material3.ListItem(
                                modifier =
                                    Modifier.clickable {
                                        viewModel.onEditReminder(reminderItem.reminder)
                                    },
                                headlineContent = {
                                    androidx.compose.material3.Text(reminderItem.project.name)
                                },
                                supportingContent = {
                                    reminderItem.project.description
                                        ?.takeIf { it.isNotBlank() }
                                        ?.let { description ->
                                            androidx.compose.material3.Text(description)
                                        }
                                },
                                trailingContent = {
                                    IconButton(onClick = { showActionsDialogForItem = reminderItem }) {
                                        Icon(Icons.Default.MoreHoriz, "...")
                                    }
                                },
                            )
                        }
                        is ReminderListItem.SimpleReminder -> {
                            SimpleReminderItem(
                                reminder = reminderItem.reminder,
                                onItemClick = { viewModel.onEditReminder(reminderItem.reminder) },
                                onMoreClick = { showActionsDialogForItem = reminderItem },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showPropertiesDialog) {
        ReminderPropertiesDialog(
            onDismiss = { viewModel.onDismissPropertiesDialog() },
            onSetReminder = { time ->
                val reminderToUpdate = editingReminder
                if (reminderToUpdate != null) {
                    viewModel.updateReminder(reminderToUpdate.copy(reminderTime = time))
                } else {
                    viewModel.addReminder(time)
                }
                viewModel.onDismissPropertiesDialog()
            },
            onRemoveReminder = { reminderId: String ->
                editingReminder?.let { current ->
                    if (current.id == reminderId) {
                        viewModel.deleteReminder(current)
                    }
                }
                viewModel.onDismissPropertiesDialog()
            },
            currentReminders = editingReminder?.let { listOf(it) } ?: emptyList(),
        )
    }

    showActionsDialogForItem?.let { item ->
        val actions = mutableListOf<ReminderAction>()
        if (item !is ReminderListItem.SimpleReminder) {
            actions +=
                ReminderAction(
                    text = "Show in project",
                    icon = Icons.Outlined.TravelExplore,
                    onClick = {
                        viewModel.showItemInProject(item)
                        showActionsDialogForItem = null
                    },
                )
        }
        actions +=
            ReminderAction(
                text = "Delete",
                icon = Icons.Outlined.Delete,
                onClick = {
                    viewModel.deleteReminder(item.reminder)
                    showActionsDialogForItem = null
                },
                color = MaterialTheme.colorScheme.error,
            )
        ReminderActionsDialog(
            onDismiss = { showActionsDialogForItem = null },
            actions = actions,
        )
    }
}

@Composable
fun EmptyRemindersView(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.NotificationsOff,
                contentDescription = "No reminders",
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            )
            Text(
                text = "No reminders yet",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Натисни +, щоб створити нагадування.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            )
        }
    }
}

@Composable
private fun SimpleReminderItem(
    reminder: Reminder,
    onItemClick: () -> Unit,
    onMoreClick: () -> Unit,
) {
    Card(
        onClick = onItemClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Default.Notifications,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    text = reminder.title ?: reminder.description ?: "Нагадування",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = ReminderTextUtil.formatReminderTime(reminder.reminderTime, System.currentTimeMillis()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onMoreClick) {
                Icon(Icons.Default.MoreHoriz, contentDescription = "More")
            }
        }
    }
}
