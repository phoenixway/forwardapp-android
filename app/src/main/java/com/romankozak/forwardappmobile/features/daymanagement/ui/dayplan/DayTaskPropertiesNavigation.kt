package com.romankozak.forwardappmobile.features.daymanagement.ui.dayplan

import com.romankozak.forwardappmobile.core.navigation.NavTarget

internal enum class EditingMode { SINGLE, ALL_INSTANCES }

/** Consume the former sheet selection only after opening the canonical editor route. */
internal fun openDayTaskProperties(
    taskId: String,
    navigate: (NavTarget) -> Unit,
    clearSelection: () -> Unit,
    mode: EditingMode = EditingMode.SINGLE,
) {
    navigate(NavTarget.EditTask(taskId, editFuture = mode == EditingMode.ALL_INSTANCES))
    clearSelection() // Returning to Day must not reopen properties or the task action sheet.
}
