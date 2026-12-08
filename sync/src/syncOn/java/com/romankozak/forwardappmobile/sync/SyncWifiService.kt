package com.romankozak.forwardappmobile.sync

import java.io.File
import android.util.Log
import androidx.core.net.toUri
import com.romankozak.forwardappmobile.core.data.models.sync.LocalSyncSelection
import com.romankozak.forwardappmobile.core.data.models.sync.FullAppBackup
import com.romankozak.forwardappmobile.core.data.models.sync.SettingsContent
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.CURRENT_HIERARCHY_FORMAT_VERSION
import com.romankozak.forwardappmobile.core.data.models.sync.withoutEmbeddedWorkspaceTopology
import com.romankozak.forwardappmobile.core.data.models.sync.withoutEmbeddedMainBeaconTopology
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceTagRefEntity
import com.romankozak.forwardappmobile.core.data.models.sync.requireValidCanonicalDayThemePayload
import com.romankozak.forwardappmobile.core.data.models.sync.requireValidCanonicalOrientationPayload
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.CanonicalRecurringSeriesSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.context.CanonicalExecutionLogSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.HierarchyPlacementGroupScopeSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.HierarchyPlacementGroupScopeSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.HierarchyPlacementLinkedAppearanceSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.HierarchyPlacementLinkedAppearanceSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.HierarchyPlacementSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.HierarchyPlacementSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.BigPicturePresentationSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.BigPicturePresentationAck
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.BigPictureRecordVersion
import com.romankozak.forwardappmobile.sync.datasource.CanonicalDayThemeSyncAck
import com.romankozak.forwardappmobile.sync.datasource.CanonicalDayThemeSyncPayload
import com.romankozak.forwardappmobile.sync.datasource.CanonicalDayThemeSyncVersion
import com.romankozak.forwardappmobile.sync.datasource.CanonicalExecutionLogSyncVersion
import com.romankozak.forwardappmobile.sync.datasource.CanonicalRecurringSeriesSyncVersion
import com.romankozak.forwardappmobile.sync.datasource.CanonicalOrientationSyncAck
import com.romankozak.forwardappmobile.sync.datasource.CanonicalOrientationSyncPayload
import com.romankozak.forwardappmobile.sync.datasource.CanonicalOrientationSyncVersion
import com.romankozak.forwardappmobile.sync.datasource.CanonicalPlanningSyncAck
import com.romankozak.forwardappmobile.sync.datasource.CanonicalPlanningSyncPayload
import com.romankozak.forwardappmobile.sync.datasource.CanonicalWorkspaceTagRefSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceDirectionEntrySnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceBacklogEntrySnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceBacklogEntrySyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceConnectionSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceConnectionSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceDirectionEntrySyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceProblemAttachmentRefSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceProblemSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceProblemWorkspaceRefSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceInboxRecordSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceInboxRecordSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSyncVersion
import com.romankozak.forwardappmobile.sync.datasource.CanonicalWorkspaceProblemSyncAck
import com.romankozak.forwardappmobile.sync.datasource.CanonicalWorkspaceProblemSyncPayload
import com.romankozak.forwardappmobile.sync.datasource.FullBackupLocalDataSource
import com.romankozak.forwardappmobile.sync.datasource.SyncLocalDataSource
import com.romankozak.forwardappmobile.sync.datasource.SyncSettingsSource
import com.romankozak.forwardappmobile.shared.contracts.sync.WIFI_PEER_KEY_HEADER
import com.romankozak.forwardappmobile.core.data.models.sync.CURRENT_PLANNING_FORMAT_VERSION
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.planning.PlanningCommitmentSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.planning.PlanningScopeSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.planning.DayPlanningScopeExtensionSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.planning.TacticalPlanningScopeExtensionSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.planning.StrategicPlanningScopeExtensionSyncVersion
import io.ktor.client.call.*
import io.ktor.client.plugins.timeout
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

internal data class CanonicalWifiPushPlan(
    val snapshotDelta: SnapshotBundle,
    val planningAck: CanonicalPlanningSyncAck,
    val recurringSeriesAck: List<CanonicalRecurringSeriesSyncVersion>,
    val dayThemesAck: CanonicalDayThemeSyncAck,
    val orientationsAck: CanonicalOrientationSyncAck,
    val executionLogsAck: List<CanonicalExecutionLogSyncVersion>,
    val directionEntriesAck: List<WorkspaceDirectionEntrySyncVersion>,
    val hierarchyPlacementsAck: List<HierarchyPlacementSyncVersion>,
    val hierarchyPlacementGroupScopesAck: List<HierarchyPlacementGroupScopeSyncVersion>,
    val hierarchyPlacementLinkedAppearancesAck: List<HierarchyPlacementLinkedAppearanceSyncVersion>,
    val bigPicturePresentationAck: BigPicturePresentationAck,
    val groupScopeCoverageAck: List<com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.GroupScopeCoverageVersion>,
    val workspaceConnectionsAck: List<WorkspaceConnectionSyncVersion>,
    val workspaceBacklogAck: List<WorkspaceBacklogEntrySyncVersion>,
    val workspaceProblemsAck: CanonicalWorkspaceProblemSyncAck,
    val workspaceInboxAck: List<WorkspaceInboxRecordSyncVersion>,
    val workspacePresentationPreferencesAck: List<WorkspacePresentationPreferencesSyncVersion>,
)

internal fun BigPicturePresentationSnapshot.hasChanges(): Boolean =
    containers.isNotEmpty() || memberships.isNotEmpty()

private fun BigPicturePresentationSnapshot.toVersionAck() =
    BigPicturePresentationAck(
        containers = containers.map { BigPictureRecordVersion(it.id, it.version) },
        memberships = memberships.map {
            BigPictureRecordVersion(it.placementId, it.version)
        },
    )

internal fun CanonicalPlanningSyncPayload.hasChanges(): Boolean =
    relations.isNotEmpty() || references.isNotEmpty() || scopes.isNotEmpty() || commitments.isNotEmpty() || dayScopeExtensions.isNotEmpty() ||
        tacticalScopeExtensions.isNotEmpty() || strategicScopeExtensions.isNotEmpty()

private fun CanonicalPlanningSyncPayload.toAck() =
    CanonicalPlanningSyncAck(
        relations = relations.map { com.romankozak.forwardappmobile.core.data.models.sync.snapshots.planning.PlanningCommitmentRelationSyncVersion(it.id, it.version) },
        references = references.map { com.romankozak.forwardappmobile.core.data.models.sync.snapshots.planning.PlanningReferenceSyncVersion(it.id, it.version) },
        scopes = scopes.map { PlanningScopeSyncVersion(it.id, it.version) },
        commitments = commitments.map { PlanningCommitmentSyncVersion(it.id, it.version) },
        dayScopeExtensions =
            dayScopeExtensions.map {
                DayPlanningScopeExtensionSyncVersion(it.scopeId, it.version)
            },
        tacticalScopeExtensions =
            tacticalScopeExtensions.map {
                TacticalPlanningScopeExtensionSyncVersion(it.scopeId, it.version)
            },
        strategicScopeExtensions =
            strategicScopeExtensions.map {
                StrategicPlanningScopeExtensionSyncVersion(it.scopeId, it.version)
            },
    )

internal fun CanonicalDayThemeSyncPayload.hasChanges(): Boolean =
    themeDefinitions.isNotEmpty() || dayThemes.isNotEmpty() || assignmentDocuments.isNotEmpty()

internal fun CanonicalWorkspaceProblemSyncPayload.hasChanges(): Boolean =
    problems.isNotEmpty() || workspaceRefs.isNotEmpty() || attachmentRefs.isNotEmpty()

private fun CanonicalWorkspaceProblemSyncPayload.toAck() =
    CanonicalWorkspaceProblemSyncAck(
        problems = problems.map { WorkspaceProblemSyncVersion(it.id, it.version) },
        workspaceRefs =
            workspaceRefs.map { WorkspaceProblemWorkspaceRefSyncVersion(it.id, it.version) },
        attachmentRefs =
            attachmentRefs.map { WorkspaceProblemAttachmentRefSyncVersion(it.id, it.version) },
    )

