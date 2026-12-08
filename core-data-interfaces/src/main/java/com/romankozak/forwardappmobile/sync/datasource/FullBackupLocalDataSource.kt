package com.romankozak.forwardappmobile.sync.datasource

import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.BigPicturePresentationAck
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.BigPicturePresentationSnapshot

import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.context.CanonicalExecutionLogSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.HierarchyPlacementGroupScopeSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.HierarchyPlacementGroupScopeSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.HierarchyPlacementLinkedAppearanceSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.HierarchyPlacementLinkedAppearanceSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.HierarchyPlacementSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.HierarchyPlacementSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.planning.PlanningCommitmentSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.planning.PlanningCommitmentSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.planning.PlanningScopeSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.planning.PlanningScopeSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.planning.DayPlanningScopeExtensionSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.planning.DayPlanningScopeExtensionSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.planning.TacticalPlanningScopeExtensionSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.planning.TacticalPlanningScopeExtensionSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.planning.StrategicPlanningScopeExtensionSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.planning.StrategicPlanningScopeExtensionSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceDirectionEntrySnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceDirectionEntrySyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceConnectionSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceConnectionSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceProblemAttachmentRefSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceProblemAttachmentRefSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceProblemSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceProblemSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceProblemWorkspaceRefSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceProblemWorkspaceRefSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceInboxRecordSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceInboxRecordSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceBacklogEntrySnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceBacklogEntrySyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSyncVersion
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.CanonicalRecurringSeriesSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayThemeAssignmentDocumentSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayThemeSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.ThemeDefinitionSnapshot
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.AspectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.AspectOrientationRefEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.LegacySubjectMappingEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.ManagedSubjectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationAssessmentEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationAssessmentRevisionEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationScoringOverrideEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationRelationEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.SavedOrientationViewEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceBindingEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceCapabilityInstanceEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceTagRefEntity

data class CanonicalExecutionLogSyncVersion(
    val id: String,
    val version: Long,
)

data class CanonicalPlanningSyncPayload(
    val relations: List<com.romankozak.forwardappmobile.shared.core.models.PlanningCommitmentRelationRecord> = emptyList(),
    val scopes: List<PlanningScopeSnapshot> = emptyList(),
    val commitments: List<PlanningCommitmentSnapshot> = emptyList(),
    val dayScopeExtensions: List<DayPlanningScopeExtensionSnapshot> = emptyList(),
    val tacticalScopeExtensions: List<TacticalPlanningScopeExtensionSnapshot> = emptyList(),
    val strategicScopeExtensions: List<StrategicPlanningScopeExtensionSnapshot> = emptyList(),
    val references: List<com.romankozak.forwardappmobile.core.data.models.entities.planning.PlanningReferenceEntity> = emptyList(),
)

data class CanonicalPlanningSyncAck(
    val relations: List<com.romankozak.forwardappmobile.core.data.models.sync.snapshots.planning.PlanningCommitmentRelationSyncVersion> = emptyList(),
    val scopes: List<PlanningScopeSyncVersion> = emptyList(),
    val commitments: List<PlanningCommitmentSyncVersion> = emptyList(),
    val dayScopeExtensions: List<DayPlanningScopeExtensionSyncVersion> = emptyList(),
    val tacticalScopeExtensions: List<TacticalPlanningScopeExtensionSyncVersion> = emptyList(),
    val strategicScopeExtensions: List<StrategicPlanningScopeExtensionSyncVersion> = emptyList(),
    val references: List<com.romankozak.forwardappmobile.core.data.models.sync.snapshots.planning.PlanningReferenceSyncVersion> = emptyList(),
)

data class CanonicalRecurringSeriesSyncVersion(
    val id: String,
    val version: Long,
)

