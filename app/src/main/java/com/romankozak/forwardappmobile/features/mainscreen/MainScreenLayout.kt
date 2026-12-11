package com.romankozak.forwardappmobile.features.mainscreen

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.romankozak.forwardappmobile.features.sync.PreferenceConflictNotice
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.romankozak.forwardappmobile.core.data.models.entities.LinkType
import com.romankozak.forwardappmobile.core.data.models.entities.RecentItem
import com.romankozak.forwardappmobile.core.navigation.EnhancedNavigationManager
import com.romankozak.forwardappmobile.core.navigation.NavTarget
import com.romankozak.forwardappmobile.core.navigation.navigateOrFallback
import com.romankozak.forwardappmobile.core.navigation.routes.NavigationRoutes
import com.romankozak.forwardappmobile.core.navigation.routes.STRATEGIC_MANAGEMENT_ROUTE
import com.romankozak.forwardappmobile.features.ai.insights.AiInsightsViewModel
import com.romankozak.forwardappmobile.features.activitytracker.ActivityTrackerViewModel
import com.romankozak.forwardappmobile.features.contexts.ui.context_hierarchy_screen.ContextHierarchyScreenViewModel
import com.romankozak.forwardappmobile.features.contexts.ui.context_hierarchy_screen.components.ContextMarkersSheet
import com.romankozak.forwardappmobile.features.daymanagement.runtime.presentation.DayManagementRuntimeViewModel
import com.romankozak.forwardappmobile.features.daymanagement.ui.DayManagementScreen
import com.romankozak.forwardappmobile.features.daymanagement.ui.DayManagementTab
import com.romankozak.forwardappmobile.features.daymanagement.ui.DayManagementViewModel
import com.romankozak.forwardappmobile.features.daymanagement.ui.defaultTodayTabForRuntimeState
import com.romankozak.forwardappmobile.features.daymanagement.ui.dayfocus.DayFocusesViewModel
import com.romankozak.forwardappmobile.features.daymanagement.ui.dayplan.DayPlanViewModel
import com.romankozak.forwardappmobile.features.daymanagement.ui.daythemes.DayThemesViewModel
import com.romankozak.forwardappmobile.features.globalsearch.GlobalCreateActionsHost
import com.romankozak.forwardappmobile.features.globalsearch.GlobalCreateRequest
import com.romankozak.forwardappmobile.features.missions.presentation.TacticalManagementScreen
import com.romankozak.forwardappmobile.features.missions.presentation.TacticalMissionViewModel
import com.romankozak.forwardappmobile.features.mainscreen.session.SessionModeState
import com.romankozak.forwardappmobile.features.recent.RecentViewModel
import com.romankozak.forwardappmobile.features.strategicmanagement.StrategicManagementScreen
import com.romankozak.forwardappmobile.features.userawareness.UserAwarenessHeaderBadge
import com.romankozak.forwardappmobile.features.userawareness.UserAwarenessQuickSwitchDialog
import com.romankozak.forwardappmobile.features.userawareness.UserAwarenessViewModel
import com.romankozak.forwardappmobile.ui.components.header.CommandDeckHeaderPreset
import com.romankozak.forwardappmobile.ui.components.header.CommandDeckBackgroundModifier
import com.romankozak.forwardappmobile.ui.components.header.FAHeader
import com.romankozak.forwardappmobile.ui.components.header.FAHeaderBackground
import com.romankozak.forwardappmobile.ui.dialogs.WifiImportDialog
import com.romankozak.forwardappmobile.ui.dialogs.WifiServerDialog
import kotlinx.coroutines.launch
import java.net.URLEncoder
import kotlin.math.abs

const val MAIN_SCREEN_DASHBOARD_ROUTE = "command_deck_dashboard"
const val MAIN_SCREEN_CORE_ROUTE = "command_deck_core"
const val MAIN_SCREEN_STRATEGIC_ARC_ROUTE = "command_deck_strategic_arc"
const val MAIN_SCREEN_TACTICS_ROUTE = "command_deck_tactics"
const val MAIN_SCREEN_TODAY_ROUTE = "command_deck_today"

