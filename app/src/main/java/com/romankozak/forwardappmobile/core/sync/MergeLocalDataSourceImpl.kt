@file:Suppress("WildcardImport", "MaxLineLength")

package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.sync.datasource.SnapshotMergeOperation
import com.romankozak.forwardappmobile.sync.datasource.measureSnapshotMergeOperation
import com.romankozak.forwardappmobile.sync.datasource.SnapshotMergeStep
import com.romankozak.forwardappmobile.sync.datasource.markSnapshotMergeStep
import androidx.room.withTransaction
import com.romankozak.forwardappmobile.data.planning.day.equivalentCarryThemeCommitments
import com.romankozak.forwardappmobile.data.planning.day.requireCompatibleInitialThemeCarries

import com.romankozak.forwardappmobile.data.workspace.toCanonicalWorkspaceProblemSyncPayloadOrNull
import com.romankozak.forwardappmobile.data.workspace.CanonicalWorkspaceProblemSyncStore
import com.romankozak.forwardappmobile.data.workspace.CanonicalWorkspaceInboxSyncStore
import com.romankozak.forwardappmobile.data.workspace.CanonicalWorkspaceConnectionSyncStore
import com.romankozak.forwardappmobile.data.workspace.CanonicalWorkspaceBacklogSyncStore
import com.romankozak.forwardappmobile.data.workspace.CanonicalWorkspaceTagTransportStore
import com.romankozak.forwardappmobile.data.workspace.SystemWorkspaceTagSeed

import com.romankozak.forwardappmobile.data.logic.TagAssociationHandler

import android.util.Log
import com.romankozak.forwardappmobile.core.data.models.entities.AttachmentEntity
import com.romankozak.forwardappmobile.core.data.models.entities.Context
import com.romankozak.forwardappmobile.core.data.models.entities.ContextAttachmentCrossRef
import com.romankozak.forwardappmobile.core.data.models.entities.ContextConfiguration
import com.romankozak.forwardappmobile.core.data.models.entities.Goal
import com.romankozak.forwardappmobile.core.data.models.sync.ChangeType
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.SyncChange
import com.romankozak.forwardappmobile.core.data.models.sync.requireValidCanonicalDayThemePayload
import com.romankozak.forwardappmobile.core.data.models.sync.requireValidCanonicalOrientationPayload
import com.romankozak.forwardappmobile.core.data.models.sync.requireValidCanonicalPlanningPayload
import com.romankozak.forwardappmobile.core.data.models.sync.hasCanonicalOrientationPayload
import com.romankozak.forwardappmobile.core.data.models.sync.withoutEmbeddedWorkspaceTopology
import com.romankozak.forwardappmobile.core.data.models.sync.withoutEmbeddedMainBeaconTopology
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalEntity
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toEntity
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.toEntity
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.toWorkspaceOwnedEntityOrNull
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspacePresentationPreferencesEntity
import com.romankozak.forwardappmobile.data.dao.*
import com.romankozak.forwardappmobile.data.daythemes.CanonicalDayThemeBootstrapper
import com.romankozak.forwardappmobile.data.daythemes.planCanonicalDayThemeMerge
import com.romankozak.forwardappmobile.data.daythemes.planLegacyDayThemeMerge
import com.romankozak.forwardappmobile.data.orientation.CanonicalOrientationBootstrapper
import com.romankozak.forwardappmobile.data.planning.day.CanonicalDayPlanningAuthorityActivator
import com.romankozak.forwardappmobile.data.orientation.storeCanonicalPayload
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningSyncStore
import com.romankozak.forwardappmobile.data.planning.day.CanonicalDayPlanningScopeExtensionSyncStore
import com.romankozak.forwardappmobile.data.planning.tactical.CanonicalTacticalPlanningAuthorityActivator
import com.romankozak.forwardappmobile.data.planning.tactical.CanonicalTacticalPlanningScopeExtensionSyncStore
import com.romankozak.forwardappmobile.data.planning.strategic.CanonicalStrategicPlanningAuthorityActivator
import com.romankozak.forwardappmobile.data.planning.strategic.CanonicalStrategicPlanningAdapter
import com.romankozak.forwardappmobile.data.planning.strategic.CanonicalStrategicPlanningScopeExtensionSyncStore
import com.romankozak.forwardappmobile.data.recurrence.planCanonicalRecurringSeriesMerge
import com.romankozak.forwardappmobile.shared.core.models.orientation.LegacyOrientationSourceType
import com.romankozak.forwardappmobile.data.hierarchy.container.requireSelectiveBigPictureDependencyClosure
import com.romankozak.forwardappmobile.data.workspace.CanonicalWorkspaceDirectionEntrySyncStore
import com.romankozak.forwardappmobile.data.workspace.ContextWorkspaceWriteThrough
import com.romankozak.forwardappmobile.data.workspace.SystemWorkspaceMaterializer
import com.romankozak.forwardappmobile.data.workspace.capability.CanonicalExecutionLogSyncStore
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.features.ai.data.dao.AiEventDao
import com.romankozak.forwardappmobile.features.ai.data.dao.AiInsightDao
import com.romankozak.forwardappmobile.features.attachments.data.AttachmentDao
import com.romankozak.forwardappmobile.features.contexts.data.DatabaseInitializer
import com.romankozak.forwardappmobile.features.contexts.data.dao.*
import com.romankozak.forwardappmobile.features.daymanagement.runtime.data.DayManagementRuntimeRepository
import com.romankozak.forwardappmobile.features.mainscreen.core.MainBeaconDao
import com.romankozak.forwardappmobile.features.mainscreen.arc.ArcQuestDao
import com.romankozak.forwardappmobile.features.missions.data.*
import com.romankozak.forwardappmobile.sync.datasource.MergeLocalDataSource
import javax.inject.Inject
import javax.inject.Singleton