data class CanonicalDayThemeSyncPayload(
    val themeDefinitions: List<ThemeDefinitionSnapshot> = emptyList(),
    val dayThemes: List<DayThemeSnapshot> = emptyList(),
    val assignmentDocuments: List<DayThemeAssignmentDocumentSnapshot> = emptyList(),
)

data class CanonicalDayThemeSyncVersion(
    val id: String,
    val version: Long,
)

data class CanonicalDayThemeSyncAck(
    val themeDefinitions: List<CanonicalDayThemeSyncVersion> = emptyList(),
    val dayThemes: List<CanonicalDayThemeSyncVersion> = emptyList(),
    val assignmentDocuments: List<CanonicalDayThemeSyncVersion> = emptyList(),
)

data class CanonicalOrientationSyncPayload(
    val managedSubjects: List<ManagedSubjectEntity> = emptyList(),
    val orientations: List<OrientationEntity> = emptyList(),
    val aspects: List<AspectEntity> = emptyList(),
    val assessments: List<OrientationAssessmentEntity> = emptyList(),
    val assessmentRevisions: List<OrientationAssessmentRevisionEntity> = emptyList(),
    val scoringOverrides: List<OrientationScoringOverrideEntity> = emptyList(),
    val legacyMappings: List<LegacySubjectMappingEntity> = emptyList(),
    val relations: List<OrientationRelationEntity> = emptyList(),
    val aspectRefs: List<AspectOrientationRefEntity> = emptyList(),
    val workspaces: List<WorkspaceSnapshot> = emptyList(),
    val workspaceBindings: List<WorkspaceBindingEntity> = emptyList(),
    val workspaceCapabilities: List<WorkspaceCapabilityInstanceEntity> = emptyList(),
    val workspaceTagRefs: List<WorkspaceTagRefEntity> = emptyList(),
    val semanticTagRefs: List<com.romankozak.forwardappmobile.core.data.models.entities.orientation.ManagedSubjectTagRefEntity> = emptyList(),
    val savedViews: List<SavedOrientationViewEntity> = emptyList(),
    val subjectConversions: List<com.romankozak.forwardappmobile.core.data.models.entities.orientation.ManagedSubjectConversionEntity> = emptyList(),
)

data class CanonicalOrientationSyncVersion(val id: String, val version: Long)

data class CanonicalWorkspaceTagRefSyncVersion(
    val workspaceId: String,
    val normalizedTag: String,
    val version: Long,
)

data class CanonicalOrientationSyncAck(
    val managedSubjects: List<CanonicalOrientationSyncVersion> = emptyList(),
    val assessments: List<CanonicalOrientationSyncVersion> = emptyList(),
    val assessmentRevisions: List<CanonicalOrientationSyncVersion> = emptyList(),
    val scoringOverrides: List<CanonicalOrientationSyncVersion> = emptyList(),
    val legacyMappings: List<CanonicalOrientationSyncVersion> = emptyList(),
    val relations: List<CanonicalOrientationSyncVersion> = emptyList(),
    val aspectRefs: List<CanonicalOrientationSyncVersion> = emptyList(),
    val workspaces: List<CanonicalOrientationSyncVersion> = emptyList(),
    val workspaceBindings: List<CanonicalOrientationSyncVersion> = emptyList(),
    val workspaceCapabilities: List<CanonicalOrientationSyncVersion> = emptyList(),
    val workspaceTagRefs: List<CanonicalWorkspaceTagRefSyncVersion> = emptyList(),
    val semanticTagRefs: List<CanonicalOrientationSyncVersion> = emptyList(),
    val savedViews: List<CanonicalOrientationSyncVersion> = emptyList(),
    val subjectConversions: List<CanonicalOrientationSyncVersion> = emptyList(),
)

data class CanonicalWorkspaceProblemSyncPayload(
    val problems: List<WorkspaceProblemSnapshot> = emptyList(),
    val workspaceRefs: List<WorkspaceProblemWorkspaceRefSnapshot> = emptyList(),
    val attachmentRefs: List<WorkspaceProblemAttachmentRefSnapshot> = emptyList(),
)

