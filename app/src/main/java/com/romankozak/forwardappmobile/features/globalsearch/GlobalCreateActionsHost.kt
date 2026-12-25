package com.romankozak.forwardappmobile.features.globalsearch

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import com.romankozak.forwardappmobile.features.quickcapture.QuickCaptureScreen
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import com.romankozak.forwardappmobile.features.missions.presentation.LinkPickerTab
import com.romankozak.forwardappmobile.features.missions.presentation.LinkedTargetsPickerDialog
import com.romankozak.forwardappmobile.features.missions.presentation.NewDocumentDraft
import com.romankozak.forwardappmobile.features.missions.presentation.PickerCreateAction
import com.romankozak.forwardappmobile.features.reminders.dialogs.ReminderPropertiesDialog
import com.romankozak.forwardappmobile.features.semantic.SemanticEntityClass
import com.romankozak.forwardappmobile.features.semanticcreation.SemanticEntityCreationDialog
import com.romankozak.forwardappmobile.features.semanticcreation.SemanticEntityCreationEvent
import com.romankozak.forwardappmobile.features.semanticcreation.SemanticEntityCreationViewModel
import com.romankozak.forwardappmobile.ui.components.CreateConnectionType
import com.romankozak.forwardappmobile.ui.components.connectionspanel.ConnectionsCreateActionsDialog
import kotlinx.coroutines.launch

enum class GlobalCreateRequest { WORKSPACE, DOCUMENT, REMINDER, QUICK_CAPTURE }