internal enum class ContextPersistenceMode {
    NORMAL_MERGE,
    RESTORE_COMPATIBILITY,
}

@Singleton
class MergeLocalDataSourceImpl
    @Inject
    constructor(
        private val db: AppDatabase,
        private val contextDao: ContextDao,
        private val goalDao: GoalDao,
        private val attachmentDao: AttachmentDao,
        private val noteDocumentDao: NoteDocumentDao,
        private val musicNoteDao: MusicNoteDao,
        private val chatDao: ChatDao,
        private val dayPlanDao: DayPlanDao,
        private val dayTaskDao: DayTaskDao,
        private val canonicalDayThemeDao: CanonicalDayThemeDao,
        private val canonicalDayThemeBootstrapper: CanonicalDayThemeBootstrapper,
        private val canonicalOrientationBootstrapper: CanonicalOrientationBootstrapper,
        private val canonicalScoringAuthorityActivator: com.romankozak.forwardappmobile.data.orientation.CanonicalScoringAuthorityActivator,
        private val dayPlanningAuthorityActivator: CanonicalDayPlanningAuthorityActivator,
        private val tacticalPlanningAuthorityActivator: CanonicalTacticalPlanningAuthorityActivator,
        private val strategicPlanningAuthorityActivator: CanonicalStrategicPlanningAuthorityActivator,
        private val strategicPlanningAdapter: CanonicalStrategicPlanningAdapter? = null,
        private val contextWorkspaceWriteThrough: ContextWorkspaceWriteThrough,
        private val systemWorkspaceMaterializer: SystemWorkspaceMaterializer,
        private val databaseInitializer: DatabaseInitializer,
        private val canonicalExecutionLogSyncStore: CanonicalExecutionLogSyncStore,
        private val canonicalWorkspaceDirectionEntrySyncStore: CanonicalWorkspaceDirectionEntrySyncStore,
        private val dailyMetricDao: DailyMetricDao,
        private val reminderDao: ReminderDao,
        private val tacticalMissionDao: TacticalMissionDao,
        private val tacticalIterationDao: TacticalIterationDao,
        private val missionStreamDao: MissionStreamDao,
        private val tacticalActivitySlotDao: TacticalActivitySlotDao,
        private val arcQuestDao: ArcQuestDao,
        private val aiInsightDao: AiInsightDao,
        private val dayFocusItemDao: DayFocusItemDao,
        private val checklistDao: ChecklistDao,
        private val conversationFolderDao: ConversationFolderDao,
        private val canonicalRecurringSeriesDao: CanonicalRecurringSeriesDao,
        private val legacyNoteDao: LegacyNoteDao,
        private val scriptDao: ScriptDao,
        private val contextManagementDao: ContextManagementDao,
        private val systemAppDao: SystemAppDao,
        private val activityRecordDao: ActivityRecordDao,
        private val recentItemDao: RecentItemDao,
        private val linkItemDao: LinkItemDao,
        private val aiEventDao: AiEventDao,
        private val lifeManagementLevelStatusDao: LifeManagementLevelStatusDao,
        private val lifeSystemStateDao: LifeSystemStateDao,
        private val mainBeaconDao: MainBeaconDao,
        private val structurePresetDao: StructurePresetDao,
        private val structurePresetItemDao: StructurePresetItemDao,
        private val contextStructureDao: ContextStructureDao,
        private val canonicalWorkspaceProblemSyncStore: CanonicalWorkspaceProblemSyncStore,
        private val canonicalWorkspaceInboxSyncStore: CanonicalWorkspaceInboxSyncStore,
        private val canonicalWorkspaceConnectionSyncStore: CanonicalWorkspaceConnectionSyncStore,
        private val canonicalWorkspaceBacklogSyncStore: CanonicalWorkspaceBacklogSyncStore,
        private val canonicalWorkspaceTagTransportStore: CanonicalWorkspaceTagTransportStore,
        private val systemWorkspaceTagSeed: SystemWorkspaceTagSeed,
        private val focusContextIntervalDao: FocusContextIntervalDao,
        private val userStateIntervalDao: UserStateIntervalDao,
        private val dayManagementRuntimeRepository: DayManagementRuntimeRepository,
        private val tagAssociationHandler: TagAssociationHandler,
    ) : MergeLocalDataSource {
        private val canonicalPlanningSyncStore =
            CanonicalPlanningSyncStore(db)
        private val canonicalDayPlanningScopeExtensionSyncStore =
            CanonicalDayPlanningScopeExtensionSyncStore(db)
        private val canonicalTacticalPlanningScopeExtensionSyncStore =
            CanonicalTacticalPlanningScopeExtensionSyncStore(db)
        private val canonicalStrategicPlanningScopeExtensionSyncStore =
            CanonicalStrategicPlanningScopeExtensionSyncStore(db)

        override suspend fun getGoals(): List<Goal> = goalDao.getAll()

        override suspend fun insertGoals(goals: List<Goal>) = goalDao.insertGoals(goals)

        override suspend fun insertAttachments(attachments: List<AttachmentEntity>) = attachmentDao.insertAttachments(attachments)

        override suspend fun insertContextAttachmentLinks(links: List<ContextAttachmentCrossRef>) =
            attachmentDao.insertContextAttachmentLinks(links)

        override suspend fun applyChanges(changes: List<SyncChange>) {
            require(
                changes.none { change ->
                    change.entity is Context || change.entityType == "Список"
                },
            ) {
                "Legacy approval sync refuses Context-shaped changes after the Context Big Cut"
            }

            contextWorkspaceWriteThrough.mutate {
                changes.forEach { change ->
                    when (change.type) {
                        ChangeType.Add, ChangeType.Update -> applyUpsert(change)
                        ChangeType.Delete -> applyDelete(change)
                        ChangeType.Move -> {
                            // Логіка переміщення, якщо вона буде потрібна в майбутньому
                            Log.d("MergeDataSource", "Move operation not implemented for ${change.id}")
                        }
                    }
                }
            }
        }

        private suspend fun applyUpsert(change: SyncChange) {
            // У SyncChange.entity тип Any, він не може бути null, тому прибираємо Elvis оператор
            when (val entity = change.entity) {
                is Goal -> goalDao.insertGoal(entity)
                is AttachmentEntity -> attachmentDao.insertAttachment(entity)
            }
        }

        private suspend fun applyDelete(change: SyncChange) {
            // Використовуємо правильні назви полів: entityType та id
            when (change.entityType) {
                "Ціль" -> goalDao.deleteGoalById(change.id)
                "Вкладення" -> attachmentDao.deleteAttachment(change.id)
            }
        }

        override suspend fun applySnapshotBundle(bundle: SnapshotBundle) {
            requireCanonicalMergeIngress(bundle)
            if (bundle.workspaces.orEmpty().any { it.provenance == "STANDALONE" }) {
                db.mergeWithWorkspaceReview(bundle, ::workspaceDependencies) { applyCanonicalSnapshotBundle(it) }
            } else if (bundle.planningReferences != null || bundle.planningFormatVersion != null ||
                bundle.managedSubjects?.any { it.isDeleted } == true) {
                // A new item, participation and its SOURCE must be admitted as one persisted unit.
                db.withTransaction { applyCanonicalSnapshotBundle(bundle) }
            } else applyCanonicalSnapshotBundle(bundle)
        }

        override suspend fun applyIndexedSnapshot(bundle: SnapshotBundle, prepare: suspend () -> Unit) {
            requireCanonicalMergeIngress(bundle)
            db.mergeWithWorkspaceReview(bundle, ::workspaceDependencies) { admitted ->
                kotlinx.coroutines.withContext(IndexedWifiTransaction()) {
                    markSnapshotMergeStep(SnapshotMergeStep.PREPARE)
                    prepare()
                    markSnapshotMergeStep(SnapshotMergeStep.VALIDATE_AND_PLAN)
                    applyCanonicalSnapshotBundle(admitted.copy(dayManagementRuntimeState = null))
                    markSnapshotMergeStep(SnapshotMergeStep.FINALIZE)
                    prepare()
                }
            }
            bundle.dayManagementRuntimeState?.let {
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { dayManagementRuntimeRepository.mergeSnapshot(it) }
            }
        }

        private suspend fun workspaceDependencies(): SnapshotBundle {
            val problems = canonicalWorkspaceProblemSyncStore.loadAll()
            return workspaceHierarchySnapshot(db).copy(
                workspacePresentationPreferences = db.workspacePresentationPreferencesDao().getAll().map { it.toTransportSnapshot() },
                workspaceBindings = db.orientationDao().getAllWorkspaceBindings(),
                workspaceCapabilityInstances = db.orientationDao().getAllWorkspaceCapabilities(),
                workspaceTagRefs = canonicalWorkspaceTagTransportStore.loadAll(),
                workspaceProblems = problems.problems,
                workspaceProblemWorkspaceRefs = problems.workspaceRefs,
                workspaceProblemAttachmentRefs = problems.attachmentRefs,
                workspaceDirectionEntries = canonicalWorkspaceDirectionEntrySyncStore.loadAll(),
                canonicalExecutionLogs = canonicalExecutionLogSyncStore.loadAll(),
                workspaceInboxRecords = canonicalWorkspaceInboxSyncStore.loadAll(),
                workspaceConnections = canonicalWorkspaceConnectionSyncStore.loadAll(),
                workspaceBacklogEntries = canonicalWorkspaceBacklogSyncStore.loadAll(),
            )
        }

        override suspend fun applySelectiveSnapshotBundle(bundle: SnapshotBundle) {
            require(bundle.planningCommitmentRelations.isNullOrEmpty()) {
                "Selective Planning composition requires endpoint-selection closure; use full Restore or Merge"
            }
            requireCanonicalMergeIngress(bundle)
            applyCanonicalSnapshotBundle(
                bundle = bundle,
                selectiveHierarchyDelta = true,
            )
        }

        /** Shared canonical writer used by merge and atomic replace after ingress validation. */
        internal suspend fun applyCanonicalSnapshotBundle(
            bundle: SnapshotBundle,
            selectiveHierarchyDelta: Boolean = false,
            contextPersistenceMode: ContextPersistenceMode = ContextPersistenceMode.NORMAL_MERGE,
        ) {
            requireValidCanonicalDayThemePayload(bundle)
            requireValidCanonicalOrientationPayload(bundle)
            requireValidCanonicalPlanningPayload(bundle)
            // Selective payloads must be closed over the exact transported H1
            // occurrences before entering the mutation boundary.
            if (selectiveHierarchyDelta) {
                requireSelectiveBigPictureDependencyClosure(bundle)
            }

            val contextIngress = partitionSystemContextSnapshotIngress(bundle.contexts)
            val contextSnapshotsForPersistence =
                when (contextPersistenceMode) {
                    ContextPersistenceMode.NORMAL_MERGE -> emptyList()
                    ContextPersistenceMode.RESTORE_COMPATIBILITY -> {
                        val retiredContextIds =
                            db.canonicalRetiredContextIds(bundle.workspaces.orEmpty())
                        contextIngress.ordinarySnapshots.withoutLiveRetiredContexts(
                            retiredContextIds = retiredContextIds,
                            id = { it.id },
                            isDeleted = { it.isDeleted },
                        )
                    }
                }
            val contextConfigurations =
                bundle.contextConfigurations.map { snapshot ->
                    ContextConfiguration(
                        id = snapshot.id,
                        contextId = snapshot.contextId,
                        basePresetCode = snapshot.basePresetCode,
                        experimentalCapabilityIds = snapshot.experimentalCapabilityIds.orEmpty(),
                        applyMode = snapshot.applyMode,
                        enableInbox = snapshot.enableInbox,
                        enableLog = snapshot.enableLog,
                        enableAdvanced = snapshot.enableAdvanced,
                        enableDashboard = snapshot.enableDashboard,
                        enableBacklog = snapshot.enableBacklog,
                        enableAttachments = snapshot.enableAttachments,
                        enableAutoLinkSubprojects = snapshot.enableAutoLinkSubprojects,
                        removeInboxEntryAfterTagAutocopy = snapshot.removeInboxEntryAfterTagAutocopy ?: false,
                        removeBacklogEntryAfterTagAutocopy = snapshot.removeBacklogEntryAfterTagAutocopy ?: false,
                        version = snapshot.version,
                        updatedAt = snapshot.updatedAt,
                        isDeleted = snapshot.isDeleted,
                    )
                }
            val legacySystemConfigurationEvidence =
                contextConfigurations.filter { configuration ->
                    isReservedSystemContextId(configuration.contextId)
                }
            val ordinaryContextConfigurations =
                contextConfigurations.filterNot { configuration ->
                    isReservedSystemContextId(configuration.contextId)
                }
            val contextConfigurationsForPersistence =
                when (contextPersistenceMode) {
                    ContextPersistenceMode.NORMAL_MERGE -> emptyList()
                    ContextPersistenceMode.RESTORE_COMPATIBILITY -> ordinaryContextConfigurations
                }
            val legacySystemConfigurationIds =
                legacySystemConfigurationEvidence.mapTo(linkedSetOf()) { configuration ->
                    configuration.id
                }
            val contextStructureItemsForPersistence =
                when (contextPersistenceMode) {
                    ContextPersistenceMode.NORMAL_MERGE -> emptyList()
                    ContextPersistenceMode.RESTORE_COMPATIBILITY ->
                        bundle.projectStructureItems
                            .filterNot { item ->
                                item.contextStructureId in legacySystemConfigurationIds
                            }
                            .map { it.toEntity() }
                }

            val hasCanonicalDayThemePayload =
                bundle.themeDefinitions != null &&
                    bundle.dayThemes != null &&
                    bundle.dayThemeAssignmentDocuments != null

            // Both canonical 111 and legacy 000 merge into canonical persistence.
            // Bootstrap first so local canonical authority is complete before conflict resolution.
            canonicalDayThemeBootstrapper.ensureBootstrapped()

            Log.d(
                "BackupImport",
                "Applying Snapshot V${bundle.version} in MergeLocalDataSource: notes=${bundle.notes.size}, docs=${bundle.documents.size}, checklists=${bundle.checklists.size}, scripts=${bundle.scripts.size}",
            )
            val localPlans = dayPlanDao.getAllPlansSync().associateBy { it.id }
            val dayMerge = dayPlanDao.planDayMerge(bundle, localPlans, db.dayPlanningScopeExtensionDao())
            val incomingPlanIdRemap = dayMerge.legacyRemap
            val dayPlansToInsert = dayMerge.rows
            val remappedDayFocusItems =
                bundle.dayFocusItems.map { item ->
                    incomingPlanIdRemap[item.dayPlanId]?.let { existingPlanId ->
                        item.copy(dayPlanId = existingPlanId)
                    } ?: item
                }
            val remappedDayTasks =
                bundle.dayTasks.map { task ->
                    incomingPlanIdRemap[task.dayPlanId]?.let { existingPlanId ->
                        task.copy(dayPlanId = existingPlanId)
                    } ?: task
                }
            val validPlanIds = localPlans.keys + dayPlansToInsert.map { it.id }

            val localCanonicalThemeDefinitions =
                canonicalDayThemeDao.getAllThemeDefinitionsSync().map { it.toCanonicalSnapshot() }
            val localCanonicalDayThemes =
                canonicalDayThemeDao.getAllDayThemesSync().map { it.toCanonicalSnapshot() }
            val localCanonicalAssignmentDocuments =
                canonicalDayThemeDao.getAllAssignmentDocumentsSync().map { it.toCanonicalSnapshot() }

            if (!bundle.dayThemes.isNullOrEmpty()) {
                db.requireCompatibleInitialThemeCarries(bundle.dayThemes.orEmpty(), localCanonicalDayThemes)
            }
            val canonicalDayThemeMergePlan =
                if (hasCanonicalDayThemePayload) {
                    planCanonicalDayThemeMerge(
                        incomingThemeDefinitions = requireNotNull(bundle.themeDefinitions),
                        incomingDayThemes = requireNotNull(bundle.dayThemes),
                        incomingAssignmentDocuments = requireNotNull(bundle.dayThemeAssignmentDocuments),
                        incomingPlanIdRemap = incomingPlanIdRemap,
                        validPlanIds = validPlanIds,
                        localThemeDefinitions = localCanonicalThemeDefinitions,
                        localDayThemes = localCanonicalDayThemes,
                        localAssignmentDocuments = localCanonicalAssignmentDocuments,
                    )
                } else {
                    planLegacyDayThemeMerge(
                        incomingLegacyDocuments = bundle.dayThemeDocuments,
                        incomingPlanIdRemap = incomingPlanIdRemap,
                        validPlanIds = validPlanIds,
                        localThemeDefinitions = localCanonicalThemeDefinitions,
                        localDayThemes = localCanonicalDayThemes,
                        localAssignmentDocuments = localCanonicalAssignmentDocuments,
                    )
                }

            val dayOccurrences = db.planDayOccurrenceMerge(
                bundle = bundle,
                tasks = remappedDayTasks,
                focus = remappedDayFocusItems,
                validPlanIds = validPlanIds,
                legacyPlanRemap = incomingPlanIdRemap,
                taskDao = dayTaskDao,
                focusDao = dayFocusItemDao,
            )
            val dayTasksToInsert = dayOccurrences.tasks
            val dayFocusItemsToInsert = dayOccurrences.focus
            Log.i(
                "ForwardSync",
                "merge snapshot version=${bundle.version} incomingPlans=${bundle.dayPlans.size} " +
                    "insertPlans=${dayPlansToInsert.size} remapPlans=${incomingPlanIdRemap.size} " +
                    "incomingFocus=${bundle.dayFocusItems.size} insertFocus=${dayFocusItemsToInsert.size} " +
                    "incomingTasks=${bundle.dayTasks.size} insertTasks=${dayTasksToInsert.size}",
            )

            markSnapshotMergeStep(SnapshotMergeStep.WRITE)
            contextWorkspaceWriteThrough.mutateAndAfterWorkspaceRefresh(
                mutation = {
                contextDao.insertAll(contextSnapshotsForPersistence.map { it.toEntity() })
                goalDao.insertAll(bundle.goals.map { it.toEntity() })
                noteDocumentDao.insertAllDocuments(bundle.documents.map { it.toEntity() })
                musicNoteDao.insertAll(bundle.musicNotes.map { it.toEntity() })
                // Selective Import and Normal Merge share canonical Note identity/version policy.
                // Historical contextId is compatibility evidence, not Note admission authority.
                applyCanonicalLegacyNotes(
                    dao = legacyNoteDao,
                    incoming = bundle.notes.map { it.toEntity() },
                    restoreExact = contextPersistenceMode == ContextPersistenceMode.RESTORE_COMPATIBILITY,
                )
                checklistDao.insertChecklists(bundle.checklists.map { it.toEntity() })

                // --- Consolidate and auto-link attachments and cross-refs ---
                val finalAttachments = bundle.attachments.map { it.toEntity() }.toMutableList()
                val finalCrossRefs = emptyList<ContextAttachmentCrossRef>()

                Log.d("BackupImport", "Total attachments to insert: ${finalAttachments.size}")
                attachmentDao.insertAttachments(finalAttachments)
                Log.d("BackupImport", "Total cross-refs to insert: ${finalCrossRefs.size}")
                attachmentDao.insertContextAttachmentCrossRefs(finalCrossRefs)

                conversationFolderDao.insertAll(bundle.conversationFolders.map { it.toEntity() })
                dayPlanDao.insertPlans(dayPlansToInsert.map { it.toEntity() })

                if (canonicalDayThemeMergePlan.themeDefinitions.isNotEmpty()) {
                    canonicalDayThemeDao.upsertThemeDefinitions(
                        canonicalDayThemeMergePlan.themeDefinitions.map { it.toCanonicalEntity() },
                    )
                }
                if (canonicalDayThemeMergePlan.dayThemes.isNotEmpty()) {
                    canonicalDayThemeDao.upsertDayThemes(
                        canonicalDayThemeMergePlan.dayThemes.map { it.toCanonicalEntity() },
                    )
                }
                if (canonicalDayThemeMergePlan.assignmentDocuments.isNotEmpty()) {
                    canonicalDayThemeDao.upsertAssignmentDocuments(
                        canonicalDayThemeMergePlan.assignmentDocuments.map { it.toCanonicalEntity() },
                    )
                }

                dayFocusItemDao.applySnapshotBatches(dayFocusItemsToInsert)
                canonicalRecurringSeriesDao.insertAll(
                    planCanonicalRecurringSeriesMerge(
                        incoming = bundle.recurringSeries,
                        local = canonicalRecurringSeriesDao.getAllSync(),
                        restoreExact = contextPersistenceMode == ContextPersistenceMode.RESTORE_COMPATIBILITY,
                    ),
                )

                tacticalIterationDao.insertAll(bundle.tacticalIterations)
                missionStreamDao.insertAll(bundle.missionStreams)
                tacticalActivitySlotDao.insertAll(
                    bundle.tacticalActivitySlots.filterNot { slot ->
                        isReservedSystemContextId(slot.contextId)
                    },
                )
                arcQuestDao.insertAll(bundle.arcQuests)

                if (bundle.backlogItems.isNotEmpty() || bundle.backlogOrders.isNotEmpty()) {
                    Log.d(
                        "ForwardSync",
                        "Ignoring legacy BACKLOG transport after canonical authority cutover",
                    )
                }
                checklistDao.insertItems(bundle.checklistItems.map { it.toEntity() })
                scriptDao.insertAll(bundle.scripts.map { it.toEntity() })

                if (bundle.logs.isNotEmpty()) {
                    Log.d(
                        "ForwardSync",
                        "Ignoring ${bundle.logs.size} legacy ContextLogs after EXECUTION_LOG authority cutover",
                    )
                }

                activityRecordDao.insertAll(bundle.activityRecords.map { it.toEntity() })
                recentItemDao.insertAllSync(bundle.recentProjectEntries.map { it.toEntity() })
                linkItemDao.insertAll(bundle.linkItemEntities.map { it.toEntity() })
                dailyMetricDao.insertMetrics(bundle.dailyMetrics.map { it.toEntity() })
                chatDao.insertConversations(bundle.conversations.map { it.toEntity() })
                chatDao.insertMessages(bundle.chatMessages.map { it.toEntity() })
                reminderDao.insertAll(bundle.reminders.map { it.toEntity() })
                aiEventDao.insertAll(bundle.aiEvents.map { it.toEntity() })
                aiInsightDao.upsertAll(bundle.aiInsights.map { it.toEntity() })
                mainBeaconDao.insertGroups(bundle.mainBeaconGroups.map { it.toEntity() })
                val mainBeaconsForPersistence =
                    bundle.mainBeacons.map { it.withoutEmbeddedMainBeaconTopology() }
                mainBeaconDao.insertBeacons(mainBeaconsForPersistence.map { it.toEntity() })
                lifeManagementLevelStatusDao.upsertAll(bundle.lifeManagementLevelStatuses.map { it.toEntity() })
                lifeSystemStateDao.insertAll(bundle.lifeSystemStates.map { it.toEntity() })
                structurePresetDao.insertAll(bundle.contextRoleProfiles.map { it.toEntity() })
                structurePresetItemDao.insertAll(bundle.contextRoleProfileItems.map { it.toEntity() })
                contextStructureDao.insertAll(contextConfigurationsForPersistence)
                contextStructureDao.insertAllItems(contextStructureItemsForPersistence)
                if (bundle.contextInboxSortingRules.isNotEmpty()) {
                    Log.d(
                        "ForwardSync",
                        "Ignoring legacy INBOX_SORTING transport after canonical authority cutover",
                    )
                }
                focusContextIntervalDao.insertAll(bundle.focusContextIntervals.map { it.toEntity() })
                userStateIntervalDao.insertAll(bundle.userStateIntervals.map { it.toEntity() })
                mainBeaconDao.insertGroupMembers(bundle.mainBeaconGroupMembers.map { it.toEntity() })
                mainBeaconDao.insertAttachmentCrossRefs(bundle.mainBeaconAttachmentCrossRefs.map { it.toEntity() })
                mainBeaconDao.insertLevelStatuses(bundle.mainBeaconLevelStatuses.map { it.toEntity() })
                val canonicalOrientationBundle =
                    bundle.copy(
                        workspaces =
                            bundle.workspaces?.map {
                                it.withoutEmbeddedWorkspaceTopology()
                            },
                    )
                measureSnapshotMergeOperation(SnapshotMergeOperation.ORIENTATION_PAYLOAD) {
                    db.orientationDao().storeCanonicalPayload(
                        canonicalOrientationBundle,
                        merge = true,
                        workspaceDao = db.workspaceDao(),
                        validateEmbeddedWorkspaceTopology = false,
                    )
                }
                measureSnapshotMergeOperation(SnapshotMergeOperation.SUBJECT_CONVERSIONS) {
                    com.romankozak.forwardappmobile.data.orientation.CanonicalSubjectConversionStore(db)
                        .merge(bundle.managedSubjectConversions)
                }
                com.romankozak.forwardappmobile.data.orientation.CanonicalSemanticTagSyncStore(db)
                    .merge(bundle.managedSubjectTagRefs)

                measureSnapshotMergeOperation(SnapshotMergeOperation.PLANNING_PAYLOAD) {
                    canonicalPlanningSyncStore.mergeIncoming(
                        scopes = bundle.planningScopes,
                        commitments = bundle.planningCommitments,
                        relations = bundle.planningCommitmentRelations,
                        equivalentDayThemes = equivalentCarryThemeCommitments(bundle.dayThemes.orEmpty(), localCanonicalDayThemes),
                    )
                    canonicalDayPlanningScopeExtensionSyncStore.mergeIncoming(
                        bundle.dayPlanningScopeExtensions,
                    )
                    canonicalTacticalPlanningScopeExtensionSyncStore.mergeIncoming(
                        bundle.tacticalPlanningScopeExtensions,
                    )
                    canonicalStrategicPlanningScopeExtensionSyncStore.mergeIncoming(
                        bundle.strategicPlanningScopeExtensions,
                    )
                }
                val contextsById = contextDao.getAllRaw().associateBy { it.id }
                val workspacesById = db.workspaceDao().getAll().associateBy { it.id }

                // The wire projectId is a logical owner identity, not
                // permission to recreate Context-backed DayTask ownership.
                // Validate against the effective canonical Workspace state.
                // Rejection rolls back the enclosing Workspace mutation.
                dayTasksToInsert.forEach { snapshot ->
                    snapshot.projectId?.let { ownerId ->
                        requireDayTaskWorkspaceOwner(
                            ownerId = ownerId,
                            context = contextsById[ownerId],
                            workspace = workspacesById[ownerId],
                        )
                    }
                }

                measureSnapshotMergeOperation(SnapshotMergeOperation.DAY_TASKS) {
                    dayTaskDao.applySnapshotBatches(dayTasksToInsert)
                }

                // TacticalMission's wire projectId is an ingress identity,
                // never authority to persist a Context-backed project owner.
                //
                // Normal Merge fails closed on invalid ownership. Full Restore
                // must normalize unsupported historical owners before using
                // this same validated writer. The enclosing mutation provides
                // atomic rollback for both boundaries.
                val missions =
                    bundle.tacticalMissions.map { snapshot ->
                        snapshot.projectId?.let { ownerId ->
                            requireDayTaskWorkspaceOwner(
                                ownerId = ownerId,
                                context = contextsById[ownerId],
                                workspace = workspacesById[ownerId],
                            )
                        }
                        snapshot.toEntity()
                    }
                if (missions.isNotEmpty()) {
                    tacticalMissionDao.insertMissions(missions)
                    Log.d(
                        "MergeImport",
                        "Tactical Missions: ${missions.size} records processed during Import.",
                    )
                }
                tacticalMissionDao.insertMissionAttachments(
                    bundle.tacticalMissionAttachments.map { it.toEntity() },
                )

                // Canonical merge and historical restore both transport
                // the logical mainBeaconContextCrossRefs property.
                // Physical persistence is Workspace-only and validated.
                // The enclosing merge transaction owns rollback.
                mainBeaconDao.insertContextCrossRefs(
                    bundle.mainBeaconContextCrossRefs.map { it.toEntity() },
                )
                // Legacy Beacon rows have no tombstone of their own. Once the
                // canonical freshness merge is complete, retire imported
                // compatibility rows for deleted canonical targets, including
                // their parent links, memberships and operational cross-refs.
                // This runs inside the same merge transaction, before the
                // post-merge orientation bootstrap reads legacy rows.
                val orientationDao = db.orientationDao()
                val subjectsById = orientationDao.getAllManagedSubjects().associateBy { it.id }
                val retiredMappings = orientationDao.getAllLegacyMappings()
                    .asSequence()
                    .filter { mapping ->
                        mapping.isDeleted || subjectsById[mapping.subjectId]?.isDeleted == true
                    }
                    .toList()
                retiredMappings
                    .filter { it.sourceType == LegacyOrientationSourceType.MAIN_BEACON.name }
                    .map { it.sourceId }
                    .distinct()
                    .forEach { retiredId -> mainBeaconDao.deleteBeacon(retiredId) }
                retiredMappings
                    .filter { it.sourceType == LegacyOrientationSourceType.MAIN_BEACON_GROUP.name }
                    .map { it.sourceId }
                    .distinct()
                    .forEach { retiredId -> mainBeaconDao.deleteGroup(retiredId) }
                db.mergeWorkspacePresentationPreferences(bundle.workspacePresentationPreferences)
                canonicalWorkspaceTagTransportStore.mergeIncoming(bundle.workspaceTagRefs)
                bundle.toCanonicalWorkspaceProblemSyncPayloadOrNull()?.let {
                    canonicalWorkspaceProblemSyncStore.mergeIncoming(it)
                }
                canonicalWorkspaceDirectionEntrySyncStore.mergeIncoming(bundle.workspaceDirectionEntries)
                canonicalExecutionLogSyncStore.mergeIncoming(bundle.canonicalExecutionLogs)
                canonicalWorkspaceInboxSyncStore.mergeIncoming(bundle.workspaceInboxRecords)
                canonicalWorkspaceConnectionSyncStore.mergeIncoming(bundle.workspaceConnections)
                measureSnapshotMergeOperation(SnapshotMergeOperation.WORKSPACE_BACKLOG) {
                    canonicalWorkspaceBacklogSyncStore.mergeIncoming(bundle.workspaceBacklogEntries)
                }
                requireCanonicalNotePlacementClosure(db)
                measureSnapshotMergeOperation(SnapshotMergeOperation.HIERARCHY_ADMISSION) {
                    admitCanonicalHierarchyStreams(db, bundle, selectiveHierarchyDelta)
                }
                },
                afterRefresh = {
                    // Exact reserved System Contexts are never projected as
                    // CONTEXT_BACKED. Materialize canonical owners before
                    // SystemApp validation and explicit old-backup capability
                    // ingress consume the imported payload.
                    systemWorkspaceMaterializer.materializeAll(
                        seedMissingFactoryCapabilities = false,
                        legacyContextEvidence = contextIngress.systemEvidence,
                    )
                    insertWorkspaceOwnedSystemAppsForMerge(bundle)
                    if (bundle.hasCanonicalOrientationPayload()) {
                        // Establish mappings before checking the merged scoring graph.
                        // Both steps belong to the enclosing Room transaction.
                        canonicalOrientationBootstrapper.ensureBootstrapped()
                        measureSnapshotMergeOperation(SnapshotMergeOperation.SCORING_ADMISSION) {
                            canonicalScoringAuthorityActivator.admitMergedState()
                        }
                    }
                },
            )
            markSnapshotMergeStep(SnapshotMergeStep.PROJECT_AND_VALIDATE)
            measureSnapshotMergeOperation(SnapshotMergeOperation.SYSTEM_TAG_PROJECTION) {
                if (bundle.workspaceTagRefs != null) {
                    systemWorkspaceTagSeed.markImportedCanonicalCollections(
                        workspaceIds =
                            bundle.workspaces.orEmpty().map { it.id } +
                                bundle.workspaceTagRefs.orEmpty().map { it.workspaceId },
                    )
                } else {
                    systemWorkspaceTagSeed.ingestLegacySystemTagProjection(
                        legacyTagsByWorkspaceId =
                            bundle.contexts.associate { context ->
                                context.id to context.tags.orEmpty()
                            },
                    )
                }
            }
            if (bundle.workspaceCapabilityInstances == null) {
                // Explicit import-only compatibility boundary. Normal bootstrap
                // intentionally ignores promoted-System legacy capability drift.
                measureSnapshotMergeOperation(SnapshotMergeOperation.LEGACY_CAPABILITY_PROJECTION) {
                    contextWorkspaceWriteThrough.ingestLegacySystemCapabilityProjection(
                        legacyContextEvidence = contextIngress.systemEvidence,
                        legacyConfigurationEvidence = legacySystemConfigurationEvidence,
                    )
                }
            }
            // InboxRecordLink is a local materialized cache only.
            // Rebuild Goal/Inbox hashtag associations from effective ordinary-Context + canonical-System tag ownership.
            measureSnapshotMergeOperation(SnapshotMergeOperation.TAG_ASSOCIATION_REPAIR) {
                tagAssociationHandler.repairAllAssociations()
            }
            // A pre-canonical backup carries Main Beacon group membership only
            // in the legacy full-set collection. If the destination has already
            // CUT_OVER, ordinary bootstrap intentionally ignores legacy drift.
            // During this explicit legacy import, however, those rows are the
            // migration input and must be materialized into canonical PART_OF
            // relations before compatibility projection runs.
            if (!bundle.hasCanonicalOrientationPayload()) {
                measureSnapshotMergeOperation(SnapshotMergeOperation.LEGACY_ORIENTATION_BOOTSTRAP) {
                    canonicalOrientationBootstrapper.ensureBootstrapped(
                        ingestLegacyMainBeaconMemberships = true,
                    )
                }
            }
            measureSnapshotMergeOperation(SnapshotMergeOperation.SCORING_ACTIVATION) {
                canonicalScoringAuthorityActivator.ensureActivated()
            }
            projectMergedPlanning(
                bundle.planningFormatVersion,
                dayPlanningAuthorityActivator,
                tacticalPlanningAuthorityActivator,
                strategicPlanningAuthorityActivator,
                strategicPlanningAdapter,
            )

            measureSnapshotMergeOperation(SnapshotMergeOperation.PLANNING_REFERENCE_MERGE) {
                com.romankozak.forwardappmobile.data.planning.CanonicalPlanningReferenceSyncStore(db)
                    .merge(bundle.planningReferences)
            }
            measureSnapshotMergeOperation(SnapshotMergeOperation.CONVERSION_CLOSURE) {
                com.romankozak.forwardappmobile.data.orientation.CanonicalSubjectConversionStore(db).validateCurrentClosure()
            }

            bundle.dayManagementRuntimeState?.let { runtimeState ->
                Log.i(
                    "ForwardSync",
                    "merge runtime import phase=${runtimeState.currentPhase} sleepAt=${runtimeState.sleepAt} " +
                        "wokeAt=${runtimeState.wokeAt} updatedAt=${runtimeState.updatedAt}",
                )
                measureSnapshotMergeOperation(SnapshotMergeOperation.DAY_RUNTIME_MERGE) {
                    dayManagementRuntimeRepository.mergeSnapshot(runtimeState)
                }
            }
            markSnapshotMergeStep(SnapshotMergeStep.RECONCILE)
            if (contextPersistenceMode == ContextPersistenceMode.NORMAL_MERGE) {
                db.reconcileMergedRealizations(bundle, dayTasksToInsert.map { it.dayPlanId } + dayFocusItemsToInsert.map { it.dayPlanId } +
                    canonicalDayThemeMergePlan.dayThemes.map { it.dayPlanId } + canonicalDayThemeMergePlan.assignmentDocuments.map { it.dayPlanId })
            }
            // A successful import must leave reserved System ownership in its
            // canonical postcondition. Legacy Context rows from old payloads
            // are bounded ingress evidence, never the returned runtime owner.
            databaseInitializer.ensureCanonicalSystemWorkspaceOwnership()
            com.romankozak.forwardappmobile.data.planning.CanonicalPlanningCommitmentRelationSyncStore(db).requireCurrentValid()
        }

        private suspend fun insertWorkspaceOwnedSystemAppsForMerge(bundle: SnapshotBundle) {
            val validWorkspaceIds =
                db.workspaceDao().getAll().asSequence().filterNot { it.isDeleted }.mapTo(hashSetOf()) { it.id }
            val validDocumentIds = bundle.documents.mapTo(hashSetOf()) { it.id }
            val systemAppsToInsert =
                bundle.systemApps.mapNotNull { app ->
                    app.toWorkspaceOwnedEntityOrNull(
                        liveWorkspaceIds = validWorkspaceIds,
                        validDocumentIds = validDocumentIds,
                        allowLegacyContextOwner = false,
                    ) ?: run {
                        Log.w(
                            "ForwardSync",
                            "Skipping SystemApp ${app.id}: missing canonical live Workspace owner",
                        )
                        null
                    }
                }
            systemAppDao.insertAll(systemAppsToInsert)
        }
    }
