package com.romankozak.forwardappmobile.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.romankozak.forwardappmobile.core.data.models.entities.ActivityRecord
import com.romankozak.forwardappmobile.core.data.models.entities.ActivityRecordFts
import com.romankozak.forwardappmobile.core.data.models.entities.ArcQuestEntity
import com.romankozak.forwardappmobile.core.data.models.entities.AttachmentEntity
import com.romankozak.forwardappmobile.core.data.models.entities.BacklogGoalAssociationLink
import com.romankozak.forwardappmobile.core.data.models.entities.ChecklistEntity
import com.romankozak.forwardappmobile.core.data.models.entities.ChecklistItemEntity
import com.romankozak.forwardappmobile.core.data.models.entities.Context
import com.romankozak.forwardappmobile.core.data.models.entities.InboxRecordLink
import com.romankozak.forwardappmobile.core.data.models.entities.ContextConfiguration
import com.romankozak.forwardappmobile.core.data.models.entities.ContextInboxSortingEntity
import com.romankozak.forwardappmobile.core.data.models.entities.ContextLog
import com.romankozak.forwardappmobile.core.data.models.entities.ContextRoleProfile
import com.romankozak.forwardappmobile.core.data.models.entities.ContextRoleProfileItem
import com.romankozak.forwardappmobile.core.data.models.entities.ContextStructureItem
import com.romankozak.forwardappmobile.core.data.models.entities.Converters
import com.romankozak.forwardappmobile.core.data.models.entities.FocusContextIntervalEntity
import com.romankozak.forwardappmobile.core.data.models.entities.Goal
import com.romankozak.forwardappmobile.core.data.models.entities.GoalFts
import com.romankozak.forwardappmobile.core.data.models.entities.InboxRecord
import com.romankozak.forwardappmobile.core.data.models.entities.LegacyNoteEntity
import com.romankozak.forwardappmobile.core.data.models.entities.LegacyNoteFts
import com.romankozak.forwardappmobile.core.data.models.entities.LifeManagementLevelStatusEntity
import com.romankozak.forwardappmobile.core.data.models.entities.LifeSystemStateEntity
import com.romankozak.forwardappmobile.core.data.models.entities.LinkItemEntity
import com.romankozak.forwardappmobile.core.data.models.entities.MainBeacon
import com.romankozak.forwardappmobile.core.data.models.entities.MainBeaconAttachmentCrossRef
import com.romankozak.forwardappmobile.core.data.models.entities.MainBeaconGroup
import com.romankozak.forwardappmobile.core.data.models.entities.MainBeaconGroupMember
import com.romankozak.forwardappmobile.core.data.models.entities.MainBeaconLevelStatus
import com.romankozak.forwardappmobile.core.data.models.entities.MusicNoteEntity
import com.romankozak.forwardappmobile.core.data.models.entities.NoteDocumentEntity
import com.romankozak.forwardappmobile.core.data.models.entities.RecentItem
import com.romankozak.forwardappmobile.core.data.models.entities.Reminder
import com.romankozak.forwardappmobile.core.data.models.entities.ScriptEntity
import com.romankozak.forwardappmobile.core.data.models.entities.SystemAppEntity
import com.romankozak.forwardappmobile.core.data.models.entities.UserStateIntervalEntity
import com.romankozak.forwardappmobile.core.data.models.entities.hierarchy.HierarchyPlacementEntity
import com.romankozak.forwardappmobile.core.data.models.entities.hierarchy.HierarchyPlacementGroupScopeEntity
import com.romankozak.forwardappmobile.core.data.models.entities.hierarchy.HierarchyPlacementLinkedAppearanceEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.AspectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.AspectOrientationRefEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.LegacySubjectMappingEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.ManagedSubjectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationAssessmentEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationAssessmentRevisionEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationRelationEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationScoringOverrideEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.SavedOrientationViewEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceBindingEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceCapabilityInstanceEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceConnectionEntity
import com.romankozak.forwardappmobile.core.data.models.entities.planning.PlanningCommitmentEntity
import com.romankozak.forwardappmobile.core.data.models.entities.planning.PlanningScopeEntity
import com.romankozak.forwardappmobile.core.data.models.entities.planning.TacticalPlanningScopeExtensionEntity
import com.romankozak.forwardappmobile.core.data.models.entities.planning.StrategicPlanningScopeExtensionEntity
import com.romankozak.forwardappmobile.core.data.models.entities.planning.DayPlanningScopeExtensionEntity
import com.romankozak.forwardappmobile.data.planning.day.DayPlanningScopeExtensionDao
import com.romankozak.forwardappmobile.data.planning.tactical.TacticalPlanningScopeExtensionDao
import com.romankozak.forwardappmobile.data.planning.strategic.StrategicPlanningScopeExtensionDao
import com.romankozak.forwardappmobile.core.data.models.entities.ai.AiEventEntity
import com.romankozak.forwardappmobile.core.data.models.entities.ai.AiInsightEntity
import com.romankozak.forwardappmobile.core.data.models.entities.ai.ChatMessageEntity
import com.romankozak.forwardappmobile.core.data.models.entities.ai.ConversationEntity
import com.romankozak.forwardappmobile.core.data.models.entities.ai.ConversationFolderEntity
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DailyMetric
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DailyPlanConverters
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayFocusItem
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayPlan
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayTask
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayThemeDocumentEntity
import com.romankozak.forwardappmobile.core.data.models.entities.tactical.TacticalMission
import com.romankozak.forwardappmobile.core.data.models.entities.tactical.TacticalMissionAttachmentCrossRef
import com.romankozak.forwardappmobile.core.data.models.entities.tactical.TacticalActivitySlot
import com.romankozak.forwardappmobile.core.data.models.entities.tactical.TacticalIteration
import com.romankozak.forwardappmobile.core.data.models.entities.tactical.MissionStream
import com.romankozak.forwardappmobile.data.dao.ActivityRecordDao
import com.romankozak.forwardappmobile.data.dao.ChatDao
import com.romankozak.forwardappmobile.data.dao.ConversationFolderDao
import com.romankozak.forwardappmobile.data.dao.DailyMetricDao
import com.romankozak.forwardappmobile.data.dao.DayFocusItemDao
import com.romankozak.forwardappmobile.data.dao.DayPlanDao
import com.romankozak.forwardappmobile.data.dao.DayTaskDao
import com.romankozak.forwardappmobile.data.dao.DayThemeDocumentDao
import com.romankozak.forwardappmobile.data.dao.FocusContextIntervalDao
import com.romankozak.forwardappmobile.data.dao.LegacyNoteDao
import com.romankozak.forwardappmobile.data.dao.LifeManagementLevelStatusDao
import com.romankozak.forwardappmobile.data.dao.LifeSystemStateDao
import com.romankozak.forwardappmobile.data.dao.RecentItemDao
import com.romankozak.forwardappmobile.data.dao.ReminderDao
import com.romankozak.forwardappmobile.data.dao.ScriptDao
import com.romankozak.forwardappmobile.data.dao.SystemAppDao
import com.romankozak.forwardappmobile.data.dao.UserStateIntervalDao
import com.romankozak.forwardappmobile.data.hierarchy.HierarchyPlacementDao
import com.romankozak.forwardappmobile.data.hierarchy.HierarchyPlacementGroupScopeDao
import com.romankozak.forwardappmobile.data.hierarchy.HierarchyPlacementLinkedAppearanceDao
import com.romankozak.forwardappmobile.features.ai.data.dao.AiEventDao
import com.romankozak.forwardappmobile.features.ai.data.dao.AiInsightDao
import com.romankozak.forwardappmobile.features.attachments.data.AttachmentDao
import com.romankozak.forwardappmobile.features.contexts.data.dao.ChecklistDao
import com.romankozak.forwardappmobile.features.contexts.data.dao.ContextDao
import com.romankozak.forwardappmobile.features.contexts.data.dao.ContextInboxSortingDao
import com.romankozak.forwardappmobile.features.contexts.data.dao.ContextManagementDao
import com.romankozak.forwardappmobile.features.contexts.data.dao.ContextStructureDao
import com.romankozak.forwardappmobile.features.contexts.data.dao.GoalDao
import com.romankozak.forwardappmobile.features.contexts.data.dao.InboxRecordDao
import com.romankozak.forwardappmobile.features.contexts.data.dao.InboxRecordLinkDao
import com.romankozak.forwardappmobile.features.contexts.data.dao.LinkItemDao
import com.romankozak.forwardappmobile.features.contexts.data.dao.MusicNoteDao
import com.romankozak.forwardappmobile.features.contexts.data.dao.NoteDocumentDao
import com.romankozak.forwardappmobile.features.contexts.data.dao.StructurePresetDao
import com.romankozak.forwardappmobile.features.contexts.data.dao.StructurePresetItemDao
import com.romankozak.forwardappmobile.features.mainscreen.core.MainBeaconDao
import com.romankozak.forwardappmobile.features.mainscreen.arc.ArcQuestDao
import com.romankozak.forwardappmobile.features.missions.data.TacticalMissionDao
import com.romankozak.forwardappmobile.features.missions.data.TacticalActivitySlotDao
import com.romankozak.forwardappmobile.features.missions.data.TacticalIterationDao
import com.romankozak.forwardappmobile.features.missions.data.MissionStreamDao
import com.romankozak.forwardappmobile.data.orientation.OrientationDao
import com.romankozak.forwardappmobile.data.planning.PlanningDao
import com.romankozak.forwardappmobile.data.workspace.WorkspaceDao
import com.romankozak.forwardappmobile.data.workspace.WorkspaceConnectionDao
import com.romankozak.forwardappmobile.data.workspace.WorkspaceBacklogEntryDao