@Composable
fun GlobalCreateActionsHost(
    showCreateSheet: Boolean,
    onDismissCreateSheet: () -> Unit,
    onCreateContext: (String) -> Unit,
    onCreateDocument: suspend (NewDocumentDraft) -> String?,
    onCreateCanonicalNote: () -> Unit,
    onSemanticEntityCreated: (String) -> Unit,
    onCreateReminder: (Long, String?, String?) -> Unit,
    snackbarHostState: SnackbarHostState,
    request: GlobalCreateRequest? = null,
    onRequestConsumed: () -> Unit = {},
    semanticEntityCreationViewModel: SemanticEntityCreationViewModel = hiltViewModel(),
    quickCaptureEnabled: Boolean = false,
) {
    var showQuickCapture by rememberSaveable { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    var newContextName by remember { mutableStateOf("") }
    var showCreateContextDialog by remember { mutableStateOf(false) }
    var showDocumentCreateActionsDialog by remember { mutableStateOf(false) }
    var pendingDocumentCreateAction by remember { mutableStateOf<PickerCreateAction?>(null) }
    var showCreateReminderDialog by remember { mutableStateOf(false) }
    var showSemanticEntityDialog by remember { mutableStateOf(false) }
    val semanticEntityState by semanticEntityCreationViewModel.uiState.collectAsStateWithLifecycle()

    androidx.compose.runtime.LaunchedEffect(request) {
        when (request) {
            GlobalCreateRequest.WORKSPACE -> { newContextName = ""; showCreateContextDialog = true }
            GlobalCreateRequest.DOCUMENT -> showDocumentCreateActionsDialog = true
            GlobalCreateRequest.REMINDER -> showCreateReminderDialog = true
            GlobalCreateRequest.QUICK_CAPTURE -> showQuickCapture = true
            null -> return@LaunchedEffect
        }
        onRequestConsumed()
    }

    androidx.compose.runtime.LaunchedEffect(semanticEntityCreationViewModel) {
        semanticEntityCreationViewModel.events.collect { event ->
            when (event) {
                is SemanticEntityCreationEvent.Created -> {
                    showSemanticEntityDialog = false
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            message =
                                when {
                                    event.workspaceCreated -> "Сутність і робочий простір створено"
                                    event.entityClass == SemanticEntityClass.ORIENTATION -> "Орієнтир створено"
                                    else -> "Аспект створено"
                                },
                            duration = SnackbarDuration.Short,
                        )
                    }
                    onSemanticEntityCreated(event.id)
                }
            }
        }
    }

    if (showCreateSheet) {
        CreateFromSearchBottomSheet(
            onCreateContext = {
                onDismissCreateSheet()
                newContextName = ""
                showCreateContextDialog = true
            },
            onCreateDocument = {
                onDismissCreateSheet()
                showDocumentCreateActionsDialog = true
            },
            onCreateReminder = {
                onDismissCreateSheet()
                showCreateReminderDialog = true
            },
            onCreateSemanticEntity = {
                onDismissCreateSheet()
                semanticEntityCreationViewModel.reset()
                showSemanticEntityDialog = true
            },
            onQuickCapture = if (quickCaptureEnabled) ({
                onDismissCreateSheet()
                showQuickCapture = true
            }) else null,
            onDismiss = onDismissCreateSheet,
        )
    }
    if (showQuickCapture) {
        QuickCaptureScreen(onClose = { showQuickCapture = false })
    }
    if (showDocumentCreateActionsDialog) {
        ConnectionsCreateActionsDialog(
            onDismiss = { showDocumentCreateActionsDialog = false },
            onActionSelected = { type ->
                showDocumentCreateActionsDialog = false
                when (type) {
                    CreateConnectionType.NOTE_DOCUMENT -> onCreateCanonicalNote()
                    CreateConnectionType.CONTEXT -> {
                        newContextName = ""
                        showCreateContextDialog = true
                    }
                    CreateConnectionType.SCRIPT -> {
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(
                                message = "Скрипт створюється з ConnectionsPanel",
                                duration = SnackbarDuration.Short,
                            )
                        }
                    }
                    else -> pendingDocumentCreateAction = type.toGlobalCreatePickerAction()
                }
            },
        )
    }
    pendingDocumentCreateAction?.let { action ->
        LinkedTargetsPickerDialog(
            contextOptions = emptyList(),
            attachmentOptions = emptyList(),
            preselectedContextIds = emptySet(),
            preselectedAttachmentIds = emptySet(),
            initialTab = LinkPickerTab.ATTACHMENTS,
            allowedTabs = setOf(LinkPickerTab.ATTACHMENTS),
            initialCreateAction = action,
            onDismiss = { pendingDocumentCreateAction = null },
            onContextSelected = {},
            onAttachmentSelected = {
                pendingDocumentCreateAction = null
                coroutineScope.launch {
                    snackbarHostState.showSnackbar(
                        message = "Документ створено",
                        duration = SnackbarDuration.Short,
                    )
                }
            },
            onCreateDocument = onCreateDocument,
        )
    }
    if (showCreateReminderDialog) {
        var title by rememberSaveable { mutableStateOf("") }
        var description by rememberSaveable { mutableStateOf("") }
        ReminderPropertiesDialog(
            contentFields = {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Заголовок") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Текст нагадування") },
                    maxLines = 3,
                )
            },
            onDismiss = { showCreateReminderDialog = false },
            onSetReminder = { timestamp ->
                onCreateReminder(timestamp, title.trim().ifEmpty { null }, description.trim().ifEmpty { null })
                showCreateReminderDialog = false
                coroutineScope.launch {
                    snackbarHostState.showSnackbar(
                        message = "Нагадування додано",
                        duration = SnackbarDuration.Short,
                    )
                }
            },
            currentReminders = emptyList(),
        )
    }
    if (showCreateContextDialog) {
        AlertDialog(
            onDismissRequest = { showCreateContextDialog = false },
            title = { Text("Новий контекст") },
            text = {
                OutlinedTextField(
                    value = newContextName,
                    onValueChange = { newContextName = it },
                    label = { Text("Назва") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newContextName.isNotBlank(),
                    onClick = {
                        val contextName = newContextName
                        showCreateContextDialog = false
                        newContextName = ""
                        onCreateContext(contextName)
                    },
                ) {
                    Text("Створити")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateContextDialog = false }) {
                    Text("Скасувати")
                }
            },
        )
    }
    if (showSemanticEntityDialog) {
        SemanticEntityCreationDialog(
            state = semanticEntityState,
            onNameChange = semanticEntityCreationViewModel::setName,
            onEntityClassChange = semanticEntityCreationViewModel::setEntityClass,
            onOrientationKindChange = semanticEntityCreationViewModel::setOrientationKind,
            onCreateEmbodyingWorkspaceChange = semanticEntityCreationViewModel::setCreateEmbodyingWorkspace,
            onCreate = semanticEntityCreationViewModel::create,
            onDismiss = {
                semanticEntityCreationViewModel.reset()
                showSemanticEntityDialog = false
            },
        )
    }
}

private fun CreateConnectionType.toGlobalCreatePickerAction(): PickerCreateAction =
    when (this) {
        CreateConnectionType.NOTE_DOCUMENT -> PickerCreateAction.NOTE
        CreateConnectionType.MUSIC_NOTE -> PickerCreateAction.MUSIC_NOTE
        CreateConnectionType.CHECKLIST -> PickerCreateAction.CHECKLIST
        CreateConnectionType.EXTERNAL_LINK -> PickerCreateAction.WEB_LINK
        CreateConnectionType.OBSIDIAN_NOTE -> PickerCreateAction.OBSIDIAN
        CreateConnectionType.CONTEXT -> PickerCreateAction.CONTEXT
        CreateConnectionType.SCRIPT -> PickerCreateAction.NOTE
    }