@Composable
fun MainScreenLayout(
    navController: NavController,
    navigationManager: EnhancedNavigationManager? = null,
    onNavigateToProjectHierarchy: () -> Unit,
    onNavigateToManageContextMarkers: () -> Unit = {},
    onNavigateToPresets: () -> Unit,
    onNavigateToCharacter: () -> Unit,
    onNavigateToGlobalSearch: () -> Unit,
    onNavigateToQuickCatch: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToDeviceSync: () -> Unit,
    onNavigateToPeerUpdates: () -> Unit,
    onNavigateToInbox: () -> Unit,
    onNavigateToTracker: () -> Unit,
    onNavigateToReminders: () -> Unit,
    onNavigateToAiChat: () -> Unit,
    onNavigateToAiInsights: () -> Unit,
    onNavigateToAiLifeManagement: () -> Unit,
    // New Import/Export Callbacks
    onExportToFile: () -> Unit,
    onImportFromFileRequest: (Uri) -> Unit,
    onSelectiveImportFromFileRequest: (Uri) -> Unit,
    onExportAttachments: () -> Unit,
    onImportAttachmentsFromFileRequest: (Uri) -> Unit,
    onWifiPush: (String) -> Unit,
    onShowWifiServer: () -> Unit,
    onShowWifiImport: () -> Unit,
    onNavigateToSyncScreenWithData: (String) -> Unit,
    onNavigateToAttachments: () -> Unit,
    onNavigateToScripts: () -> Unit,
    onNavigateToEntityLibrary: () -> Unit,
    onNavigateToRecentItem: (RecentItem) -> Unit,
    recentViewModel: RecentViewModel = hiltViewModel(),
    commandDeckViewModel: CommandDeckViewModel = hiltViewModel(),
    contextHierarchyViewModel: ContextHierarchyScreenViewModel = hiltViewModel(),
) {
    val tabs =
        listOf(
            CommandDeckTab.Dashboard,
            CommandDeckTab.Today,
            CommandDeckTab.Tactics,
            CommandDeckTab.StrategicArc,
            CommandDeckTab.Strategy,
            CommandDeckTab.Core,
        )
    val initialTab = commandDeckViewModel.getSelectedTab()
    val pagerState =
        rememberPagerState(
            initialPage = tabs.indexOf(initialTab).takeIf { it >= 0 } ?: 0,
        ) {
            tabs.size
        }
    val scope = rememberCoroutineScope()

    val currentRoute =
        when (tabs[pagerState.currentPage]) {
            CommandDeckTab.Dashboard -> MAIN_SCREEN_DASHBOARD_ROUTE
            CommandDeckTab.Core -> MAIN_SCREEN_CORE_ROUTE
            CommandDeckTab.Strategy -> STRATEGIC_MANAGEMENT_ROUTE
            CommandDeckTab.StrategicArc -> MAIN_SCREEN_STRATEGIC_ARC_ROUTE
            CommandDeckTab.Tactics -> MAIN_SCREEN_TACTICS_ROUTE
            CommandDeckTab.Today -> MAIN_SCREEN_TODAY_ROUTE
        }

    val snackbarHostState = remember { SnackbarHostState() }
    PreferenceConflictNotice(snackbarHostState, onNavigateToDeviceSync)
    val dayManagementViewModel: DayManagementViewModel = hiltViewModel()
    val dayManagementRuntimeViewModel: DayManagementRuntimeViewModel = hiltViewModel()
    val dayPlanViewModel: DayPlanViewModel = hiltViewModel()
    val activityTrackerViewModel: ActivityTrackerViewModel = hiltViewModel()
    val dayFocusesViewModel: DayFocusesViewModel = hiltViewModel()
    val dayThemesViewModel: DayThemesViewModel = hiltViewModel()
    val dayManagementUiState by dayManagementViewModel.uiState.collectAsStateWithLifecycle()
    val dayManagementRuntimeUiState by dayManagementRuntimeViewModel.uiState.collectAsStateWithLifecycle()
    val defaultTodayTab = defaultTodayTabForRuntimeState(dayManagementRuntimeUiState.runtimeState)
    val selectedTodayTab = commandDeckViewModel.getSelectedTodayTab(defaultTodayTab)
    val context = LocalContext.current
    val userAwarenessViewModel: UserAwarenessViewModel = hiltViewModel()
    val aiInsightsViewModel: AiInsightsViewModel = hiltViewModel()
    val focusContextsViewModel: FocusContextsViewModel = hiltViewModel()
    val tacticalMissionViewModel: TacticalMissionViewModel = hiltViewModel()
    val tacticalObsidianVaultName by tacticalMissionViewModel.obsidianVaultName.collectAsStateWithLifecycle()
    val activeUserAwarenessState by userAwarenessViewModel.activeState.collectAsStateWithLifecycle()
    val sessionModeState by commandDeckViewModel.sessionModeState.collectAsStateWithLifecycle()

    LaunchedEffect(currentRoute, selectedTodayTab) {
        if (currentRoute == MAIN_SCREEN_TODAY_ROUTE && dayManagementUiState.selectedTab != selectedTodayTab) {
            dayManagementViewModel.selectTab(selectedTodayTab)
        }
    }
    val latestSessionReason by commandDeckViewModel.latestSessionReason.collectAsStateWithLifecycle()
    var isSessionModeCardExpanded by remember { mutableStateOf(commandDeckViewModel.isSessionModeCardExpanded()) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showStateSwitchDialog by remember { mutableStateOf(false) }
    var showContextMarkersSheet by remember { mutableStateOf(false) }
    var showGlobalCreateSheet by remember { mutableStateOf(false) }
    var globalCreateRequest by remember { mutableStateOf<GlobalCreateRequest?>(null) }

    LaunchedEffect(commandDeckViewModel) {
        commandDeckViewModel.importExportUiEvents.collect { message ->
            when (message) {
                is CommandDeckUiEvent.ShowMessage -> snackbarHostState.showSnackbar(message.message)
                is CommandDeckUiEvent.ShowSessionModeChanged -> Unit
                is CommandDeckUiEvent.NavigateToSyncScreenWithData ->
                    onNavigateToSyncScreenWithData(message.json)
            }
        }
    }

    LaunchedEffect(commandDeckViewModel) {
        commandDeckViewModel.uiEvents.collect { event ->
            when (event) {
                is CommandDeckUiEvent.ShowMessage -> snackbarHostState.showSnackbar(event.message)
                is CommandDeckUiEvent.ShowSessionModeChanged -> {
                    val primaryResult =
                        snackbarHostState.showSnackbar(
                            message = event.message,
                            actionLabel = "Report why mode changed",
                            duration = SnackbarDuration.Short,
                        )
                    if (primaryResult == SnackbarResult.ActionPerformed) {
                        commandDeckViewModel.prepareModeChangeReason(event.newMode)
                    }

                    if (event.previousMode != null) {
                        val secondaryResult =
                            snackbarHostState.showSnackbar(
                                message = "Попередній режим ${event.previousMode.title} завершено",
                                actionLabel = "Report prev mode results",
                                duration = SnackbarDuration.Short,
                            )
                        if (secondaryResult == SnackbarResult.ActionPerformed) {
                            commandDeckViewModel.preparePreviousSessionResult(event.previousMode)
                        }
                    }
                }
                is CommandDeckUiEvent.NavigateToSyncScreenWithData ->
                    onNavigateToSyncScreenWithData(event.json)
            }
        }
    }

    LaunchedEffect(dayManagementUiState.dayPlanId) {
        dayManagementUiState.dayPlanId?.let(dayPlanViewModel::loadDataForPlan)
    }

    val headerModifier =
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
        ) { commandDeckViewModel.openContextInput() }

    val selectedTabIndex = pagerState.currentPage
    LaunchedEffect(selectedTabIndex, tabs) {
        tabs.getOrNull(selectedTabIndex)?.let(commandDeckViewModel::setSelectedTab)
    }
    val dashboardTabIndex = tabs.indexOf(CommandDeckTab.Dashboard)
    BackHandler(enabled = selectedTabIndex != dashboardTabIndex) {
        scope.launch {
            pagerState.scrollToPage(dashboardTabIndex)
        }
    }
    val titleStateBadge: @Composable (() -> Unit) = {
        UserAwarenessHeaderBadge(
            activeState = activeUserAwarenessState,
            onOpenQuickSwitch = { showStateSwitchDialog = true },
        )
    }
    val dashboardHeaderContent: @Composable () -> Unit = {
        val isDebugBuild = com.romankozak.forwardappmobile.BuildConfig.BUILD_TYPE == "debug"
        val showBadge =
            isDebugBuild ||
                com.romankozak.forwardappmobile.BuildConfig.IS_EXPERIMENTAL_BUILD
        val layout =
            CommandDeckHeaderPreset(
                onClick = {},
                onRightClick = { onNavigateToCharacter() },
                titleTrailingContent = titleStateBadge,
                rightContent = {
                    if (showBadge) {
                        Badge(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        ) {
                            Text(
                                text =
                                    if (isDebugBuild) {
                                        "Debug"
                                    } else {
                                        "Experimental"
                                    },
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                },
            )
        Box(
            modifier =
                headerModifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                        .then(CommandDeckBackgroundModifier())
                        .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                layout.Content()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                when (currentRoute) {
                    MAIN_SCREEN_DASHBOARD_ROUTE -> Unit

                    MAIN_SCREEN_CORE_ROUTE -> Unit

                    MAIN_SCREEN_TODAY_ROUTE -> Unit

                    STRATEGIC_MANAGEMENT_ROUTE -> Unit

                    MAIN_SCREEN_STRATEGIC_ARC_ROUTE -> Unit

                    MAIN_SCREEN_TACTICS_ROUTE -> Unit

                    else ->
                        FAHeader(
                            layout = CommandDeckHeaderPreset(onClick = {}, titleTrailingContent = titleStateBadge),
                            backgroundStyle = FAHeaderBackground.CommandDeck,
                            modifier = headerModifier,
                        )
                }
            },
            bottomBar = {
                MainScreenBottomBar(
                    currentRoute = currentRoute,
                    onOpenStrategicArtifact = { documentId ->
                        navigationManager.navigateOrFallback(navController,
                            NavTarget.NoteDocument(id = documentId, startEdit = true), recordInHistory = false)
                    },
                    contextHierarchyViewModel = contextHierarchyViewModel,
                    onNavigateToProjectHierarchy = onNavigateToProjectHierarchy,
                    onShowContextMarkersSheet = { showContextMarkersSheet = true },
                    onNavigateToPresets = onNavigateToPresets,
                    onNavigateToGlobalSearch = onNavigateToGlobalSearch,
                    onNavigateToQuickCatch = { globalCreateRequest = GlobalCreateRequest.QUICK_CAPTURE },
                    onShowCreateActions = { showGlobalCreateSheet = true },
                    onNavigateToSettings = onNavigateToSettings,
                    onNavigateToDeviceSync = onNavigateToDeviceSync,
                    onNavigateToPeerUpdates = onNavigateToPeerUpdates,
                    onNavigateToInbox = onNavigateToInbox,
                    onNavigateToTracker = onNavigateToTracker,
                    onNavigateToReminders = onNavigateToReminders,
                    onNavigateToAiChat = onNavigateToAiChat,
                    onNavigateToAiInsights = onNavigateToAiInsights,
                    onNavigateToAiLifeManagement = onNavigateToAiLifeManagement,
                    onExportToFile = onExportToFile,
                    onImportFromFileRequest = onImportFromFileRequest,
                    onSelectiveImportFromFileRequest = onSelectiveImportFromFileRequest,
                    onExportAttachments = onExportAttachments,
                    onImportAttachmentsFromFileRequest = onImportAttachmentsFromFileRequest,
                    onWifiPush = onWifiPush,
                    onShowWifiServer = onShowWifiServer,
                    onShowWifiImport = onShowWifiImport,
                    onNavigateToAttachments = onNavigateToAttachments,
                    onNavigateToScripts = onNavigateToScripts,
                    onNavigateToEntityLibrary = onNavigateToEntityLibrary,
                    onShowAbout = { showAboutDialog = true },
                    onNavigateToRecentItem = onNavigateToRecentItem,
                    recentViewModel = recentViewModel,
                    dayManagementViewModel = dayManagementViewModel,
                    dayManagementRuntimeViewModel = dayManagementRuntimeViewModel,
                    dayManagementRuntimeUiState = dayManagementRuntimeUiState,
                    selectedTodayTab = selectedTodayTab,
                    dayPlanViewModel = dayPlanViewModel,
                    activityTrackerViewModel = activityTrackerViewModel,
                    dayFocusesViewModel = dayFocusesViewModel,
                    dayThemesViewModel = dayThemesViewModel,
                    tacticalMissionViewModel = tacticalMissionViewModel,
                )
            },
        ) { paddingValues ->
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(paddingValues)
                        .background(Color.Transparent),
            ) {
                Spacer(Modifier.height(8.dp))

                CommandDeckTabRow(
                    tabs = tabs,
                    selectedTabIndex = selectedTabIndex,
                    onTabSelected = { index ->
                        scope.launch {
                            pagerState.scrollToPage(index)
                        }
                    },
                )

                if (currentRoute == MAIN_SCREEN_DASHBOARD_ROUTE) {
                    Spacer(Modifier.height(6.dp))
                    dashboardHeaderContent()
                    Spacer(Modifier.height(4.dp))
                } else {
                    Spacer(Modifier.height(4.dp))
                }

                MainScreenPagerContent(
                    onNavigateToRecentItem = onNavigateToRecentItem,
                    tabs = tabs,
                    pagerState = pagerState,
                    navController = navController,
                    navigationManager = navigationManager,
                    context = context,
                    aiInsightsViewModel = aiInsightsViewModel,
                    focusContextsViewModel = focusContextsViewModel,
                    tacticalMissionViewModel = tacticalMissionViewModel,
                    tacticalObsidianVaultName = tacticalObsidianVaultName,
                    dayManagementViewModel = dayManagementViewModel,
                    currentDayManagementTab = selectedTodayTab,
                    defaultTodayTab = selectedTodayTab,
                    onTodayTabSelected = commandDeckViewModel::setSelectedTodayTab,
                    dayManagementRuntimeViewModel = dayManagementRuntimeViewModel,
                    dayPlanViewModel = dayPlanViewModel,
                    activityTrackerViewModel = activityTrackerViewModel,
                    dayFocusesViewModel = dayFocusesViewModel,
                    dayThemesViewModel = dayThemesViewModel,
                    sessionModeState = sessionModeState,
                    latestSessionReason = latestSessionReason,
                    onSessionModeSelected = commandDeckViewModel::setSessionMode,
                    isSessionModeCardExpanded = isSessionModeCardExpanded,
                    onSessionModeCardExpandedChange = { expanded ->
                        isSessionModeCardExpanded = expanded
                        commandDeckViewModel.setSessionModeCardExpanded(expanded)
                    },
                )
            }
        }

        MainScreenCommandDeckTransientUi(commandDeckViewModel = commandDeckViewModel)

        GlobalCreateActionsHost(
            showCreateSheet = showGlobalCreateSheet,
            request = globalCreateRequest,
            onRequestConsumed = { globalCreateRequest = null },
            quickCaptureEnabled = true,
            onDismissCreateSheet = { showGlobalCreateSheet = false },
            onCreateContext = commandDeckViewModel::createContext,
            onCreateDocument = commandDeckViewModel::createAttachmentFromCommandDeck,
            onCreateCanonicalNote = {
                navController.navigate(NavigationRoutes.LEGACY_NOTE_CREATE)
            },
            onSemanticEntityCreated = { subjectId ->
                navigationManager?.navigate(NavTarget.SemanticEntityEditor(subjectId))
            },
            onCreateReminder = commandDeckViewModel::createReminder,
            snackbarHostState = snackbarHostState,
        )

        if (showStateSwitchDialog) {
            UserAwarenessQuickSwitchDialog(
                onDismiss = { showStateSwitchDialog = false },
                onNormal = userAwarenessViewModel::setNormal,
                onExhaustion = userAwarenessViewModel::setExhaustion,
                onUnproductive = userAwarenessViewModel::setUnproductive,
                onCrisis = userAwarenessViewModel::setCrisis,
            )
        }

        MainScreenContextMarkersSheet(
            showSheet = showContextMarkersSheet,
            onDismiss = { showContextMarkersSheet = false },
            contextHierarchyViewModel = contextHierarchyViewModel,
            onManageContextMarkers = onNavigateToManageContextMarkers,
            navigationManager = navigationManager,
            navController = navController,
            onContextSelected = { contextMarkerName, tag ->
                showContextMarkersSheet = false
                scope.launch {
                    val normalizedTag = tag?.trim()?.takeIf { it.isNotBlank() }?.let {
                        if (it.startsWith("#")) it else "#$it"
                    }
                    val targetContextId = normalizedTag?.let { normalized ->
                        contextHierarchyViewModel.findFirstContextIdForTag(normalized)
                    }

                    if (targetContextId != null) {
                        navigationManager.navigateOrFallback(
                            navController = navController,
                            target =
                                NavTarget.ContextDetail(
                                    contextId = targetContextId,
                                    initialViewMode = "BACKLOG",
                                    initialTagQuery = normalizedTag,
                                ),
                            recordInHistory = true,
                        )
                    } else {
                        contextHierarchyViewModel.onEvent(
                            com.romankozak.forwardappmobile
                                .features.contexts.ui.context_hierarchy_screen.models
                                .ContextHierarchyScreenEvent.ContextSelected(
                                    contextMarkerName,
                                ),
                        )
                    }
                }
            },
        )

        MainScreenCommandDeckDialogs(commandDeckViewModel = commandDeckViewModel)
        MainScreenAboutDialog(
            showDialog = showAboutDialog,
            onDismiss = { showAboutDialog = false },
            contextHierarchyViewModel = contextHierarchyViewModel,
        )
    }
}

@Composable
private fun MainScreenCommandDeckTransientUi(commandDeckViewModel: CommandDeckViewModel) {
    val isContextInputVisible by commandDeckViewModel.isContextInputVisible.collectAsStateWithLifecycle()
    val contextInputText by commandDeckViewModel.contextInputText.collectAsStateWithLifecycle()

    ContextInputOverlay(
        visible = isContextInputVisible,
        text = contextInputText,
        onTextChange = commandDeckViewModel::onContextInputChange,
        onSend = commandDeckViewModel::submitContextInput,
        onTrack = commandDeckViewModel::startContextTracking,
        onClear = commandDeckViewModel::clearContextInput,
        onDismiss = commandDeckViewModel::closeContextInput,
    )
}

@Composable
private fun MainScreenCommandDeckDialogs(commandDeckViewModel: CommandDeckViewModel) {
    val importChoiceUri by commandDeckViewModel.importChoiceUri.collectAsStateWithLifecycle()
    val importOperation by commandDeckViewModel.importOperation.collectAsStateWithLifecycle()
    val exportChoiceVisible by commandDeckViewModel.exportChoiceVisible.collectAsStateWithLifecycle()
    val syncUiState by commandDeckViewModel.syncUiState.collectAsStateWithLifecycle()
    val showWifiImportDialog by commandDeckViewModel.showWifiImportDialog.collectAsStateWithLifecycle()

    if (importChoiceUri != null) {
        val importInProgress = importOperation != null

        AlertDialog(
            onDismissRequest = {
                if (!importInProgress) {
                    commandDeckViewModel.onImportChoiceDismiss()
                }
            },
            title = {
                Text(
                    when (importOperation) {
                        CommandDeckImportOperation.RESTORE -> "Відновлення даних"
                        CommandDeckImportOperation.MERGE -> "Об’єднання даних"
                        null -> "Імпорт резервної копії"
                    },
                )
            },
            text = {
                if (importInProgress) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            when (importOperation) {
                                CommandDeckImportOperation.RESTORE ->
                                    "Відновлення резервної копії…"
                                CommandDeckImportOperation.MERGE ->
                                    "Об’єднання даних…"
                                null -> ""
                            },
                        )
                    }
                } else {
                    Text(
                        "Відновити: повністю замінити поточні дані даними з резервної копії. " +
                            "Об’єднати: зберегти поточні дані та додати або оновити дані з резервної копії.",
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.SpaceBetween) {
                    Button(
                        onClick = { commandDeckViewModel.confirmRestore(importChoiceUri!!) },
                        enabled = !importInProgress,
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                            ),
                    ) {
                        Text("Відновити")
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { commandDeckViewModel.confirmMerge(importChoiceUri!!) },
                        enabled = !importInProgress,
                    ) {
                        Text("Об’єднати")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = commandDeckViewModel::onImportChoiceDismiss,
                    enabled = !importInProgress,
                ) {
                    Text("Скасувати")
                }
            },
        )
    }

    if (exportChoiceVisible) {
        AlertDialog(
            onDismissRequest = commandDeckViewModel::onExportChoiceDismiss,
            title = { Text("Choose Export Version") },
            text = { Text("Would you like to export a V1 (legacy) or V2 (snapshot) backup file?") },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.SpaceBetween) {
                    Button(onClick = commandDeckViewModel::confirmExportV1) {
                        Text("Export V1")
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = commandDeckViewModel::confirmExportV2) {
                        Text("Export V2")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = commandDeckViewModel::onExportChoiceDismiss) {
                    Text("Cancel")
                }
            },
        )
    }

    if (syncUiState.showWifiServerDialog) {
        WifiServerDialog(
            address = syncUiState.wifiServerAddress,
            onDismiss = commandDeckViewModel::onDismissWifiServerDialog,
        )
    }

    if (showWifiImportDialog) {
        WifiImportDialog(
            desktopAddress = syncUiState.desktopAddress,
            onAddressChange = commandDeckViewModel::onWifiImportAddressChange,
            onDismiss = commandDeckViewModel::onDismissWifiImportDialog,
            onConfirm = commandDeckViewModel::onWifiImportConfirm,
        )
    }
}

