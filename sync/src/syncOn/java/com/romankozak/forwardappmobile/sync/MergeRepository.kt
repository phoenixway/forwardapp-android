// sync/src/main/java/com/romankozak/forwardappmobile/sync/MergeRepository.kt
package com.romankozak.forwardappmobile.sync

import android.util.Log
import com.google.gson.GsonBuilder
import com.romankozak.forwardappmobile.core.data.models.sync.*
import com.romankozak.forwardappmobile.sync.datasource.FullBackupLocalDataSource
import com.romankozak.forwardappmobile.sync.datasource.SnapshotMergeStep
import com.romankozak.forwardappmobile.sync.datasource.markSnapshotMergeStep
import javax.inject.Inject
import javax.inject.Singleton
import timber.log.Timber

@Singleton
class MergeRepository @Inject constructor(
    private val mergeLocalDataSource: com.romankozak.forwardappmobile.sync.datasource.MergeLocalDataSource,
    private val fullBackupLocalDataSource: FullBackupLocalDataSource,
    private val logicHelper: SyncLogicHelper,
) {
    private val TAG = "MergeRepository"
    private val gson = GsonBuilder()
        .registerTypeAdapterFactory(com.romankozak.forwardappmobile.core.data.models.sync.SubjectConversionSnapshotAdapter())
        .registerTypeAdapter(Long::class.java, LongDeserializer())
        .create()

    suspend fun createSyncReport(jsonString: String): SyncReport {
        val backup =
            gson.fromJson(
                sanitizeIncomingBackupJson(jsonString),
                FullAppBackup::class.java,
            )
        val snapshot =
            backup.snapshotBundle
                ?: throw IllegalArgumentException(
                    "Canonical snapshotBundle section is required.",
                )
        return createSyncReport(snapshot)
    }

    // У MergeRepository.kt додайте ці "проксі" методи:

    /**
     * Застосовує схвалені зміни до локальної бази даних.
     */
    suspend fun applyChanges(approvedChanges: List<SyncChange>) {
        mergeLocalDataSource.applyChanges(approvedChanges)
    }

    suspend fun createBackupDiff(incoming: SnapshotBundle): BackupDiff {
        val local = fullBackupLocalDataSource.loadFullSnapshotBundle()
        val incomingExecutionLogs =
            incoming.projectCanonicalExecutionLogsForSelectiveImportPreview()
        val localExecutionLogs =
            local.projectCanonicalExecutionLogsForSelectiveImportPreview()

        return BackupDiff(
            projects =
                logicHelper.diffEntities(
                    incoming.workspaces.orEmpty(),
                    local.workspaces.orEmpty(),
                    { workspace -> workspace.id },
                    { workspace -> workspace.version },
                    { workspace -> workspace.updatedAt },
                ),
            goals = logicHelper.diffEntities(incoming.goals, local.goals, { goal -> goal.id }, { goal -> goal.version }, { goal -> goal.updatedAt }),
            backlogItems = logicHelper.diffEntities(incoming.backlogItems, local.backlogItems, { item -> item.id }, { item -> item.version }, { item -> item.updatedAt }),
            documents = logicHelper.diffEntities(incoming.documents, local.documents, { doc -> doc.id }, { doc -> doc.version }, { doc -> doc.updatedAt }),
            musicNotes = logicHelper.diffEntities(incoming.musicNotes, local.musicNotes, { note -> note.id }, { note -> note.version }, { note -> note.updatedAt }),
            attachments = logicHelper.diffEntities(incoming.attachments, local.attachments, { attachment -> attachment.id }, { attachment -> attachment.version }, { attachment -> attachment.updatedAt }),
            contextLogs =
                logicHelper.diffEntities(
                    incomingExecutionLogs,
                    localExecutionLogs,
                    { log -> log.id },
                    { log -> log.version },
                    { log -> log.updatedAt },
                ),
            // Legacy DayThemeDocuments are compatibility input only and are excluded from modern diff authority.
            tacticalMissions = logicHelper.diffEntities(incoming.tacticalMissions, local.tacticalMissions, { it.id.toString() }, { it.version }, { it.updatedAt ?: it.createdAt }),
            tacticalIterations = logicHelper.diffEntities(incoming.tacticalIterations, local.tacticalIterations, { it.id }, { it.version }, { it.updatedAt ?: it.createdAt }),
            missionStreams = logicHelper.diffEntities(incoming.missionStreams, local.missionStreams, { it.id }, { it.version }, { it.updatedAt ?: it.createdAt }),
            tacticalActivitySlots = logicHelper.diffEntities(incoming.tacticalActivitySlots, local.tacticalActivitySlots, { it.id }, { it.version }, { it.updatedAt ?: it.createdAt }),
            arcQuests = logicHelper.diffEntities(incoming.arcQuests, local.arcQuests, { it.id }, { it.version }, { it.updatedAt ?: it.createdAt }),
        )
    }

    suspend fun createSyncReport(bundle: SnapshotBundle): SyncReport {
        val localBundle = fullBackupLocalDataSource.loadFullSnapshotBundle()
        val changes = mutableListOf<SyncChange>()

        // Helper function to add changes
        fun <T> addChanges(incomingList: List<T>, localMap: Map<String, T>, idSelector: (T) -> String, nameSelector: (T) -> String, typeName: String, versionSelector: (T) -> Long, updatedSelector: (T) -> Long) {
            incomingList.forEach { incoming ->
                val local = localMap[idSelector(incoming)]
                if (local == null) {
                    changes.add(SyncChange(ChangeType.Add, typeName, idSelector(incoming), "Новий $typeName: ${nameSelector(incoming)}", entity = incoming as Any))
                } else if (versionSelector(incoming) > versionSelector(local) || (versionSelector(incoming) == versionSelector(local) && updatedSelector(incoming) > updatedSelector(local))) {
                    changes.add(SyncChange(ChangeType.Update, typeName, idSelector(incoming), "Оновлено $typeName: ${nameSelector(incoming)}", entity = incoming as Any))
                }
            }
        }

        // Context-shaped transport is no longer an approval-sync mutation
        // authority after the Context Big Cut. Canonical SnapshotBundle ingress
        // must use applySnapshotBundle()/applySelectiveSnapshotBundle(), while
        // historical Context evidence remains Restore-only compatibility input.
        addChanges(bundle.goals, localBundle.goals.associateBy { goal -> goal.id }, { goal -> goal.id }, { goal -> goal.text }, "Ціль", { goal -> goal.version }, { goal -> goal.updatedAt })

        return SyncReport(changes)
    }

    internal suspend fun applyIndexedSnapshot(bundle: SnapshotBundle) =
        mergeLocalDataSource.applyIndexedSnapshot(bundle, fullBackupLocalDataSource::prepareCanonicalSnapshotState)

    suspend fun applyServerChanges(bundle: SnapshotBundle): Result<Unit> {
        val startedAt = System.nanoTime()
        return try {
            markSnapshotMergeStep(SnapshotMergeStep.PREPARE)
            fullBackupLocalDataSource.prepareCanonicalSnapshotState()
            Timber.tag("DaySyncImport").d("merge incoming plans=${bundle.dayPlans.size} tasks=${bundle.dayTasks.size} focus=${bundle.dayFocusItems.size}")
            markSnapshotMergeStep(SnapshotMergeStep.VALIDATE_AND_PLAN)
            mergeLocalDataSource.applySnapshotBundle(bundle)
            markSnapshotMergeStep(SnapshotMergeStep.FINALIZE)
            fullBackupLocalDataSource.prepareCanonicalSnapshotState()
            Timber.tag("DaySyncImport").d("merge complete elapsedMillis=${(System.nanoTime() - startedAt) / 1_000_000L}")
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to apply server changes from snapshot", e)
            Log.e("DaySyncImport", "merge failed ${e.message}", e)
            Result.failure(e)
        }
    }

    suspend fun importSelectedSnapshotBundle(bundle: SnapshotBundle): Result<String> {
        return try {
            mergeLocalDataSource.applySelectiveSnapshotBundle(bundle)
            Result.success("Вибрані snapshot-дані успішно імпортовано")
        } catch (e: Exception) {
            Log.e(TAG, "Selective snapshot import failed", e)
            Result.failure(e)
        }
    }

    private fun sanitizeIncomingBackupJson(rawJson: String): String {
        requireNoLegacyTaskRecurrenceV1(rawJson)
        return rawJson.replace(
            Regex("\"experimentalCapabilityIds\"\\s*:\\s*null"),
            "\"experimentalCapabilityIds\":[]",
        )
    }
}