internal fun CanonicalOrientationSyncPayload.hasChanges(): Boolean =
    subjectConversions.isNotEmpty() ||
    managedSubjects.isNotEmpty() ||
        orientations.isNotEmpty() ||
        aspects.isNotEmpty() ||
        assessments.isNotEmpty() ||
        assessmentRevisions.isNotEmpty() ||
        scoringOverrides.isNotEmpty() ||
        legacyMappings.isNotEmpty() ||
        relations.isNotEmpty() ||
        aspectRefs.isNotEmpty() ||
        semanticTagRefs.isNotEmpty() ||
        workspaces.isNotEmpty() ||
        workspaceBindings.isNotEmpty() ||
        workspaceCapabilities.isNotEmpty() ||
        workspaceTagRefs.isNotEmpty() ||
        savedViews.isNotEmpty()

private fun CanonicalOrientationSyncPayload.toAck() =
    CanonicalOrientationSyncAck(
        subjectConversions = subjectConversions.map { CanonicalOrientationSyncVersion(it.id, it.version) },
        managedSubjects = managedSubjects.map { CanonicalOrientationSyncVersion(it.id, it.version) },
        assessments = assessments.map { CanonicalOrientationSyncVersion(it.orientationId, it.version) },
        assessmentRevisions = assessmentRevisions.map { CanonicalOrientationSyncVersion(it.id, it.version) },
        scoringOverrides = scoringOverrides.map { CanonicalOrientationSyncVersion(it.orientationId, it.version) },
        legacyMappings = legacyMappings.map { CanonicalOrientationSyncVersion(it.id, it.version) },
        relations = relations.map { CanonicalOrientationSyncVersion(it.id, it.version) },
        aspectRefs = aspectRefs.map { CanonicalOrientationSyncVersion(it.id, it.version) },
        semanticTagRefs = semanticTagRefs.map { CanonicalOrientationSyncVersion(it.id, it.version) },
        workspaces = workspaces.map { CanonicalOrientationSyncVersion(it.id, it.version) },
        workspaceBindings = workspaceBindings.map { CanonicalOrientationSyncVersion(it.id, it.version) },
        workspaceCapabilities = workspaceCapabilities.map { CanonicalOrientationSyncVersion(it.id, it.version) },
        workspaceTagRefs =
            workspaceTagRefs.map {
                CanonicalWorkspaceTagRefSyncVersion(
                    workspaceId = it.workspaceId,
                    normalizedTag = it.normalizedTag,
                    version = it.version,
                )
            },
        savedViews = savedViews.map { CanonicalOrientationSyncVersion(it.id, it.version) },
    )

internal fun shouldPushCanonicalWifi(
    databaseIsEmpty: Boolean,
    dirtyCanonicalSeries: List<CanonicalRecurringSeriesSnapshot>,
    dirtyCanonicalPlanning: CanonicalPlanningSyncPayload = CanonicalPlanningSyncPayload(),
    dirtyCanonicalDayThemes: CanonicalDayThemeSyncPayload = CanonicalDayThemeSyncPayload(),
    dirtyCanonicalOrientations: CanonicalOrientationSyncPayload = CanonicalOrientationSyncPayload(),
    dirtyCanonicalExecutionLogs: List<CanonicalExecutionLogSnapshot> = emptyList(),
    dirtyCanonicalDirectionEntries: List<WorkspaceDirectionEntrySnapshot> = emptyList(),
    dirtyCanonicalHierarchyPlacements: List<HierarchyPlacementSnapshot> = emptyList(),
    dirtyCanonicalHierarchyPlacementGroupScopes: List<HierarchyPlacementGroupScopeSnapshot> = emptyList(),
    dirtyCanonicalHierarchyPlacementLinkedAppearances: List<HierarchyPlacementLinkedAppearanceSnapshot> = emptyList(),
    dirtyBigPicturePresentation: BigPicturePresentationSnapshot = BigPicturePresentationSnapshot(),
    dirtyGroupScopeCoverage: com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.GroupScopeCoverageSnapshot = com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.GroupScopeCoverageSnapshot(),
    dirtyCanonicalWorkspaceConnections: List<WorkspaceConnectionSnapshot> = emptyList(),
    dirtyCanonicalWorkspaceBacklog: List<WorkspaceBacklogEntrySnapshot> = emptyList(),
    dirtyCanonicalWorkspaceProblems: CanonicalWorkspaceProblemSyncPayload =
        CanonicalWorkspaceProblemSyncPayload(),
    dirtyCanonicalWorkspaceInbox: List<WorkspaceInboxRecordSnapshot> = emptyList(),
    dirtyCanonicalWorkspacePresentationPreferences: List<WorkspacePresentationPreferencesSnapshot> = emptyList(),
): Boolean =
    !databaseIsEmpty ||
        dirtyCanonicalSeries.isNotEmpty() ||
        dirtyCanonicalPlanning.hasChanges() ||
        dirtyCanonicalDayThemes.hasChanges() ||
        dirtyCanonicalOrientations.hasChanges() ||
        dirtyCanonicalExecutionLogs.isNotEmpty() ||
        dirtyCanonicalDirectionEntries.isNotEmpty() ||
        dirtyCanonicalHierarchyPlacements.isNotEmpty() ||
        dirtyCanonicalHierarchyPlacementGroupScopes.isNotEmpty() ||
        dirtyCanonicalHierarchyPlacementLinkedAppearances.isNotEmpty() ||
        dirtyBigPicturePresentation.hasChanges() ||
        dirtyGroupScopeCoverage.records.isNotEmpty() ||
        dirtyCanonicalWorkspaceConnections.isNotEmpty() ||
        dirtyCanonicalWorkspaceBacklog.isNotEmpty() ||
        dirtyCanonicalWorkspaceProblems.hasChanges() ||
        dirtyCanonicalWorkspaceInbox.isNotEmpty() ||
        dirtyCanonicalWorkspacePresentationPreferences.isNotEmpty()