@Composable
@Suppress("UnusedParameter")
private fun MainScreenContextMarkersSheet(
    showSheet: Boolean,
    onDismiss: () -> Unit,
    contextHierarchyViewModel: ContextHierarchyScreenViewModel,
    onManageContextMarkers: () -> Unit,
    navigationManager: EnhancedNavigationManager?,
    navController: NavController,
    onContextSelected: (String, String?) -> Unit,
) {
    val contextUiState by contextHierarchyViewModel.uiState.collectAsStateWithLifecycle()

    ContextMarkersSheet(
        showSheet = showSheet,
        onDismiss = onDismiss,
        contextMarkers = contextUiState.allContextMarkers,
        contextMarkerToEmojiMap = contextUiState.contextMarkerToEmojiMap,
        onManageContextMarkers = onManageContextMarkers,
        onContextSelected = onContextSelected,
    )
}

@Composable
private fun MainScreenAboutDialog(
    showDialog: Boolean,
    onDismiss: () -> Unit,
    contextHierarchyViewModel: ContextHierarchyScreenViewModel,
) {
    if (!showDialog) {
        return
    }

    val contextUiState by contextHierarchyViewModel.uiState.collectAsStateWithLifecycle()
    com.romankozak.forwardappmobile.ui.dialogs.AboutAppDialog(
        stats = contextUiState.appStatistics,
        onDismiss = onDismiss,
    )
}