data class CanonicalWorkspaceProblemSyncAck(
    val problems: List<WorkspaceProblemSyncVersion> = emptyList(),
    val workspaceRefs: List<WorkspaceProblemWorkspaceRefSyncVersion> = emptyList(),
    val attachmentRefs: List<WorkspaceProblemAttachmentRefSyncVersion> = emptyList(),
)

interface FullBackupLocalDataSource {
    // === Legacy Methods ===
    suspend fun clearAllTables()

    suspend fun getSettingsSnapshot(): Map<String, String>

    suspend fun loadUnsyncedCanonicalPlanning(): CanonicalPlanningSyncPayload

    suspend fun loadCanonicalPlanningChangedSince(timestamp: Long): CanonicalPlanningSyncPayload

    suspend fun markCanonicalPlanningSynced(ack: CanonicalPlanningSyncAck)

    suspend fun loadUnsyncedCanonicalRecurringSeries(): List<CanonicalRecurringSeriesSnapshot>

    suspend fun loadCanonicalRecurringSeriesChangedSince(timestamp: Long): List<CanonicalRecurringSeriesSnapshot>

    suspend fun markCanonicalRecurringSeriesSynced(series: List<CanonicalRecurringSeriesSyncVersion>)

    suspend fun loadUnsyncedCanonicalDayThemes(): CanonicalDayThemeSyncPayload

    suspend fun loadCanonicalDayThemesChangedSince(timestamp: Long): CanonicalDayThemeSyncPayload

    suspend fun markCanonicalDayThemesSynced(ack: CanonicalDayThemeSyncAck)

    suspend fun loadUnsyncedCanonicalOrientations(): CanonicalOrientationSyncPayload

    suspend fun markCanonicalOrientationsSynced(ack: CanonicalOrientationSyncAck)

    suspend fun loadUnsyncedCanonicalExecutionLogs(): List<CanonicalExecutionLogSnapshot>

    suspend fun loadCanonicalExecutionLogsChangedSince(timestamp: Long): List<CanonicalExecutionLogSnapshot>

    suspend fun markCanonicalExecutionLogsSynced(logs: List<CanonicalExecutionLogSyncVersion>)

    suspend fun loadUnsyncedCanonicalWorkspacePresentationPreferences():
        List<WorkspacePresentationPreferencesSnapshot>

    suspend fun loadCanonicalWorkspacePresentationPreferencesChangedSince(
        timestamp: Long,
    ): List<WorkspacePresentationPreferencesSnapshot>

    suspend fun markCanonicalWorkspacePresentationPreferencesSynced(
        entries: List<WorkspacePresentationPreferencesSyncVersion>,
    )

    suspend fun loadUnsyncedCanonicalWorkspaceDirectionEntries(): List<WorkspaceDirectionEntrySnapshot>

    suspend fun loadCanonicalWorkspaceDirectionEntriesChangedSince(timestamp: Long): List<WorkspaceDirectionEntrySnapshot>

    suspend fun markCanonicalWorkspaceDirectionEntriesSynced(entries: List<WorkspaceDirectionEntrySyncVersion>)


    /** Only changed rows, including tombstones. Transport provides graph dependencies. */
    suspend fun loadUnsyncedBigPicturePresentation(): BigPicturePresentationSnapshot
    suspend fun loadUnsyncedGroupScopeCoverage(): com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.GroupScopeCoverageSnapshot =
        com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.GroupScopeCoverageSnapshot()
    suspend fun loadGroupScopeCoverageChangedSince(timestamp: Long): com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.GroupScopeCoverageSnapshot =
        com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.GroupScopeCoverageSnapshot()
    suspend fun markGroupScopeCoverageSynced(versions: List<com.romankozak.forwardappmobile.core.data.models.sync.snapshots.hierarchy.GroupScopeCoverageVersion>) {}

    suspend fun loadBigPicturePresentationChangedSince(
        timestamp: Long,
    ): BigPicturePresentationSnapshot

