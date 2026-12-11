package com.romankozak.forwardappmobile.core.sync

import android.content.Context
import android.net.Uri
import com.google.gson.GsonBuilder
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.sync.*
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSnapshot
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.sync.SnapshotRestoreRepository
import com.romankozak.forwardappmobile.sync.SyncFileService
import com.romankozak.forwardappmobile.sync.datasource.FullBackupLocalDataSource
import io.mockk.mockk
import java.io.File
import java.util.UUID

internal fun writePreferenceBackup(
    file: File,
    owners: List<WorkspaceEntity>,
    preferences: List<WorkspacePresentationPreferencesSnapshot>,
    settings: Map<String, String> = emptyMap(),
): String {
    val bundle = SnapshotBundle(
        version = 2,
        workspaces = owners.map { it.toWorkspaceSnapshot().withoutEmbeddedWorkspaceTopology() },
        workspacePresentationPreferences = preferences,
        managedSubjects = emptyList(), orientations = emptyList(), aspects = emptyList(),
        orientationAssessments = emptyList(), orientationAssessmentRevisions = emptyList(),
        legacySubjectMappings = emptyList(), orientationRelations = emptyList(), aspectOrientationRefs = emptyList(),
        workspaceBindings = emptyList(), workspaceCapabilityInstances = emptyList(), savedOrientationViews = emptyList(),
        workspaceInboxRecords = emptyList(), workspaceBacklogEntries = emptyList(),
        hierarchyPlacements = emptyList(), hierarchyPlacementGroupScopes = emptyList(),
        hierarchyPlacementLinkedAppearances = emptyList(),
    )
    val gson = GsonBuilder().registerTypeAdapterFactory(SubjectConversionSnapshotAdapter()).create()
    file.writeText(gson.toJson(FullAppBackup(snapshotBundle = bundle, settings = SettingsContent(settings))))
    return Uri.fromFile(file).toString()
}

internal fun preferenceRestoreService(context: Context, db: AppDatabase, local: FullBackupLocalDataSource, failLate: Boolean): SyncFileService {
    val journal = WorkspacePreferenceCapture(db.openHelper.writableDatabase)
    val writer = object : CanonicalSnapshotTransactionWriter {
        override fun beforeClear() = journal.suspendForReplacement()

        override suspend fun apply(bundle: SnapshotBundle) {
            db.workspaceDao().upsert(requireNotNull(bundle.workspaces).map { it.toWorkspaceEntity() })
            db.mergeWorkspacePresentationPreferences(bundle.workspacePresentationPreferences)
        }

        override fun afterValidation() {
            journal.beginGeneration(UUID.randomUUID().toString())
            if (failLate) error("injected failure after generation rotation")
        }
    }
    val restore = SnapshotRestoreLocalDataSourceImpl(
        database = db, writer = writer, dayManagementRuntimeRepository = mockk(relaxed = true),
        dayPlanningAuthorityActivator = mockk(relaxed = true), tacticalPlanningAuthorityActivator = mockk(relaxed = true),
        strategicPlanningAuthorityActivator = mockk(relaxed = true), canonicalScoringAuthorityActivator = mockk(relaxed = true),
    )
    return SyncFileService(
        AndroidContentProvider(context), local, mockk(), SnapshotRestoreCanonicalizerImpl(),
        SnapshotRestoreRepository(restore), context,
    )
}