internal fun buildCanonicalWifiPushPlan(
    selection: LocalSyncSelection,
    fullSnapshot: SnapshotBundle,
    dirtyCanonicalSeries: List<CanonicalRecurringSeriesSnapshot>,
    dirtyCanonicalPlanning: CanonicalPlanningSyncPayload = CanonicalPlanningSyncPayload(),
    dirtyCanonicalDayThemes: CanonicalDayThemeSyncPayload = CanonicalDayThemeSyncPayload(),
    dirtyCanonicalOrientations: CanonicalOrientationSyncPayload = CanonicalOrientationSyncPayload(),
    dirtyCanonicalExecutionLogs: List<CanonicalExecutionLogSnapshot> = emptyList(),
    dirtyCanonicalDirectionEntries: List<WorkspaceDirectionEntrySnapshot> = emptyList(),
    dirtyCanonicalHierarchyPlacements: List<HierarchyPlacementSnapshot> = emptyList(),
    dirtyCanonicalHierarchyPlacementGroupScopes: List<HierarchyPlacementGroupScopeSnapshot> = emptyList(),
    dirtyCanonicalHierarchyPlacementLinkedAppearances: List<HierarchyPlacementLinkedAppearanceSnapshot> = emptyList(),
    dirtyBigPicturePresentation: BigPicturePresentationSnapshot = BigPicturePresentationSnapshot(),
    dirtyGroupScopeCoverage: com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.GroupScopeCoverageSnapshot = com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.GroupScopeCoverageSnapshot(),
    dirtyCanonicalWorkspaceConnections: List<WorkspaceConnectionSnapshot> = emptyList(),
    dirtyCanonicalWorkspaceBacklog: List<WorkspaceBacklogEntrySnapshot> = emptyList(),
    dirtyCanonicalWorkspaceProblems: CanonicalWorkspaceProblemSyncPayload =
        CanonicalWorkspaceProblemSyncPayload(),
    dirtyCanonicalWorkspaceInbox: List<WorkspaceInboxRecordSnapshot> = emptyList(),
    dirtyCanonicalWorkspacePresentationPreferences: List<WorkspacePresentationPreferencesSnapshot> = emptyList(),
): CanonicalWifiPushPlan =
    CanonicalWifiPushPlan(
        snapshotDelta =
            buildCanonicalSnapshotDelta(
                baseDelta = buildSnapshotSelectionDelta(selection, fullSnapshot),
                fullSnapshot = fullSnapshot,
                explicitCanonicalSeriesIds =
                    dirtyCanonicalSeries.mapTo(hashSetOf()) { it.id },
                explicitCanonicalPlanning = dirtyCanonicalPlanning,
                explicitCanonicalDayThemes = dirtyCanonicalDayThemes,
                explicitCanonicalOrientations = dirtyCanonicalOrientations,
                explicitCanonicalExecutionLogs = dirtyCanonicalExecutionLogs,
                explicitCanonicalDirectionEntries = dirtyCanonicalDirectionEntries,
                explicitCanonicalHierarchyPlacements = dirtyCanonicalHierarchyPlacements,
                explicitCanonicalHierarchyPlacementGroupScopes =
                    dirtyCanonicalHierarchyPlacementGroupScopes,
                explicitCanonicalHierarchyPlacementLinkedAppearances =
                    dirtyCanonicalHierarchyPlacementLinkedAppearances,
                explicitBigPicturePresentation = dirtyBigPicturePresentation,
                explicitGroupScopeCoverage = dirtyGroupScopeCoverage,
                explicitCanonicalWorkspaceConnections = dirtyCanonicalWorkspaceConnections,
                explicitCanonicalWorkspaceBacklog = dirtyCanonicalWorkspaceBacklog,
                explicitCanonicalWorkspaceProblems = dirtyCanonicalWorkspaceProblems,
                explicitCanonicalWorkspaceInbox = dirtyCanonicalWorkspaceInbox,
                explicitCanonicalWorkspacePresentationPreferences =
                    dirtyCanonicalWorkspacePresentationPreferences,
            ),
        planningAck = dirtyCanonicalPlanning.toAck(),
        recurringSeriesAck =
            dirtyCanonicalSeries.map { series ->
                CanonicalRecurringSeriesSyncVersion(
                    id = series.id,
                    version = series.version,
                )
            },
        dayThemesAck =
            CanonicalDayThemeSyncAck(
                themeDefinitions =
                    dirtyCanonicalDayThemes.themeDefinitions.map { item ->
                        CanonicalDayThemeSyncVersion(item.id, item.version)
                    },
                dayThemes =
                    dirtyCanonicalDayThemes.dayThemes.map { item ->
                        CanonicalDayThemeSyncVersion(item.id, item.version)
                    },
                assignmentDocuments =
                    dirtyCanonicalDayThemes.assignmentDocuments.map { item ->
                        CanonicalDayThemeSyncVersion(item.dayPlanId, item.version)
                    },
            ),
        orientationsAck = dirtyCanonicalOrientations.toAck(),
        executionLogsAck =
            dirtyCanonicalExecutionLogs.map { log ->
                CanonicalExecutionLogSyncVersion(log.id, log.version)
            },
        directionEntriesAck =
            dirtyCanonicalDirectionEntries.map { entry ->
                WorkspaceDirectionEntrySyncVersion(entry.id, entry.version)
            },
        hierarchyPlacementsAck =
            dirtyCanonicalHierarchyPlacements.map { placement ->
                HierarchyPlacementSyncVersion(placement.id, placement.version)
            },
        hierarchyPlacementGroupScopesAck =
            dirtyCanonicalHierarchyPlacementGroupScopes.map { scope ->
                HierarchyPlacementGroupScopeSyncVersion(
                    placementId = scope.placementId,
                    version = scope.version,
                )
            },
        hierarchyPlacementLinkedAppearancesAck =
            dirtyCanonicalHierarchyPlacementLinkedAppearances.map { linked ->
                HierarchyPlacementLinkedAppearanceSyncVersion(
                    placementId = linked.placementId,
                    version = linked.version,
                )
            },
        bigPicturePresentationAck = dirtyBigPicturePresentation.toVersionAck(),
        groupScopeCoverageAck = dirtyGroupScopeCoverage.records.map {
            com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.GroupScopeCoverageVersion(it.placementId, it.version)
        },
        workspaceConnectionsAck =
            dirtyCanonicalWorkspaceConnections.map { connection ->
                WorkspaceConnectionSyncVersion(connection.id, connection.version)
            },
        workspaceBacklogAck =
            dirtyCanonicalWorkspaceBacklog.map { entry ->
                WorkspaceBacklogEntrySyncVersion(entry.id, entry.version)
            },
        workspaceProblemsAck = dirtyCanonicalWorkspaceProblems.toAck(),
        workspaceInboxAck =
            dirtyCanonicalWorkspaceInbox.map { WorkspaceInboxRecordSyncVersion(it.id, it.version) },
        workspacePresentationPreferencesAck =
            dirtyCanonicalWorkspacePresentationPreferences.map {
                WorkspacePresentationPreferencesSyncVersion(
                    workspaceId = it.workspaceId,
                    version = it.version,
                )
            },
    )


private fun buildSnapshotSelectionDelta(
    selection: LocalSyncSelection,
    full: SnapshotBundle,
): SnapshotBundle {
    fun ids(items: List<com.romankozak.forwardappmobile.core.data.models.sync.LocalSyncVersion>) =
        items.mapTo(hashSetOf()) { it.id }

    val goals = ids(selection.goals)
    val notes = ids(selection.notes)
    val documents = ids(selection.documents)
    val musicNotes = ids(selection.musicNotes)
    val checklists = ids(selection.checklists)
    val checklistItems = ids(selection.checklistItems)
    val activity = ids(selection.activityRecords)
    val links = ids(selection.linkItemEntities)
    val logs = ids(selection.logs)
    val scripts = ids(selection.scripts)
    val attachments = ids(selection.attachments)
    val plans = ids(selection.dayPlans)
    val focus = ids(selection.dayFocusItems)
    val tasks = ids(selection.dayTasks)
    val missions = ids(selection.tacticalMissions)
    val iterations = ids(selection.tacticalIterations)
    val streams = ids(selection.missionStreams)
    val slots = ids(selection.tacticalActivitySlots)
    val quests = ids(selection.arcQuests)

    return full.copy(
        // Context persistence is no longer part of current Wi-Fi outbound authority.
        contexts = emptyList(),
        goals = full.goals.filter { it.id in goals },
        backlogItems = emptyList(),
        backlogOrders = emptyList(),
        notes = full.notes.filter { it.id in notes },
        documents = full.documents.filter { it.id in documents },
        musicNotes = full.musicNotes.filter { it.id in musicNotes },
        checklists = full.checklists.filter { it.id in checklists },
        checklistItems = full.checklistItems.filter { it.id in checklistItems },
        activityRecords = full.activityRecords.filter { it.id in activity },
        linkItemEntities = full.linkItemEntities.filter { it.id in links },
        inbox = emptyList(),
        logs = full.logs.filter { it.id in logs },
        scripts = full.scripts.filter { it.id in scripts },
        attachments = full.attachments.filter { it.id in attachments },
        dayPlans = full.dayPlans.filter { it.id in plans },
        dayFocusItems = full.dayFocusItems.filter { it.id in focus },
        dayTasks = full.dayTasks.filter { it.id in tasks },
        tacticalMissions = full.tacticalMissions.filter { it.id.toString() in missions },
        tacticalIterations = full.tacticalIterations.filter { it.id in iterations },
        missionStreams = full.missionStreams.filter { it.id in streams },
        tacticalActivitySlots = full.tacticalActivitySlots.filter { it.id in slots },
        arcQuests = full.arcQuests.filter { it.id in quests },

        // Canonical streams are injected below by buildCanonicalSnapshotDelta().
        canonicalExecutionLogs = null,
        workspaceDirectionEntries = null,
        hierarchyPlacements = null,
        hierarchyPlacementGroupScopes = null,
        groupScopeCoverage = null,
        hierarchyPlacementLinkedAppearances = null,
        bigPicturePresentation = null,
        workspaceConnections = null,
        workspaceBacklogEntries = null,
        workspaceProblems = null,
        workspaceProblemWorkspaceRefs = null,
        workspaceProblemAttachmentRefs = null,
        workspaceInboxRecords = null,
        themeDefinitions = null,
        dayThemes = null,
        dayThemeAssignmentDocuments = null,
        managedSubjects = null,
        orientations = null,
        aspects = null,
        orientationAssessments = null,
        orientationAssessmentRevisions = null,
        legacySubjectMappings = null,
        orientationRelations = null,
        aspectOrientationRefs = null,
        managedSubjectTagRefs = null,
        managedSubjectConversions = null,
        workspaces = null,
        workspaceBindings = null,
        workspaceCapabilityInstances = null,
        workspacePresentationPreferences = null,
        savedOrientationViews = null,
        recurringSeries = emptyList(),
        recurringTasks = emptyList(),
        dayThemeDocuments = emptyList(),

        // The legacy local delta did not represent this collection.
        lifeManagementLevelStatuses = emptyList(),
    )
}