@Database(
    entities = [
        ConversationEntity::class,
        Goal::class,
        Context::class,
        ArcQuestEntity::class,
        ActivityRecord::class,
        LinkItemEntity::class,
        MainBeacon::class,
        MainBeaconGroup::class,
        MainBeaconGroupMember::class,
        com.romankozak.forwardappmobile.core.data.models.entities.MainBeaconWorkspaceCrossRef::class,
        MainBeaconAttachmentCrossRef::class,
        MainBeaconLevelStatus::class,
        AttachmentEntity::class,
        com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceInboxRecordEntity::class,
        WorkspaceConnectionEntity::class,
        com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceBacklogEntryEntity::class,
        InboxRecordLink::class,
        BacklogGoalAssociationLink::class,
        ChatMessageEntity::class,
        ContextLog::class,
        ContextInboxSortingEntity::class,
        FocusContextIntervalEntity::class,
        DayPlan::class,
        DayFocusItem::class,
        DayTask::class,
        DayThemeDocumentEntity::class,
        com.romankozak.forwardappmobile.core.data.models.entities.day_management.ThemeDefinitionEntity::class,
        com.romankozak.forwardappmobile.core.data.models.entities.day_management.CanonicalDayThemeEntity::class,
        com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayThemeAssignmentDocumentEntity::class,
        com.romankozak.forwardappmobile.data.database.DayThemeCanonicalBootstrapStateEntity::class,
        DailyMetric::class,
        LegacyNoteEntity::class,
        NoteDocumentEntity::class,
        MusicNoteEntity::class,
        ChecklistEntity::class,
        ChecklistItemEntity::class,
        ScriptEntity::class,
        ContextRoleProfile::class,
        ContextRoleProfileItem::class,
        ContextConfiguration::class,
        ContextStructureItem::class,
        RecentItem::class,
        ConversationFolderEntity::class,
        com.romankozak.forwardappmobile.core.data.models.entities.day_management.CanonicalRecurringSeriesEntity::class,
        Reminder::class,
        SystemAppEntity::class,
        TacticalMission::class,
        TacticalMissionAttachmentCrossRef::class,
        TacticalActivitySlot::class,
        TacticalIteration::class,
        MissionStream::class,
        AiEventEntity::class,
        LifeManagementLevelStatusEntity::class,
        LifeSystemStateEntity::class,
        UserStateIntervalEntity::class,
        ManagedSubjectEntity::class,
        HierarchyPlacementEntity::class,
        com.romankozak.forwardappmobile.data.hierarchy.GroupScopeApplicabilityEntity::class,
        HierarchyPlacementGroupScopeEntity::class,
        HierarchyPlacementLinkedAppearanceEntity::class,
        com.romankozak.forwardappmobile.data.hierarchy.container.BigPictureContainerEntity::class,
        com.romankozak.forwardappmobile.data.hierarchy.container.BigPictureMembershipEntity::class,
        com.romankozak.forwardappmobile.data.database.HierarchyAuthorityActivationStateEntity::class,
        com.romankozak.forwardappmobile.data.database.HierarchyEstablishmentOriginEntity::class,
        OrientationEntity::class,
        AspectEntity::class,
        OrientationAssessmentEntity::class,
        OrientationAssessmentRevisionEntity::class,
        OrientationScoringOverrideEntity::class,
        LegacySubjectMappingEntity::class,
        OrientationRelationEntity::class,
        AspectOrientationRefEntity::class,
        WorkspaceBindingEntity::class,
        WorkspaceCapabilityInstanceEntity::class,

        com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity::class,
        com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspacePresentationPreferencesEntity::class,
        com.romankozak.forwardappmobile.data.workspace.WorkspacePreferenceCandidate::class,

        com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceTagRefEntity::class,
        com.romankozak.forwardappmobile.core.data.models.entities.orientation.ManagedSubjectTagRefEntity::class,
        com.romankozak.forwardappmobile.core.data.models.entities.orientation.ManagedSubjectConversionEntity::class,
        com.romankozak.forwardappmobile.core.data.models.entities.orientation.SystemWorkspaceTagSeedStateEntity::class,
        com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceDirectionEntryEntity::class,
        com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceProblemEntity::class,
        com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceProblemWorkspaceRefEntity::class,
        com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceProblemAttachmentRefEntity::class,
        com.romankozak.forwardappmobile.data.database.WorkspaceDirectionEntryIssueEntity::class,
        SavedOrientationViewEntity::class,
        PlanningScopeEntity::class,
        PlanningCommitmentEntity::class,
        com.romankozak.forwardappmobile.core.data.models.entities.planning.PlanningReferenceEntity::class,
        com.romankozak.forwardappmobile.core.data.models.entities.planning.PlanningCommitmentRelationEntity::class,
        DayPlanningScopeExtensionEntity::class,
        TacticalPlanningScopeExtensionEntity::class,
        StrategicPlanningScopeExtensionEntity::class,
        com.romankozak.forwardappmobile.data.planning.day.DayPlanningAuthorityStateEntity::class,
        com.romankozak.forwardappmobile.data.planning.tactical.TacticalPlanningAuthorityStateEntity::class,
        com.romankozak.forwardappmobile.data.planning.strategic.StrategicPlanningAuthorityStateEntity::class,
        com.romankozak.forwardappmobile.data.database.OrientationBootstrapStateEntity::class,
        com.romankozak.forwardappmobile.data.database.OrientationBootstrapIssueEntity::class,
        com.romankozak.forwardappmobile.data.orientation.CanonicalScoringAuthorityStateEntity::class,
        com.romankozak.forwardappmobile.data.database.WorkspaceBootstrapStateEntity::class,
        com.romankozak.forwardappmobile.data.database.WorkspaceBootstrapIssueEntity::class,
        AiInsightEntity::class,
        GoalFts::class,
        ActivityRecordFts::class,
        LegacyNoteFts::class,
    ],
    version = 211,
    exportSchema = true,
)
@TypeConverters(Converters::class, DailyPlanConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun planningReferenceDao(): com.romankozak.forwardappmobile.data.planning.PlanningReferenceDao
    abstract fun planningCommitmentRelationDao(): com.romankozak.forwardappmobile.data.planning.PlanningCommitmentRelationDao
    abstract fun groupScopeApplicabilityDao(): com.romankozak.forwardappmobile.data.hierarchy.GroupScopeApplicabilityDao
    abstract fun canonicalEntityCatalogDao():
        com.romankozak.forwardappmobile.data.entitybrowser.CanonicalEntityCatalogDao

    abstract fun contextDao(): ContextDao

    abstract fun goalDao(): GoalDao

    abstract fun linkItemDao(): LinkItemDao

    abstract fun mainBeaconDao(): MainBeaconDao


    abstract fun arcQuestDao(): ArcQuestDao

    abstract fun inboxRecordDao(): InboxRecordDao

    abstract fun inboxRecordLinkDao(): InboxRecordLinkDao

    abstract fun backlogGoalAssociationLinkDao(): com.romankozak.forwardappmobile.features.contexts.data.dao.BacklogGoalAssociationLinkDao

    abstract fun contextManagementDao(): ContextManagementDao

    abstract fun contextInboxSortingDao(): ContextInboxSortingDao

    abstract fun focusContextIntervalDao(): FocusContextIntervalDao

    abstract fun noteDocumentDao(): NoteDocumentDao

    abstract fun musicNoteDao(): MusicNoteDao

    abstract fun checklistDao(): ChecklistDao

    abstract fun structurePresetDao(): StructurePresetDao

    abstract fun structurePresetItemDao(): StructurePresetItemDao

    abstract fun contextStructureDao(): ContextStructureDao

    abstract fun activityRecordDao(): ActivityRecordDao

    abstract fun chatDao(): ChatDao

    abstract fun conversationFolderDao(): ConversationFolderDao

    abstract fun dailyMetricDao(): DailyMetricDao

    abstract fun dayPlanDao(): DayPlanDao

    abstract fun dayFocusItemDao(): DayFocusItemDao

    abstract fun dayTaskDao(): DayTaskDao

    abstract fun dayThemeDocumentDao(): DayThemeDocumentDao

    abstract fun canonicalDayThemeDao(): com.romankozak.forwardappmobile.data.dao.CanonicalDayThemeDao

    abstract fun legacyNoteDao(): LegacyNoteDao


    abstract fun recentItemDao(): RecentItemDao

    abstract fun canonicalRecurringSeriesDao(): com.romankozak.forwardappmobile.data.dao.CanonicalRecurringSeriesDao

    abstract fun reminderDao(): ReminderDao

    abstract fun scriptDao(): ScriptDao

    abstract fun systemAppDao(): SystemAppDao

    abstract fun aiEventDao(): AiEventDao

    abstract fun lifeManagementLevelStatusDao(): LifeManagementLevelStatusDao

    abstract fun lifeSystemStateDao(): LifeSystemStateDao

    abstract fun tacticalMissionDao(): TacticalMissionDao

    abstract fun tacticalActivitySlotDao(): TacticalActivitySlotDao

    abstract fun tacticalIterationDao(): TacticalIterationDao

    abstract fun missionStreamDao(): MissionStreamDao

    abstract fun attachmentDao(): AttachmentDao

    abstract fun aiInsightDao(): AiInsightDao

    abstract fun userStateIntervalDao(): UserStateIntervalDao

    abstract fun orientationDao(): OrientationDao
    abstract fun managedSubjectTagDao(): com.romankozak.forwardappmobile.data.orientation.ManagedSubjectTagDao
    abstract fun managedSubjectConversionDao(): com.romankozak.forwardappmobile.data.orientation.ManagedSubjectConversionDao

    abstract fun canonicalScoringAuthorityStateDao(): com.romankozak.forwardappmobile.data.orientation.CanonicalScoringAuthorityStateDao

    abstract fun planningDao(): PlanningDao

    abstract fun dayPlanningScopeExtensionDao(): DayPlanningScopeExtensionDao

    abstract fun tacticalPlanningScopeExtensionDao(): TacticalPlanningScopeExtensionDao

    abstract fun strategicPlanningScopeExtensionDao(): StrategicPlanningScopeExtensionDao

    abstract fun dayPlanningAuthorityStateDao():
        com.romankozak.forwardappmobile.data.planning.day.DayPlanningAuthorityStateDao

    abstract fun tacticalPlanningAuthorityStateDao():
        com.romankozak.forwardappmobile.data.planning.tactical.TacticalPlanningAuthorityStateDao

    abstract fun strategicPlanningAuthorityStateDao():
        com.romankozak.forwardappmobile.data.planning.strategic.StrategicPlanningAuthorityStateDao

    abstract fun hierarchyPlacementDao(): HierarchyPlacementDao

    abstract fun bigPicturePresentationDao(): com.romankozak.forwardappmobile.data.hierarchy.container.BigPicturePresentationDao

    abstract fun hierarchyPlacementGroupScopeDao(): HierarchyPlacementGroupScopeDao

    abstract fun hierarchyPlacementLinkedAppearanceDao(): HierarchyPlacementLinkedAppearanceDao

    abstract fun hierarchyAuthorityActivationStateDao():
        com.romankozak.forwardappmobile.data.hierarchy.HierarchyAuthorityActivationStateDao

    abstract fun hierarchyEstablishmentOriginDao():
        com.romankozak.forwardappmobile.data.hierarchy.HierarchyEstablishmentOriginDao


    abstract fun workspaceDao(): WorkspaceDao

    abstract fun workspacePreferenceConflictDao(): com.romankozak.forwardappmobile.data.workspace.WorkspacePreferenceConflictDao

    abstract fun workspacePresentationPreferencesDao():
        com.romankozak.forwardappmobile.data.workspace.WorkspacePresentationPreferencesDao


    abstract fun workspaceTagRefDao(): com.romankozak.forwardappmobile.data.workspace.WorkspaceTagRefDao

    abstract fun systemWorkspaceTagSeedStateDao(): com.romankozak.forwardappmobile.data.workspace.SystemWorkspaceTagSeedStateDao

    abstract fun workspaceDirectionEntryDao(): com.romankozak.forwardappmobile.data.workspace.WorkspaceDirectionEntryDao

    abstract fun workspaceConnectionDao(): WorkspaceConnectionDao

    abstract fun workspaceBacklogEntryDao(): WorkspaceBacklogEntryDao
    abstract fun workspaceBacklogReadDao(): com.romankozak.forwardappmobile.data.workspace.WorkspaceBacklogReadDao

    abstract fun workspaceProblemDao(): com.romankozak.forwardappmobile.data.workspace.capability.WorkspaceProblemDao

    abstract fun workspaceInboxRecordDao(): com.romankozak.forwardappmobile.data.workspace.capability.WorkspaceInboxRecordDao
}
