package com.romankozak.forwardappmobile.features.daymanagement.ui.dayplan

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.romankozak.forwardappmobile.core.navigation.NavTargetRouter
import com.romankozak.forwardappmobile.core.data.models.entities.TaskPriority
import com.romankozak.forwardappmobile.features.attachments.ui.AddObsidianLinkDialog
import com.romankozak.forwardappmobile.features.attachments.ui.AddWebLinkDialog
import com.romankozak.forwardappmobile.features.daymanagement.ui.dayplan.tasklist.AddTaskDialog
import com.romankozak.forwardappmobile.features.daymanagement.ui.daythemes.DayThemesUiState
import com.romankozak.forwardappmobile.features.reminders.dialogs.ReminderPropertiesDialog

@Composable
fun DayPlanDialogsHost(
    state: DayPlanContentState,
    dialogState: DayPlanDialogState,
    overlayState: DayPlanOverlayState,
    viewModel: DayPlanViewModel,
    hapticFeedback: HapticFeedback,
    dayThemesState: DayThemesUiState,
    onToggleTheme: (String, String) -> Unit,
) {
    RecurringTaskDialogs(dialogState = dialogState, viewModel = viewModel)
    PlanCreationDialogs(
        state = state,
        dialogState = dialogState,
        overlayState = overlayState,
        viewModel = viewModel,
    )
    SelectedTaskDialogs(
        state = state,
        dialogState = dialogState,
        overlayState = overlayState,
        viewModel = viewModel,
        hapticFeedback = hapticFeedback,
        dayThemesState = dayThemesState,
        onToggleTheme = onToggleTheme,
    )
}

@Composable
private fun RecurringTaskDialogs(
    dialogState: DayPlanDialogState,
    viewModel: DayPlanViewModel,
) {
    dialogState.taskToEdit?.let { taskWithReminder ->
        EditRecurringTaskDialog(
            taskWithReminder = taskWithReminder,
            onDismiss = { viewModel.dismissEditConfirmationDialog() },
            onConfirmEditSingle = viewModel::editSingleInstanceOfRecurringTask,
            onConfirmEditAll = { viewModel.editAllFutureInstancesOfRecurringTask() },
        )
    }

    dialogState.taskToDelete?.let { taskWithReminder ->
        DeleteRecurringTaskDialog(
            taskWithReminder = taskWithReminder,
            onDismiss = { viewModel.dismissDeleteConfirmationDialog() },
            onConfirmDeleteSingle = viewModel::deleteSingleInstanceOfRecurringTask,
            onConfirmDeleteAll = viewModel::deleteAllFutureInstancesOfRecurringTask,
        )
    }
}

@Composable
private fun PlanCreationDialogs(
    state: DayPlanContentState,
    dialogState: DayPlanDialogState,
    overlayState: DayPlanOverlayState,
    viewModel: DayPlanViewModel,
) {
    if (dialogState.isAddTaskDialogOpen) {
        AddTaskDialog(
            onDismissRequest = viewModel::dismissAddTaskDialog,
            onConfirm = { title, description, duration, scheduledTime, dueTime, priority, strictness, recurrenceRule, points ->
                viewModel.addTask(
                    state.initialDayPlanId,
                    title,
                    description,
                    duration,
                    scheduledTime,
                    dueTime,
                    priority,
                    strictness,
                    recurrenceRule,
                    points,
                )
            },
            dayAnchorTime = state.uiState.dayPlan?.date ?: System.currentTimeMillis(),
            initialPriority = TaskPriority.MEDIUM,
        )
    }

    if (overlayState.showAddUrlDialog.value) {
        AddWebLinkDialog(
            onDismiss = { overlayState.showAddUrlDialog.value = false },
            onConfirm = { url, name ->
                viewModel.addPlanExternalLink(url, name)
                overlayState.showAddUrlDialog.value = false
            },
        )
    }

    if (overlayState.showAddObsidianDialog.value) {
        AddObsidianLinkDialog(
            onDismiss = { overlayState.showAddObsidianDialog.value = false },
            onConfirm = { noteName, displayName, vault ->
                viewModel.addPlanObsidianLink(noteName, displayName, vault)
                overlayState.showAddObsidianDialog.value = false
            },
        )
    }
}

@Composable
private fun SelectedTaskDialogs(
    state: DayPlanContentState,
    dialogState: DayPlanDialogState,
    overlayState: DayPlanOverlayState,
    viewModel: DayPlanViewModel,
    hapticFeedback: HapticFeedback,
    dayThemesState: DayThemesUiState,
    onToggleTheme: (String, String) -> Unit,
) {
    dialogState.selectedTask?.let { selectedTaskWithReminder ->
        if (!dialogState.isEditTaskDialogOpen) {
            TaskOptionsBottomSheet(
                taskWithReminder = selectedTaskWithReminder,
                onDismiss = viewModel::clearSelectedTask,
                actions =
                    TaskOptionsActions(
                        onEdit = { viewModel.onEditTaskClicked(selectedTaskWithReminder) },
                        onDelete = {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.onDeleteTaskClicked(it)
                        },
                        onSetReminder = { overlayState.showReminderDialog.value = true },
                        onAddToToday = { viewModel.copyTaskToTodaysPlan(selectedTaskWithReminder) },
                        onAddToTacticalMissions = { viewModel.addTaskToTacticalMissions(selectedTaskWithReminder) },
                        onCopyToClipboard = { viewModel.copyTaskToEntityClipboard(selectedTaskWithReminder) },
                        onCutToClipboard = { viewModel.cutTaskToEntityClipboard(selectedTaskWithReminder) },
                        onShowInBacklog = state.navigator.onNavigateToBacklog,
                        onMoveToTop = { viewModel.moveTaskToTop(selectedTaskWithReminder) },
                        onMoveToTomorrow = { viewModel.moveTaskToTomorrow(selectedTaskWithReminder) },
                    ),
                showAddToTodayOption = !state.uiState.isToday,
                themes = dayThemesState.themes,
                selectedThemeIds = dayThemesState.assignments[selectedTaskWithReminder.dayTask.id].orEmpty(),
                onToggleTheme = { themeId -> onToggleTheme(selectedTaskWithReminder.dayTask.id, themeId) },
            )
        }
    }

    if (dialogState.isEditTaskDialogOpen && dialogState.selectedTask != null) {
        val taskId = dialogState.selectedTask.dayTask.id
        val navController = state.navigator.navController
        LaunchedEffect(taskId, navController) {
            if (navController != null) openDayTaskProperties(taskId, mode = viewModel.editingMode,
                navigate = { target -> navController.navigate(NavTargetRouter.routeOf(target)) { launchSingleTop = true } },
                clearSelection = { viewModel.dismissEditTaskDialog(); viewModel.clearSelectedTask() })
        }
    }

    if (overlayState.showReminderDialog.value && dialogState.selectedTask != null) {
        ReminderPropertiesDialog(
            onDismiss = {
                overlayState.showReminderDialog.value = false
                viewModel.clearSelectedTask()
            },
            onSetReminder = { reminderTime ->
                dialogState.selectedTask.let { viewModel.setTaskReminder(it.dayTask.id, reminderTime) }
                overlayState.showReminderDialog.value = false
                viewModel.clearSelectedTask()
            },
            onRemoveReminder = { _: String ->
                dialogState.selectedTask.let { viewModel.clearTaskReminder(it.dayTask.id) }
                overlayState.showReminderDialog.value = false
                viewModel.clearSelectedTask()
            },
            currentReminders = listOfNotNull(dialogState.selectedTask.reminder).map { it },
        )
    }
}
