package com.romankozak.forwardappmobile.features.contexts.ui.context_screen.usecases

import com.romankozak.forwardappmobile.data.repository.ChecklistRepository
import com.romankozak.forwardappmobile.data.repository.ContextLogRepository
import com.romankozak.forwardappmobile.data.repository.ContextRepository
import com.romankozak.forwardappmobile.data.repository.ContextStructureRepository
import com.romankozak.forwardappmobile.data.repository.DirectionRepository
import com.romankozak.forwardappmobile.data.repository.GoalRepository
import com.romankozak.forwardappmobile.data.repository.LegacyNoteRepository
import com.romankozak.forwardappmobile.data.repository.ListItemRepository
import com.romankozak.forwardappmobile.data.repository.MusicNoteRepository
import com.romankozak.forwardappmobile.data.repository.NoteDocumentRepository
import com.romankozak.forwardappmobile.data.repository.RecentItemsRepository
import com.romankozak.forwardappmobile.data.repository.ReminderRepository
import com.romankozak.forwardappmobile.data.orientation.OrientationDao
import com.romankozak.forwardappmobile.data.workspace.CanonicalWorkspaceRepository
import com.romankozak.forwardappmobile.data.workspace.SystemContextCanonicalInboxDirectionAccess
import com.romankozak.forwardappmobile.data.workspace.SystemContextCanonicalRemainingCapabilityLifecycleAccess
import com.romankozak.forwardappmobile.data.workspace.SystemContextCanonicalBacklogLifecycleAccess
import com.romankozak.forwardappmobile.data.workspace.SystemWorkspacePresentationContextProjector
import com.romankozak.forwardappmobile.data.workspace.WorkspacePresentationPreferences
import com.romankozak.forwardappmobile.data.workspace.WorkspacePresentationPreferencesRepository
import com.romankozak.forwardappmobile.features.contexts.ui.context_screen.state.ContextData
import com.romankozak.forwardappmobile.diagnostics.BacklogAddTrace
import com.romankozak.forwardappmobile.core.data.models.entities.BacklogItemContent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

class ContextScreenDataObserver(
    private val dependencies: ContextScreenDataObserverDependencies,
    private val mapper: ContextScreenDataMapper,
) {
    fun observe(
        contextIdFlow: Flow<String>,
        refreshTriggerFlow: Flow<Int>,
        canonicalWorkspaceRoute: Boolean = false,
    ): Flow<ContextData> {
        return combine(contextIdFlow, refreshTriggerFlow.distinctUntilChanged()) { contextId, _ ->
            contextId
        }.flatMapLatest { contextId ->
            if (contextId.isBlank()) {
                flowOf(ContextData.Empty)
            } else {
                val rawContexts = dependencies.contextRepository.getAllContextsFlow()
                val presentationUniverse =
                    dependencies.systemWorkspacePresentationContextProjector.observePresentationUniverse()
                val currentContextReadModel =
                    combine(presentationUniverse, rawContexts) { presentations, contexts ->
                        contextScreenReadModel(
                            contextId = contextId,
                            presentations = presentations,
                            contexts = contexts,
                        )
                    }
                combine(
                    currentContextReadModel,
                    dependencies.listItemRepository.getItemsForContextStream(contextId),
                    dependencies.contextStructureRepository.observeStructureOnly(contextId),
                    if (canonicalWorkspaceRoute) dependencies.contextLogRepository.getWorkspaceLogsStream(contextId)
                    else dependencies.contextLogRepository.getContextLogsStream(contextId),
                    dependencies.checklistRepository.getChecklistsForContext(contextId),
                    dependencies.noteDocumentRepository.getDocumentsForContext(contextId),
                    dependencies.musicNoteRepository.getMusicNotesForContext(contextId),
                    dependencies.directionRepository.getDirectionItemsForContext(contextId),
                    dependencies.contextRepository.getAttachmentsForContextStream(contextId),
                    dependencies.listItemRepository.getAllEntitiesAsFlow(),
                    dependencies.reminderRepository.getAllReminders(),
                    dependencies.recentItemsRepository.getRecentItems(RECENT_ITEMS_LIMIT),
                    dependencies.noteRepository.observePlacedNotesForWorkspace(contextId),
                    dependencies.goalRepository.getGoalsByContextIdFlow(contextId),
                    dependencies.canonicalWorkspaceRepository
                        .observeCanonicalPresentations()
                        .map { presentations ->
                            presentations[contextId]?.isDeleted == false
                        },
                    dependencies.orientationDao.observeWorkspaceCapabilities(contextId),
                    dependencies.systemInboxDirectionAccess.observeState(contextId),
                    dependencies.systemRemainingCapabilityAccess.observeState(contextId),
                    dependencies.systemBacklogLifecycleAccess.observeState(contextId),
                    dependencies.workspacePresentationPreferencesRepository
                        .observeCanonicalOrNull(contextId)
                        .map { preferences -> preferences ?: WorkspacePresentationPreferences() },
                    if (canonicalWorkspaceRoute) dependencies.canonicalWorkspaceRepository.observeLiveWorkspace(contextId)
                    else flowOf(false),
                ) { args: Array<Any?> ->
                    val loaded = BacklogAddTrace.measureWorkspace(contextId, "observer.map") { mapper.map(
                        contextId = contextId,
                        snapshot = ContextScreenDataSnapshot.fromArgs(args),
                    ) }
                    BacklogAddTrace.targetObserved(contextId, "observer.target_received") { placementId, goalId ->
                        loaded.items.any { it.backlogItem.id == placementId || (goalId != null && (it as? BacklogItemContent.GoalItem)?.goal?.id == goalId) }
                    }
                    loaded
                }
            }
        }
    }
}

private const val RECENT_ITEMS_LIMIT = 100

data class ContextScreenDataObserverDependencies(
    val contextRepository: ContextRepository,
    val listItemRepository: ListItemRepository,
    val contextStructureRepository: ContextStructureRepository,
    val contextLogRepository: ContextLogRepository,
    val checklistRepository: ChecklistRepository,
    val noteDocumentRepository: NoteDocumentRepository,
    val musicNoteRepository: MusicNoteRepository,
    val directionRepository: DirectionRepository,
    val reminderRepository: ReminderRepository,
    val recentItemsRepository: RecentItemsRepository,
    val noteRepository: LegacyNoteRepository,
    val goalRepository: GoalRepository,
    val canonicalWorkspaceRepository: CanonicalWorkspaceRepository,
    val workspacePresentationPreferencesRepository: WorkspacePresentationPreferencesRepository,
    val orientationDao: OrientationDao,
    val systemInboxDirectionAccess: SystemContextCanonicalInboxDirectionAccess,
    val systemRemainingCapabilityAccess: SystemContextCanonicalRemainingCapabilityLifecycleAccess,
    val systemBacklogLifecycleAccess: SystemContextCanonicalBacklogLifecycleAccess,
    val systemWorkspacePresentationContextProjector: SystemWorkspacePresentationContextProjector,
)