    /** ACK must match the exact row version sent over the wire. */
    suspend fun markBigPicturePresentationSynced(ack: BigPicturePresentationAck)

    suspend fun loadUnsyncedCanonicalHierarchyPlacements(): List<HierarchyPlacementSnapshot>

    suspend fun loadCanonicalHierarchyPlacementsChangedSince(
        timestamp: Long,
    ): List<HierarchyPlacementSnapshot>

    suspend fun markCanonicalHierarchyPlacementsSynced(
        entries: List<HierarchyPlacementSyncVersion>,
    )

    suspend fun loadUnsyncedCanonicalHierarchyPlacementGroupScopes():
        List<HierarchyPlacementGroupScopeSnapshot>

    suspend fun loadCanonicalHierarchyPlacementGroupScopesChangedSince(
        timestamp: Long,
    ): List<HierarchyPlacementGroupScopeSnapshot>

    suspend fun markCanonicalHierarchyPlacementGroupScopesSynced(
        entries: List<HierarchyPlacementGroupScopeSyncVersion>,
    )

    suspend fun loadUnsyncedCanonicalHierarchyPlacementLinkedAppearances():
        List<HierarchyPlacementLinkedAppearanceSnapshot>

    suspend fun loadCanonicalHierarchyPlacementLinkedAppearancesChangedSince(
        timestamp: Long,
    ): List<HierarchyPlacementLinkedAppearanceSnapshot>

    suspend fun markCanonicalHierarchyPlacementLinkedAppearancesSynced(
        entries: List<HierarchyPlacementLinkedAppearanceSyncVersion>,
    )

    suspend fun loadUnsyncedCanonicalWorkspaceProblems(): CanonicalWorkspaceProblemSyncPayload

    suspend fun loadCanonicalWorkspaceProblemsChangedSince(timestamp: Long): CanonicalWorkspaceProblemSyncPayload

    suspend fun markCanonicalWorkspaceProblemsSynced(ack: CanonicalWorkspaceProblemSyncAck)

    suspend fun loadUnsyncedCanonicalWorkspaceInbox(): List<WorkspaceInboxRecordSnapshot>

    suspend fun loadCanonicalWorkspaceInboxChangedSince(timestamp: Long): List<WorkspaceInboxRecordSnapshot>

    suspend fun markCanonicalWorkspaceInboxSynced(records: List<WorkspaceInboxRecordSyncVersion>)

    suspend fun loadUnsyncedCanonicalWorkspaceConnections(): List<WorkspaceConnectionSnapshot>

    suspend fun loadCanonicalWorkspaceConnectionsChangedSince(timestamp: Long): List<WorkspaceConnectionSnapshot>

    suspend fun markCanonicalWorkspaceConnectionsSynced(connections: List<WorkspaceConnectionSyncVersion>)

    suspend fun loadUnsyncedCanonicalWorkspaceBacklog(): List<WorkspaceBacklogEntrySnapshot>

    suspend fun loadCanonicalWorkspaceBacklogChangedSince(timestamp: Long): List<WorkspaceBacklogEntrySnapshot>

    suspend fun markCanonicalWorkspaceBacklogSynced(entries: List<WorkspaceBacklogEntrySyncVersion>)

    suspend fun loadCanonicalWorkspaceTagsChangedSince(
        timestamp: Long,
    ): List<WorkspaceTagRefEntity>

    suspend fun restoreSettings(settings: Map<String, String>)

    // === New Snapshot-based Methods ===
    /** Establish canonical authorities without assembling a transport snapshot. */
    suspend fun prepareCanonicalSnapshotState()

    suspend fun loadFullSnapshotBundle(): SnapshotBundle

    /** The writer collects all rows before returning, inside the same database read snapshot as base. */
    suspend fun withFullWifiSnapshot(write: suspend (base: SnapshotBundle, day: WifiDaySnapshotRows) -> Unit)
}