internal fun buildCanonicalSnapshotDelta(
    baseDelta: SnapshotBundle,
    fullSnapshot: SnapshotBundle,
    explicitCanonicalSeriesIds: Set<String> = emptySet(),
    explicitCanonicalPlanning: CanonicalPlanningSyncPayload = CanonicalPlanningSyncPayload(),
    explicitCanonicalDayThemes: CanonicalDayThemeSyncPayload = CanonicalDayThemeSyncPayload(),
    explicitCanonicalOrientations: CanonicalOrientationSyncPayload = CanonicalOrientationSyncPayload(),
    explicitCanonicalExecutionLogs: List<CanonicalExecutionLogSnapshot> = emptyList(),
    explicitCanonicalDirectionEntries: List<WorkspaceDirectionEntrySnapshot> = emptyList(),
    explicitCanonicalHierarchyPlacements: List<HierarchyPlacementSnapshot> = emptyList(),
    explicitCanonicalHierarchyPlacementGroupScopes: List<HierarchyPlacementGroupScopeSnapshot> = emptyList(),
    explicitCanonicalHierarchyPlacementLinkedAppearances: List<HierarchyPlacementLinkedAppearanceSnapshot> = emptyList(),
    explicitBigPicturePresentation: BigPicturePresentationSnapshot = BigPicturePresentationSnapshot(),
    explicitGroupScopeCoverage: com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.GroupScopeCoverageSnapshot = com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.GroupScopeCoverageSnapshot(),
    explicitCanonicalWorkspaceConnections: List<WorkspaceConnectionSnapshot> = emptyList(),
    explicitCanonicalWorkspaceBacklog: List<WorkspaceBacklogEntrySnapshot> = emptyList(),
    explicitCanonicalWorkspaceProblems: CanonicalWorkspaceProblemSyncPayload =
        CanonicalWorkspaceProblemSyncPayload(),
    explicitCanonicalWorkspaceInbox: List<WorkspaceInboxRecordSnapshot> = emptyList(),
    explicitCanonicalWorkspacePresentationPreferences: List<WorkspacePresentationPreferencesSnapshot> = emptyList(),
    explicitCanonicalWorkspaceTags: List<WorkspaceTagRefEntity> = emptyList(),
): SnapshotBundle {
    if (explicitCanonicalPlanning.relations.isNotEmpty()) {
        return planningCompositionTransportClosure(fullSnapshot, explicitCanonicalPlanning)
    }
    if (explicitCanonicalPlanning.references.isNotEmpty()) {
        return planningReferenceTransportClosure(fullSnapshot, explicitCanonicalPlanning.references)
    }
    val dayPlanIds = baseDelta.dayPlans.mapTo(hashSetOf()) { it.id }
    val dayFocusItemIds = baseDelta.dayFocusItems.mapTo(hashSetOf()) { it.id }
    val dayTaskIds = baseDelta.dayTasks.mapTo(hashSetOf()) { it.id }
    val requiredCanonicalSeriesIds = explicitCanonicalSeriesIds.toMutableSet()

    baseDelta.dayTasks.mapNotNullTo(requiredCanonicalSeriesIds) { it.recurrence?.seriesId }
    baseDelta.dayFocusItems.mapNotNullTo(requiredCanonicalSeriesIds) { it.recurrence?.seriesId }

    val includeCanonicalPlanning = explicitCanonicalPlanning.hasChanges()
    val includeCanonicalDayThemes = explicitCanonicalDayThemes.hasChanges()
    val includeCanonicalExecutionLogs = explicitCanonicalExecutionLogs.isNotEmpty()
    val includeCanonicalDirectionEntries = explicitCanonicalDirectionEntries.isNotEmpty()
    val includeCanonicalHierarchyBundle =
        explicitCanonicalHierarchyPlacements.isNotEmpty() ||
            explicitCanonicalHierarchyPlacementGroupScopes.isNotEmpty() ||
            explicitCanonicalHierarchyPlacementLinkedAppearances.isNotEmpty() ||
            explicitBigPicturePresentation.hasChanges() || explicitGroupScopeCoverage.records.isNotEmpty()

    if (explicitGroupScopeCoverage.records.isNotEmpty()) {
        val fullCoverage = requireNotNull(fullSnapshot.groupScopeCoverage) {
            "Dirty GroupScope coverage requires a full coverage snapshot."
        }
        require(fullCoverage.formatVersion == explicitGroupScopeCoverage.formatVersion)
        val records = fullCoverage.records.associateBy { it.placementId }
        require(explicitGroupScopeCoverage.records.all { dirty ->
            records[dirty.placementId]?.copy(syncedAt = null) == dirty.copy(syncedAt = null)
        }) { "GroupScope coverage changed during snapshot assembly." }
    }

    if (explicitBigPicturePresentation.hasChanges()) {
        val fullPresentation = requireNotNull(fullSnapshot.bigPicturePresentation) {
            "Dirty Big Picture requires a full presentation snapshot."
        }
        require(fullPresentation.formatVersion == explicitBigPicturePresentation.formatVersion) {
            "Big Picture snapshot format mismatch."
        }
        val containers = fullPresentation.containers.associateBy { it.id }
        val memberships = fullPresentation.memberships.associateBy { it.placementId }
        require(explicitBigPicturePresentation.containers.all {
            dirty -> containers[dirty.id]?.version == dirty.version
        } && explicitBigPicturePresentation.memberships.all {
            dirty -> memberships[dirty.placementId]?.version == dirty.version
        }) {
            "Big Picture changed during snapshot assembly."
        }
    }
    val includeCanonicalWorkspaceConnections = explicitCanonicalWorkspaceConnections.isNotEmpty()
    val includeCanonicalWorkspaceBacklog = explicitCanonicalWorkspaceBacklog.isNotEmpty()
    val includeCanonicalWorkspaceProblems = explicitCanonicalWorkspaceProblems.hasChanges()
    val includeCanonicalWorkspaceInbox = explicitCanonicalWorkspaceInbox.isNotEmpty()
    val includeCanonicalWorkspacePresentationPreferences =
        explicitCanonicalWorkspacePresentationPreferences.isNotEmpty()
    val includeCanonicalWorkspaceTags = explicitCanonicalWorkspaceTags.isNotEmpty()
    val includeCanonicalOrientations =
        explicitCanonicalOrientations.hasChanges() ||
            includeCanonicalPlanning ||
            includeCanonicalExecutionLogs ||
            includeCanonicalDirectionEntries ||
            includeCanonicalHierarchyBundle ||
            includeCanonicalWorkspaceConnections ||
            includeCanonicalWorkspaceBacklog ||
            includeCanonicalWorkspaceProblems ||
            includeCanonicalWorkspaceInbox ||
            includeCanonicalWorkspacePresentationPreferences ||
            includeCanonicalWorkspaceTags

    fun <T> canonicalOrientationDependency(
        full: List<T>?,
        dirty: List<T>,
        fieldName: String,
    ): List<T>? =
        when {
            !includeCanonicalOrientations -> null
            includeCanonicalPlanning ||
                includeCanonicalExecutionLogs ||
                includeCanonicalDirectionEntries ||
                includeCanonicalHierarchyBundle ||
                includeCanonicalWorkspaceConnections ||
                includeCanonicalWorkspaceBacklog ||
                includeCanonicalWorkspaceProblems ||
                includeCanonicalWorkspaceInbox ||
                includeCanonicalWorkspacePresentationPreferences ||
                includeCanonicalWorkspaceTags ->
                requireNotNull(full) {
                    "Local full snapshot must expose $fieldName before building a canonical capability-content delta."
                }
            else -> dirty
        }

    val selectedSemanticSubjects = canonicalOrientationDependency(
        fullSnapshot.managedSubjects, explicitCanonicalOrientations.managedSubjects, "managedSubjects")
    val fullThemeDefinitions =
        if (includeCanonicalDayThemes) {
            requireNotNull(fullSnapshot.themeDefinitions) {
                "Local full snapshot must expose canonical ThemeDefinitions before building a Day Theme delta."
            }
        } else {
            emptyList()
        }
    val fullDayThemes =
        if (includeCanonicalDayThemes) {
            requireNotNull(fullSnapshot.dayThemes) {
                "Local full snapshot must expose canonical DayThemes before building a Day Theme delta."
            }
        } else {
            emptyList()
        }
    val fullAssignmentDocuments =
        if (includeCanonicalDayThemes) {
            requireNotNull(fullSnapshot.dayThemeAssignmentDocuments) {
                "Local full snapshot must expose canonical Day Theme assignments before building a Day Theme delta."
            }
        } else {
            emptyList()
        }

    val dirtyAssignmentDayPlanIds =
        explicitCanonicalDayThemes.assignmentDocuments.mapTo(hashSetOf()) { it.dayPlanId }
    val selectedAssignmentDocuments =
        fullAssignmentDocuments.filter { it.dayPlanId in dirtyAssignmentDayPlanIds }

    val requiredDayThemeIds =
        explicitCanonicalDayThemes.dayThemes.mapTo(hashSetOf()) { it.id }
    selectedAssignmentDocuments.forEach { document ->
        document.assignments.forEach { assignment ->
            requiredDayThemeIds.addAll(assignment.dayThemeIds)
        }
    }

    val selectedDayThemes =
        fullDayThemes.filter { it.id in requiredDayThemeIds }

    val requiredDefinitionIds =
        explicitCanonicalDayThemes.themeDefinitions.mapTo(hashSetOf()) { it.id }
    selectedDayThemes.mapTo(requiredDefinitionIds) { it.themeId }

    val selectedThemeDefinitions =
        fullThemeDefinitions.filter { it.id in requiredDefinitionIds }

    selectedDayThemes.mapTo(dayPlanIds) { it.dayPlanId }
    selectedAssignmentDocuments.mapTo(dayPlanIds) { it.dayPlanId }

    val fullWorkspaceProblems =
        if (includeCanonicalWorkspaceProblems) {
            requireNotNull(fullSnapshot.workspaceProblems) {
                "Local full snapshot must expose workspaceProblems before building a KEY_PROBLEMS delta."
            }
        } else {
            emptyList()
        }

    val fullWorkspaceProblemWorkspaceRefs =
        if (includeCanonicalWorkspaceProblems) {
            requireNotNull(fullSnapshot.workspaceProblemWorkspaceRefs) {
                "Local full snapshot must expose workspaceProblemWorkspaceRefs before building a KEY_PROBLEMS delta."
            }
        } else {
            emptyList()
        }

    val fullWorkspaceProblemAttachmentRefs =
        if (includeCanonicalWorkspaceProblems) {
            requireNotNull(fullSnapshot.workspaceProblemAttachmentRefs) {
                "Local full snapshot must expose workspaceProblemAttachmentRefs before building a KEY_PROBLEMS delta."
            }
        } else {
            emptyList()
        }

    val requiredProblemAttachmentIds =
        fullWorkspaceProblemAttachmentRefs.mapTo(hashSetOf()) { it.attachmentId }
    val requiredConnectionAttachmentIds =
        explicitCanonicalWorkspaceConnections.mapTo(hashSetOf()) { it.attachmentId }

    val backlogDependencies = explicitCanonicalWorkspaceBacklog.canonicalBacklogTargetDependencies()

    val selectedAttachments =
        if (includeCanonicalWorkspaceProblems || includeCanonicalWorkspaceConnections) {
            (baseDelta.attachments +
                fullSnapshot.attachments.filter {
                    it.id in requiredProblemAttachmentIds ||
                        it.id in requiredConnectionAttachmentIds
                })
                .associateBy { it.id }
                .values
                .toList()
        } else {
            baseDelta.attachments
        }

    fun <T> mergeById(
        base: List<T>,
        dependencies: List<T>,
        id: (T) -> String,
    ): List<T> = (base + dependencies).associateBy(id).values.toList()

    val selectedLegacyNotes =
        mergeById(
            baseDelta.notes,
            fullSnapshot.notes.filter { it.id in backlogDependencies.legacyNoteIds },
        ) { it.id }
    val selectedDocuments =
        mergeById(
            baseDelta.documents,
            fullSnapshot.documents.filter { it.id in backlogDependencies.documentIds },
        ) { it.id }
    val selectedMusicNotes =
        mergeById(
            baseDelta.musicNotes,
            fullSnapshot.musicNotes.filter { it.id in backlogDependencies.musicNoteIds },
        ) { it.id }
    val selectedChecklists =
        mergeById(
            baseDelta.checklists,
            fullSnapshot.checklists.filter { it.id in backlogDependencies.checklistIds },
        ) { it.id }
    val selectedChecklistItems =
        mergeById(
            baseDelta.checklistItems,
            fullSnapshot.checklistItems.filter { it.checklistId in backlogDependencies.checklistIds },
        ) { it.id }
    val selectedLinkItems =
        mergeById(
            baseDelta.linkItemEntities,
            fullSnapshot.linkItemEntities.filter { it.id in backlogDependencies.linkItemIds },
        ) { it.id }

    val selectedPlanningCommitments =
        if (includeCanonicalPlanning) explicitCanonicalPlanning.commitments else emptyList()
    val selectedDayPlanningScopeExtensions =
        if (includeCanonicalPlanning) explicitCanonicalPlanning.dayScopeExtensions else emptyList()
    val selectedTacticalPlanningScopeExtensions =
        if (includeCanonicalPlanning) explicitCanonicalPlanning.tacticalScopeExtensions else emptyList()
    val selectedStrategicPlanningScopeExtensions =
        if (includeCanonicalPlanning) explicitCanonicalPlanning.strategicScopeExtensions else emptyList()
    val requiredPlanningScopeIds =
        selectedPlanningCommitments.mapTo(hashSetOf()) { it.scopeId }
            .apply {
                addAll(explicitCanonicalPlanning.scopes.map { it.id })
                addAll(selectedDayPlanningScopeExtensions.map { it.scopeId })
                addAll(selectedTacticalPlanningScopeExtensions.map { it.scopeId })
                addAll(selectedStrategicPlanningScopeExtensions.map { it.scopeId })
            }
    val selectedPlanningScopes =
        if (includeCanonicalPlanning) {
            val fullScopes =
                requireNotNull(fullSnapshot.planningScopes) {
                    "Local full snapshot must expose planningScopes before building a canonical Planning delta."
                }
            (explicitCanonicalPlanning.scopes +
                fullScopes.filter { it.id in requiredPlanningScopeIds })
                .associateBy { it.id }
                .values
                .toList()
        } else {
            emptyList()
        }

    val result =
        baseDelta.copy(
            planningReferences = if (includeCanonicalPlanning) explicitCanonicalPlanning.references else null,
            planningCommitmentRelations = if (includeCanonicalPlanning && fullSnapshot.planningFormatVersion ==
                com.romankozak.forwardappmobile.core.data.models.sync.COMPOSITION_PLANNING_FORMAT_VERSION) explicitCanonicalPlanning.relations else null,
            planningFormatVersion =
                if (includeCanonicalPlanning) fullSnapshot.planningFormatVersion ?: CURRENT_PLANNING_FORMAT_VERSION else null,
            planningScopes =
                if (includeCanonicalPlanning) selectedPlanningScopes else null,
            planningCommitments =
                if (includeCanonicalPlanning) selectedPlanningCommitments else null,
            dayPlanningScopeExtensions =
                if (includeCanonicalPlanning) selectedDayPlanningScopeExtensions else null,
            tacticalPlanningScopeExtensions =
                if (includeCanonicalPlanning) selectedTacticalPlanningScopeExtensions else null,
            strategicPlanningScopeExtensions =
                if (includeCanonicalPlanning) selectedStrategicPlanningScopeExtensions else null,
            hierarchyFormatVersion =
                if (includeCanonicalHierarchyBundle) {
                    CURRENT_HIERARCHY_FORMAT_VERSION
                } else {
                    null
                },
            // H1 presence is the modern hierarchy transport generation marker.
            // Legacy structural links remain accepted only by Restore and must
            // never hitch a ride on a canonical peer delta.
            contextParentLinks = emptyList(),
            mainBeaconParentLinks = emptyList(),
            mainBeacons =
                baseDelta.mainBeacons.map { it.withoutEmbeddedMainBeaconTopology() },
            backlogItems = emptyList(),
            backlogOrders = emptyList(),
            notes = selectedLegacyNotes,
            documents = selectedDocuments,
            musicNotes = selectedMusicNotes,
            checklists = selectedChecklists,
            checklistItems = selectedChecklistItems,
            linkItemEntities = selectedLinkItems,
            inbox = emptyList(),
            attachments = selectedAttachments,
            dayPlans = fullSnapshot.dayPlans.filter { it.id in dayPlanIds },
            dayFocusItems = fullSnapshot.dayFocusItems.filter { it.id in dayFocusItemIds },
            dayTasks = fullSnapshot.dayTasks.filter { it.id in dayTaskIds },
            dayThemeDocuments = emptyList(),
            themeDefinitions = if (includeCanonicalDayThemes) selectedThemeDefinitions else null,
            dayThemes = if (includeCanonicalDayThemes) selectedDayThemes else null,
            dayThemeAssignmentDocuments =
                if (includeCanonicalDayThemes) selectedAssignmentDocuments else null,
            recurringTasks = emptyList(),
            recurringSeries =
                fullSnapshot.recurringSeries.filter { series ->
                    series.id in requiredCanonicalSeriesIds
                },
            dayManagementRuntimeState = fullSnapshot.dayManagementRuntimeState,
            managedSubjects = selectedSemanticSubjects,
            orientations =
                canonicalOrientationDependency(
                    fullSnapshot.orientations,
                    explicitCanonicalOrientations.orientations,
                    "orientations",
                ),
            aspects =
                canonicalOrientationDependency(
                    fullSnapshot.aspects,
                    explicitCanonicalOrientations.aspects,
                    "aspects",
                ),
            orientationAssessments =
                canonicalOrientationDependency(
                    fullSnapshot.orientationAssessments,
                    explicitCanonicalOrientations.assessments,
                    "orientationAssessments",
                ),
            orientationAssessmentRevisions =
                canonicalOrientationDependency(
                    fullSnapshot.orientationAssessmentRevisions,
                    explicitCanonicalOrientations.assessmentRevisions,
                    "orientationAssessmentRevisions",
                ),
            orientationScoringOverrides =
                canonicalOrientationDependency(
                    fullSnapshot.orientationScoringOverrides,
                    explicitCanonicalOrientations.scoringOverrides,
                    "orientationScoringOverrides",
                ),
            legacySubjectMappings =
                canonicalOrientationDependency(
                    fullSnapshot.legacySubjectMappings,
                    explicitCanonicalOrientations.legacyMappings,
                    "legacySubjectMappings",
                ),
            orientationRelations =
                canonicalOrientationDependency(
                    fullSnapshot.orientationRelations,
                    explicitCanonicalOrientations.relations,
                    "orientationRelations",
                ),
            aspectOrientationRefs =
                canonicalOrientationDependency(
                    fullSnapshot.aspectOrientationRefs,
                    explicitCanonicalOrientations.aspectRefs,
                    "aspectOrientationRefs",
                ),
            managedSubjectTagRefs = semanticTagsForDelta(fullSnapshot.managedSubjectTagRefs,
                explicitCanonicalOrientations.semanticTagRefs, selectedSemanticSubjects),
            managedSubjectConversions = subjectConversionsForDelta(fullSnapshot.managedSubjectConversions,
                explicitCanonicalOrientations.subjectConversions, selectedSemanticSubjects),
            workspaces =
                canonicalOrientationDependency(
                    fullSnapshot.workspaces,
                    explicitCanonicalOrientations.workspaces,
                    "workspaces",
                )?.map { it.withoutEmbeddedWorkspaceTopology() },
            workspaceBindings =
                canonicalOrientationDependency(
                    fullSnapshot.workspaceBindings,
                    explicitCanonicalOrientations.workspaceBindings,
                    "workspaceBindings",
                ),
            workspaceCapabilityInstances =
                canonicalOrientationDependency(
                    fullSnapshot.workspaceCapabilityInstances,
                    explicitCanonicalOrientations.workspaceCapabilities,
                    "workspaceCapabilityInstances",
                ),
            workspaceTagRefs =
                (explicitCanonicalOrientations.workspaceTagRefs + explicitCanonicalWorkspaceTags)
                    .associateBy { it.workspaceId to it.normalizedTag }
                    .values
                    .toList()
                    // A delta omits this collection when it carries no tag
                    // rows. Full SnapshotBundle export remains non-null (and
                    // may be []), which is the authoritative empty-collection
                    // representation for the seed boundary.
                    .takeIf {
                        includeCanonicalWorkspaceTags ||
                            explicitCanonicalOrientations.workspaceTagRefs.isNotEmpty()
                    },
            savedOrientationViews =
                canonicalOrientationDependency(
                    fullSnapshot.savedOrientationViews,
                    explicitCanonicalOrientations.savedViews,
                    "savedOrientationViews",
                ),
            canonicalExecutionLogs =
                explicitCanonicalExecutionLogs.takeIf { includeCanonicalExecutionLogs },
            workspaceDirectionEntries =
                explicitCanonicalDirectionEntries.takeIf { includeCanonicalDirectionEntries },
            hierarchyPlacements =
                if (includeCanonicalHierarchyBundle) {
                    requireNotNull(fullSnapshot.hierarchyPlacements) {
                        "Local full snapshot must expose hierarchyPlacements before building a hierarchy delta."
                    }
                } else {
                    null
                },
            hierarchyPlacementGroupScopes =
                if (includeCanonicalHierarchyBundle) {
                    requireNotNull(fullSnapshot.hierarchyPlacementGroupScopes) {
                        "Local full snapshot must expose hierarchyPlacementGroupScopes before building a hierarchy delta."
                    }
                } else {
                    null
                },
            groupScopeCoverage = if (includeCanonicalHierarchyBundle) fullSnapshot.groupScopeCoverage else null,
            hierarchyPlacementLinkedAppearances =
                if (includeCanonicalHierarchyBundle) {
                    requireNotNull(fullSnapshot.hierarchyPlacementLinkedAppearances) {
                        "Local full snapshot must expose hierarchyPlacementLinkedAppearances before building a hierarchy delta."
                    }
                } else {
                    null
                },
            // Dependency envelope: unchanged rows must not enter the ACK.
            bigPicturePresentation =
                if (includeCanonicalHierarchyBundle) {
                    fullSnapshot.bigPicturePresentation
                } else {
                    null
                },
            workspaceConnections =
                explicitCanonicalWorkspaceConnections.takeIf { includeCanonicalWorkspaceConnections },
            workspaceBacklogEntries =
                explicitCanonicalWorkspaceBacklog.takeIf { includeCanonicalWorkspaceBacklog },
            workspaceProblems =
                fullWorkspaceProblems.takeIf { includeCanonicalWorkspaceProblems },
            workspaceProblemWorkspaceRefs =
                fullWorkspaceProblemWorkspaceRefs.takeIf { includeCanonicalWorkspaceProblems },
            workspaceProblemAttachmentRefs =
                fullWorkspaceProblemAttachmentRefs.takeIf { includeCanonicalWorkspaceProblems },
            workspaceInboxRecords =
                explicitCanonicalWorkspaceInbox.takeIf { includeCanonicalWorkspaceInbox },
            workspacePresentationPreferences =
                explicitCanonicalWorkspacePresentationPreferences.takeIf {
                    includeCanonicalWorkspacePresentationPreferences
                },
        )

    if (includeCanonicalDayThemes) {
        requireValidCanonicalDayThemePayload(result)
    }
    if (includeCanonicalOrientations) {
        requireValidCanonicalOrientationPayload(result)
    }

    return result
}

