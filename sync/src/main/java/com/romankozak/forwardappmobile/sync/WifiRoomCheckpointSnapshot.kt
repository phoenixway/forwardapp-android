package com.romankozak.forwardappmobile.sync

import com.google.gson.GsonBuilder
import com.romankozak.forwardappmobile.core.data.models.sync.COMPOSITION_PLANNING_FORMAT_VERSION
import com.romankozak.forwardappmobile.core.data.models.sync.SettingsContent
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.SubjectConversionSnapshotAdapter
import com.romankozak.forwardappmobile.sync.datasource.FullBackupLocalDataSource
import com.romankozak.forwardappmobile.sync.datasource.MergeLocalDataSource
import java.io.File
import java.io.RandomAccessFile

/** Both data sources belong to the caller's Room database. Its transaction owns the cut or receipt. */
class WifiRoomCheckpointSnapshot(
    private val source: FullBackupLocalDataSource,
    private val target: MergeLocalDataSource,
) {
    private val reader = GsonBuilder().registerTypeAdapter(Long::class.java, LongDeserializer()).create()
    private val writer = WifiSnapshotEnvelopeWriter(
        reader.newBuilder().registerTypeAdapterFactory(SubjectConversionSnapshotAdapter()).create(),
    )

    suspend fun write(file: File, validateSource: (SnapshotBundle) -> Unit = {}) {
        writer.write(file.wifiSnapshotWriter(), SettingsContent(emptyMap())) { emit ->
            source.withFullWifiSnapshot { base, day ->
                // A Room receipt cannot attest a separate DataStore write.
                val snapshot = base.copy(dayManagementRuntimeState = null)
                requireOwnerCoverage(snapshot)
                validateSource(snapshot)
                emit(snapshot, day)
            }
        }
        requireWifiSnapshotSize(file.length())
        file.bufferedReader().use(::verifyWifiSnapshotWire)
    }

    /** Keep the index alive through promotion, but open the Room writer only after decoding. */
    suspend fun <T> withPreparedMerge(
        file: File,
        validate: suspend (SnapshotBundle) -> Unit,
        commit: suspend (suspend () -> Unit) -> T,
    ): T {
        requireWifiSnapshotSize(file.length())
        return RandomAccessFile(file, "r").use { input ->
            withPreparedWifiIndex(file, requireNotNull(file.parentFile), onMeasurement = null, prepare = { index ->
                // Default-empty lists would otherwise turn an omitted stream into a valid receipt.
                for (name in listOf("attachments", "linkItemEntities", "checklists", "checklistItems",
                    "documents", "musicNotes", "scripts", "notes", "goals",
                    "tacticalMissions", "tacticalMissionAttachments", "tacticalIterations", "missionStreams",
                    "tacticalActivitySlots", "arcQuests")) {
                    require(index.field(name)?.leadingToken == '[') { "Missing checkpoint array: $name" }
                }
                decodeIndexedAssessmentEnvelope(file, input, index, reader)
            }) { snapshot ->
                requireOwnerCoverage(snapshot)
                commit {
                    validate(snapshot)
                    target.applyRoomCheckpoint(snapshot, source::prepareCanonicalSnapshotState)
                }
            }
        }
    }

    private fun requireOwnerCoverage(snapshot: SnapshotBundle) {
        require(snapshot.planningFormatVersion == COMPOSITION_PLANNING_FORMAT_VERSION &&
            snapshot.planningScopes != null && snapshot.planningCommitments != null &&
            snapshot.planningReferences != null && snapshot.planningCommitmentRelations != null &&
            snapshot.dayPlanningScopeExtensions != null && snapshot.tacticalPlanningScopeExtensions != null &&
            snapshot.strategicPlanningScopeExtensions != null && snapshot.themeDefinitions != null &&
            snapshot.dayThemes != null && snapshot.dayThemeAssignmentDocuments != null) {
            "Incomplete Day or Planning checkpoint snapshot"
        }
        // Legacy imports may omit additive streams. A negotiated full receipt
        // advances past changes to these tables, so even empty lists must be present.
        require(snapshot.managedSubjects != null && snapshot.orientations != null && snapshot.aspects != null &&
            snapshot.orientationAssessments != null && snapshot.orientationAssessmentRevisions != null &&
            snapshot.orientationScoringOverrides != null && snapshot.legacySubjectMappings != null &&
            snapshot.orientationRelations != null && snapshot.aspectOrientationRefs != null &&
            snapshot.savedOrientationViews != null && snapshot.managedSubjectTagRefs != null &&
            snapshot.managedSubjectConversions != null) { "Incomplete semantic checkpoint snapshot" }
        require(snapshot.canonicalExecutionLogs != null && snapshot.workspaceConnections != null &&
            snapshot.workspaceBacklogEntries != null && snapshot.workspaceProblems != null &&
            snapshot.workspaceProblemWorkspaceRefs != null && snapshot.workspaceProblemAttachmentRefs != null) {
            "Incomplete Workspace content checkpoint snapshot"
        }
        require(snapshot.dayManagementRuntimeState == null && snapshot.workspaces != null &&
            snapshot.workspacePresentationPreferences != null && snapshot.workspaceTagRefs != null &&
            snapshot.workspaceBindings != null && snapshot.workspaceCapabilityInstances != null &&
            snapshot.workspaceInboxRecords != null && snapshot.workspaceDirectionEntries != null &&
            snapshot.hierarchyPlacements != null &&
            snapshot.hierarchyPlacementLinkedAppearances != null && snapshot.hierarchyPlacementGroupScopes != null &&
            snapshot.bigPicturePresentation != null) { "Incomplete Room checkpoint snapshot" }
    }
}