@Singleton
class SyncWifiService @Inject constructor(
    private val localDataSource: SyncLocalDataSource,
    private val settingsSource: SyncSettingsSource,
    private val logicHelper: SyncLogicHelper,
    private val fullBackupLocalDataSource: FullBackupLocalDataSource,
) {
    private val WIFI_LOG = "FWD_SYNC_WIFI"

    private val client = createSyncWifiHttpClient()

    suspend fun fetchBackupFromWifi(address: String, deltaSince: Long? = null, peerKeyOverride: String? = null): Result<String> = withContext(Dispatchers.IO) {
        try {
            val peerKey = (peerKeyOverride ?: settingsSource.wifiSyncPeerKeyFlow.first()).ifBlank { error("Введіть ключ іншого пристрою в налаштуваннях Wi‑Fi синхронізації") }
            val fullUrl = buildWifiUrl(address, "/export").let { base ->
                if (deltaSince != null) "$base?deltaSince=$deltaSince" else base
            }
            val response = client.get(fullUrl) { headers.append(WIFI_PEER_KEY_HEADER, peerKey) }
            requireWifiExportSuccess(response.status)
            val payload: String = response.body()
            val isJsonObject = runCatching {
                com.google.gson.stream.JsonReader(payload.reader()).use { reader ->
                    if (reader.peek() != com.google.gson.stream.JsonToken.BEGIN_OBJECT) return@use false
                    reader.skipValue()
                    reader.peek() == com.google.gson.stream.JsonToken.END_DOCUMENT
                }
            }.getOrDefault(false)
            check(isJsonObject) { "Інший пристрій повернув не JSON. Перегляньте журнал синхронізації на ньому." }
            Result.success(payload)
        } catch (e: Exception) {
            Log.e(WIFI_LOG, "Error fetching from Wi‑Fi", e)
            Result.failure(e)
        }
    }

    suspend fun fetchFullWifiBackupToFile(address: String, peerKey: String, file: File): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                require(peerKey.isNotBlank()) { "Введіть ключ іншого пристрою в налаштуваннях Wi-Fi синхронізації" }
                client.prepareGet(buildWifiUrl(address, "/export")) { headers.append(WIFI_PEER_KEY_HEADER, peerKey) }
                    .execute { response ->
                        requireWifiExportSuccess(response.status)
                        response.bodyAsChannel().receiveWifiSnapshot(file, response.headers[HttpHeaders.ContentLength]?.toLongOrNull())
                    }
                Result.success(Unit)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(WIFI_LOG, "Error fetching full snapshot from Wi-Fi", error)
                Result.failure(error)
            }
        }

    private fun requireWifiExportSuccess(status: HttpStatusCode) {
        if (status == HttpStatusCode.Unauthorized) error("Неправильний ключ іншого пристрою")
        if (status == HttpStatusCode.InternalServerError) {
            error("Інший пристрій не зміг підготувати дані (HTTP 500). Перегляньте журнал синхронізації на ньому.")
        }
        if (!status.isSuccess()) error("Інший пристрій повернув помилку HTTP ${status.value}")
    }

    /** Full peer delivery deliberately has no global dirty ACK: every peer must receive its own copy. */
    suspend fun pushFullBackupToWifi(address: String, peerKey: String, file: File): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(peerKey.isNotBlank()) { "Введіть ключ іншого пристрою" }
                val response = client.post(buildWifiUrl(address, "/import")) {
                    // The peer responds after decoding and merging the entire backup.
                    timeout {
                        requestTimeoutMillis = 180_000
                        socketTimeoutMillis = 180_000
                    }
                    headers.append(WIFI_PEER_KEY_HEADER, peerKey)
                    contentType(ContentType.Application.Json)
                    setBody(WifiSnapshotFileContent(file))
                }
                check(response.status.isSuccess()) {
                    if (response.status == HttpStatusCode.Unauthorized) "Неправильний ключ іншого пристрою"
                    else "Сервер повернув помилку: ${response.status.value}"
                }
            }
        }

    suspend fun pushUnsyncedToWifi(address: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val peerKey = settingsSource.wifiSyncPeerKeyFlow.first().ifBlank { error("Введіть ключ іншого пристрою в налаштуваннях Wi‑Fi синхронізації") }
            val selection = localDataSource.getUnsyncedSelection()
            val dirtyCanonicalSeries = fullBackupLocalDataSource.loadUnsyncedCanonicalRecurringSeries()
            val dirtyCanonicalPlanning = fullBackupLocalDataSource.loadUnsyncedCanonicalPlanning()
            val dirtyCanonicalDayThemes = fullBackupLocalDataSource.loadUnsyncedCanonicalDayThemes()
            val dirtyCanonicalOrientations = fullBackupLocalDataSource.loadUnsyncedCanonicalOrientations()
            val dirtyCanonicalExecutionLogs =
                fullBackupLocalDataSource.loadUnsyncedCanonicalExecutionLogs()
            val dirtyCanonicalDirectionEntries =
                fullBackupLocalDataSource.loadUnsyncedCanonicalWorkspaceDirectionEntries()
            val dirtyCanonicalHierarchyPlacements =
                fullBackupLocalDataSource.loadUnsyncedCanonicalHierarchyPlacements()
            val dirtyCanonicalHierarchyPlacementGroupScopes =
                fullBackupLocalDataSource.loadUnsyncedCanonicalHierarchyPlacementGroupScopes()
            val dirtyCanonicalHierarchyPlacementLinkedAppearances =
                fullBackupLocalDataSource.loadUnsyncedCanonicalHierarchyPlacementLinkedAppearances()
            val dirtyBigPicturePresentation =
                fullBackupLocalDataSource.loadUnsyncedBigPicturePresentation()
            val dirtyCoverage = fullBackupLocalDataSource.loadUnsyncedGroupScopeCoverage()
            val dirtyCanonicalWorkspaceConnections =
                fullBackupLocalDataSource.loadUnsyncedCanonicalWorkspaceConnections()
            val dirtyCanonicalWorkspaceBacklog =
                fullBackupLocalDataSource.loadUnsyncedCanonicalWorkspaceBacklog()
            val dirtyCanonicalWorkspaceProblems =
                fullBackupLocalDataSource.loadUnsyncedCanonicalWorkspaceProblems()
            val dirtyCanonicalWorkspaceInbox =
                fullBackupLocalDataSource.loadUnsyncedCanonicalWorkspaceInbox()
            val dirtyCanonicalWorkspacePresentationPreferences =
                fullBackupLocalDataSource.loadUnsyncedCanonicalWorkspacePresentationPreferences()
            val databaseIsEmpty = selection.isEmpty()

            if (
                !shouldPushCanonicalWifi(
                    databaseIsEmpty = databaseIsEmpty,
                    dirtyCanonicalSeries = dirtyCanonicalSeries,
                    dirtyCanonicalPlanning = dirtyCanonicalPlanning,
                    dirtyCanonicalDayThemes = dirtyCanonicalDayThemes,
                    dirtyCanonicalOrientations = dirtyCanonicalOrientations,
                    dirtyCanonicalExecutionLogs = dirtyCanonicalExecutionLogs,
                    dirtyCanonicalDirectionEntries = dirtyCanonicalDirectionEntries,
                    dirtyCanonicalHierarchyPlacements = dirtyCanonicalHierarchyPlacements,
                    dirtyCanonicalHierarchyPlacementGroupScopes =
                        dirtyCanonicalHierarchyPlacementGroupScopes,
                    dirtyCanonicalHierarchyPlacementLinkedAppearances =
                        dirtyCanonicalHierarchyPlacementLinkedAppearances,
                    dirtyBigPicturePresentation = dirtyBigPicturePresentation,
                    dirtyGroupScopeCoverage = dirtyCoverage,
                    dirtyCanonicalWorkspaceConnections = dirtyCanonicalWorkspaceConnections,
                    dirtyCanonicalWorkspaceBacklog = dirtyCanonicalWorkspaceBacklog,
                    dirtyCanonicalWorkspaceProblems = dirtyCanonicalWorkspaceProblems,
                    dirtyCanonicalWorkspaceInbox = dirtyCanonicalWorkspaceInbox,
                    dirtyCanonicalWorkspacePresentationPreferences =
                        dirtyCanonicalWorkspacePresentationPreferences,
                )
            ) {
                Result.success(Unit)
            } else {
                val fullSnapshot = fullBackupLocalDataSource.loadFullSnapshotBundle()
                val pushPlan =
                    buildCanonicalWifiPushPlan(
                        selection = selection,
                        fullSnapshot = fullSnapshot,
                        dirtyCanonicalSeries = dirtyCanonicalSeries,
                        dirtyCanonicalPlanning = dirtyCanonicalPlanning,
                        dirtyCanonicalDayThemes = dirtyCanonicalDayThemes,
                        dirtyCanonicalOrientations = dirtyCanonicalOrientations,
                        dirtyCanonicalExecutionLogs = dirtyCanonicalExecutionLogs,
                        dirtyCanonicalDirectionEntries = dirtyCanonicalDirectionEntries,
                        dirtyCanonicalHierarchyPlacements = dirtyCanonicalHierarchyPlacements,
                        dirtyCanonicalHierarchyPlacementGroupScopes =
                            dirtyCanonicalHierarchyPlacementGroupScopes,
                        dirtyCanonicalHierarchyPlacementLinkedAppearances =
                            dirtyCanonicalHierarchyPlacementLinkedAppearances,
                        dirtyBigPicturePresentation = dirtyBigPicturePresentation,
                        dirtyGroupScopeCoverage = dirtyCoverage,
                        dirtyCanonicalWorkspaceConnections = dirtyCanonicalWorkspaceConnections,
                        dirtyCanonicalWorkspaceBacklog = dirtyCanonicalWorkspaceBacklog,
                        dirtyCanonicalWorkspaceProblems = dirtyCanonicalWorkspaceProblems,
                        dirtyCanonicalWorkspaceInbox = dirtyCanonicalWorkspaceInbox,
                        dirtyCanonicalWorkspacePresentationPreferences =
                            dirtyCanonicalWorkspacePresentationPreferences,
                    )
                val fullUrl = buildWifiUrl(address, "/import")
                val backupWrapper =
                    FullAppBackup(
                        backupSchemaVersion = 2,
                        settings = SettingsContent(fullBackupLocalDataSource.getSettingsSnapshot()),
                        snapshotBundle = pushPlan.snapshotDelta,
                    )
                val response = client.post(fullUrl) {
                    headers.append(WIFI_PEER_KEY_HEADER, peerKey)
                    contentType(ContentType.Application.Json)
                    setBody(backupWrapper)
                }
                if (response.status.isSuccess()) {
                    localDataSource.acknowledge(selection)
                    fullBackupLocalDataSource.markCanonicalPlanningSynced(
                        pushPlan.planningAck,
                    )
                    fullBackupLocalDataSource.markCanonicalRecurringSeriesSynced(
                        pushPlan.recurringSeriesAck,
                    )
                    fullBackupLocalDataSource.markCanonicalDayThemesSynced(
                        pushPlan.dayThemesAck,
                    )
                    fullBackupLocalDataSource.markCanonicalOrientationsSynced(
                        pushPlan.orientationsAck,
                    )
                    fullBackupLocalDataSource.markCanonicalExecutionLogsSynced(
                        pushPlan.executionLogsAck,
                    )
                    fullBackupLocalDataSource.markCanonicalWorkspaceDirectionEntriesSynced(
                        pushPlan.directionEntriesAck,
                    )
                    fullBackupLocalDataSource.markCanonicalHierarchyPlacementsSynced(
                        pushPlan.hierarchyPlacementsAck,
                    )
                    fullBackupLocalDataSource.markCanonicalHierarchyPlacementGroupScopesSynced(
                        pushPlan.hierarchyPlacementGroupScopesAck,
                    )
                    fullBackupLocalDataSource.markCanonicalHierarchyPlacementLinkedAppearancesSynced(
                        pushPlan.hierarchyPlacementLinkedAppearancesAck,
                    )
                    fullBackupLocalDataSource.markBigPicturePresentationSynced(
                        pushPlan.bigPicturePresentationAck,
                    )
                fullBackupLocalDataSource.markGroupScopeCoverageSynced(pushPlan.groupScopeCoverageAck)
                    fullBackupLocalDataSource.markCanonicalWorkspaceConnectionsSynced(
                        pushPlan.workspaceConnectionsAck,
                    )
                    fullBackupLocalDataSource.markCanonicalWorkspaceBacklogSynced(
                        pushPlan.workspaceBacklogAck,
                    )
                    fullBackupLocalDataSource.markCanonicalWorkspaceProblemsSynced(
                        pushPlan.workspaceProblemsAck,
                    )
                    fullBackupLocalDataSource.markCanonicalWorkspaceInboxSynced(
                        pushPlan.workspaceInboxAck,
                    )
                    fullBackupLocalDataSource.markCanonicalWorkspacePresentationPreferencesSynced(
                        pushPlan.workspacePresentationPreferencesAck,
                    )
                    Result.success(Unit)
                } else {
                    Result.failure(Exception(if (response.status == io.ktor.http.HttpStatusCode.Unauthorized) "Неправильний ключ іншого пристрою" else "Сервер повернув помилку: ${response.status.value}"))
                }
            }
        } catch (e: Exception) {
            Log.e(WIFI_LOG, "Push error", e)
            Result.failure(e)
        }
    }

    private suspend fun buildWifiUrl(address: String, path: String): String {
        val cleanAddress =
            address.trim().let {
                if (it.startsWith("http")) it else "http://$it"
            }
        val uri = cleanAddress.toUri()
        val port =
            if (uri.port != -1) {
                uri.port
            } else {
                settingsSource.wifiSyncPortFlow.first()
            }
        return "http://${uri.host}:$port$path"
    }

    suspend fun createDeltaBackupJsonString(deltaSince: Long): String {
        val changes = localDataSource.getChangesSince(deltaSince)
        val fullSnapshot = fullBackupLocalDataSource.loadFullSnapshotBundle()
        val changedCanonicalSeries =
            fullBackupLocalDataSource.loadCanonicalRecurringSeriesChangedSince(deltaSince)
        val changedCanonicalPlanning =
            fullBackupLocalDataSource.loadCanonicalPlanningChangedSince(deltaSince)
        val changedCanonicalDayThemes =
            fullBackupLocalDataSource.loadCanonicalDayThemesChangedSince(deltaSince)
        val changedCanonicalExecutionLogs =
            fullBackupLocalDataSource.loadCanonicalExecutionLogsChangedSince(deltaSince)
        val changedCanonicalDirectionEntries =
            fullBackupLocalDataSource.loadCanonicalWorkspaceDirectionEntriesChangedSince(deltaSince)
        val changedCanonicalHierarchyPlacements =
            fullBackupLocalDataSource.loadCanonicalHierarchyPlacementsChangedSince(deltaSince)
        val changedCanonicalHierarchyPlacementGroupScopes =
            fullBackupLocalDataSource
                .loadCanonicalHierarchyPlacementGroupScopesChangedSince(deltaSince)
        val changedCanonicalHierarchyPlacementLinkedAppearances =
            fullBackupLocalDataSource
                .loadCanonicalHierarchyPlacementLinkedAppearancesChangedSince(deltaSince)
        val changedBigPicturePresentation =
            fullBackupLocalDataSource.loadBigPicturePresentationChangedSince(deltaSince)
        val changedGroupScopeCoverage =
            fullBackupLocalDataSource.loadGroupScopeCoverageChangedSince(deltaSince)
        val changedCanonicalWorkspaceConnections =
            fullBackupLocalDataSource.loadCanonicalWorkspaceConnectionsChangedSince(deltaSince)
        val changedCanonicalWorkspaceBacklog =
            fullBackupLocalDataSource.loadCanonicalWorkspaceBacklogChangedSince(deltaSince)
        val changedCanonicalWorkspaceProblems =
            fullBackupLocalDataSource.loadCanonicalWorkspaceProblemsChangedSince(deltaSince)
        val changedCanonicalWorkspaceInbox =
            fullBackupLocalDataSource.loadCanonicalWorkspaceInboxChangedSince(deltaSince)
        val changedCanonicalWorkspacePresentationPreferences =
            fullBackupLocalDataSource.loadCanonicalWorkspacePresentationPreferencesChangedSince(
                deltaSince,
            )
        val changedCanonicalWorkspaceTags =
            fullBackupLocalDataSource.loadCanonicalWorkspaceTagsChangedSince(deltaSince)
        val snapshotDelta =
            buildCanonicalSnapshotDelta(
                baseDelta = changes,
                fullSnapshot = fullSnapshot,
                explicitCanonicalSeriesIds =
                    changedCanonicalSeries.mapTo(hashSetOf()) { it.id },
                explicitCanonicalPlanning = changedCanonicalPlanning,
                explicitCanonicalOrientations = fullSnapshot.semanticTagChangesSince(deltaSince),
                explicitCanonicalDayThemes = changedCanonicalDayThemes,
                explicitCanonicalExecutionLogs = changedCanonicalExecutionLogs,
                explicitCanonicalDirectionEntries = changedCanonicalDirectionEntries,
                explicitCanonicalHierarchyPlacements = changedCanonicalHierarchyPlacements,
                explicitCanonicalHierarchyPlacementGroupScopes =
                    changedCanonicalHierarchyPlacementGroupScopes,
                explicitCanonicalHierarchyPlacementLinkedAppearances =
                    changedCanonicalHierarchyPlacementLinkedAppearances,
                explicitBigPicturePresentation = changedBigPicturePresentation,
                explicitGroupScopeCoverage = changedGroupScopeCoverage,
                explicitCanonicalWorkspaceConnections = changedCanonicalWorkspaceConnections,
                explicitCanonicalWorkspaceBacklog = changedCanonicalWorkspaceBacklog,
                explicitCanonicalWorkspaceProblems = changedCanonicalWorkspaceProblems,
                explicitCanonicalWorkspaceInbox = changedCanonicalWorkspaceInbox,
                explicitCanonicalWorkspacePresentationPreferences =
                    changedCanonicalWorkspacePresentationPreferences,
                explicitCanonicalWorkspaceTags = changedCanonicalWorkspaceTags,
            )
        val deltaBackup = FullAppBackup(
            backupSchemaVersion = 2,
            settings = SettingsContent(fullBackupLocalDataSource.getSettingsSnapshot()),
            snapshotBundle = snapshotDelta,
        )
        // Використовуємо Gson для ручної серіалізації в рядок
        return com.google.gson.GsonBuilder().registerTypeAdapterFactory(com.romankozak.forwardappmobile.core.data.models.sync.SubjectConversionSnapshotAdapter()).create().toJson(deltaBackup)
    }

}
