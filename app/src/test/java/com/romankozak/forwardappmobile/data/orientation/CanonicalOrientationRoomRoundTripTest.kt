package com.romankozak.forwardappmobile.data.orientation

import com.romankozak.forwardappmobile.sync.WifiSnapshotMeasurement
import com.romankozak.forwardappmobile.sync.WifiSnapshotPhase
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.gson.Gson
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.LegacySubjectMappingEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.ManagedSubjectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationAssessmentEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationAssessmentRevisionEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationScoringOverrideEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.toWorkspaceSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.withoutEmbeddedWorkspaceTopology
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.data.workspace.WorkspaceDao
import com.romankozak.forwardappmobile.shared.core.models.orientation.WorkspaceProvenance
import com.romankozak.forwardappmobile.shared.core.models.orientation.emptyApplicableAssessment
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CanonicalOrientationRoomRoundTripTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val gson = Gson()

    @Test
    fun `canonical payload survives json and clean Room restore`() = runBlocking {
        val first = database()
        val second = database()
        try {
            first.orientationDao().storeCanonicalPayload(
                payload(version = 1, deleted = false),
                merge = false,
                workspaceDao = first.workspaceDao(),
                validateEmbeddedWorkspaceTopology = false,
            )
            val exported = first.orientationDao().exportBundle(first.workspaceDao())
            val decoded = gson.fromJson(gson.toJson(exported), SnapshotBundle::class.java)

            second.orientationDao().storeCanonicalPayload(
                decoded,
                merge = false,
                workspaceDao = second.workspaceDao(),
                validateEmbeddedWorkspaceTopology = false,
            )

            assertEquals(first.orientationDao().getAllManagedSubjects(), second.orientationDao().getAllManagedSubjects())
            assertEquals(first.workspaceDao().getAll(), second.workspaceDao().getAll())
            assertEquals(first.orientationDao().getAllAssessments(), second.orientationDao().getAllAssessments())
            assertEquals(first.orientationDao().getAllScoringOverrides(), second.orientationDao().getAllScoringOverrides())
            assertEquals(first.orientationDao().getAllLegacyMappings(), second.orientationDao().getAllLegacyMappings())
        } finally {
            first.close()
            second.close()
        }
    }

    @Test
    fun `schema 151 Workspace JSON without provenance restores as Context-backed`() = runBlocking {
        val database = database()
        try {
            val legacyJson =
                gson.toJsonTree(payload(version = 1, deleted = false)).asJsonObject
            val legacyWorkspaceJson =
                legacyJson.getAsJsonArray("workspaces")[0].asJsonObject
            legacyWorkspaceJson.remove("provenance")
            legacyWorkspaceJson.remove("sourceContextId")
            val decoded = gson.fromJson(legacyJson, SnapshotBundle::class.java)

            database.orientationDao().storeCanonicalPayload(
                decoded,
                merge = false,
                workspaceDao = database.workspaceDao(),
                validateEmbeddedWorkspaceTopology = true,
            )

            val workspace = database.workspaceDao().getById("workspace")
            assertEquals(WorkspaceProvenance.CONTEXT_BACKED.name, workspace?.provenance)
            assertEquals("workspace", workspace?.sourceContextId)
        } finally {
            database.close()
        }
    }

    @Test
    fun `repeated merge cannot resurrect a higher version tombstone`() = runBlocking {
        val database = database()
        try {
            database.orientationDao().storeCanonicalPayload(
                payload(version = 1, deleted = false),
                merge = true,
                workspaceDao = database.workspaceDao(),
                validateEmbeddedWorkspaceTopology = false,
            )
            database.orientationDao().storeCanonicalPayload(
                payload(version = 2, deleted = true),
                merge = true,
                workspaceDao = database.workspaceDao(),
                validateEmbeddedWorkspaceTopology = false,
            )
            database.orientationDao().storeCanonicalPayload(
                payload(version = 1, deleted = false),
                merge = true,
                workspaceDao = database.workspaceDao(),
                validateEmbeddedWorkspaceTopology = false,
            )

            val subject = database.orientationDao().getManagedSubject(SUBJECT_ID)
            assertEquals(2L, subject?.version)
            assertTrue(subject?.isDeleted == true)
            val workspace = database.workspaceDao().getById("workspace")
            assertEquals(2L, workspace?.version)
            assertTrue(workspace?.isDeleted == true)
        } finally {
            database.close()
        }
    }

    @Test fun indexedWifiMatchesDtoWinnersAndRollsBackLateFailure() = runBlocking {
        val first = database()
        val second = database()
        val file = java.io.File.createTempFile("staged-parity", ".json", context.cacheDir)
        try {
            val seed = payload(1, false).copy(legacySubjectMappings = emptyList(), workspaces = emptyList())
            val current = seed.orientationAssessments!!.single()
            val revision = seed.orientationAssessmentRevisions!!.single()
            val incoming = seed.copy(
                orientationAssessments = listOf(current.copy(isDeleted = true, version = 3)) +
                    List(68) { current } + current.copy(version = 2),
                orientationAssessmentRevisions = listOf(revision.copy(version = 3)) +
                    List(100) { revision } + revision.copy(version = 2),
            )
            for (db in listOf(first, second)) {
                db.orientationDao().storeCanonicalPayload(seed, true, db.workspaceDao(), false)
            }
            first.orientationDao().storeCanonicalPayload(incoming, true, first.workspaceDao(), false)
            file.writeText(gson.toJson(com.romankozak.forwardappmobile.core.data.models.sync.FullAppBackup(snapshotBundle = incoming)))
            val full = io.mockk.mockk<com.romankozak.forwardappmobile.sync.datasource.FullBackupLocalDataSource>()
            var preparations = 0
            io.mockk.coEvery { full.prepareCanonicalSnapshotState() } coAnswers {
                if (++preparations == 2) {
                    assertEquals(2L, second.orientationDao().getAllAssessmentRevisions().single().version)
                    error("late fixture conflict")
                }
            }
            val repository = com.romankozak.forwardappmobile.sync.MergeRepository(
                com.romankozak.forwardappmobile.core.sync.createRoomMergeSubject(second), full, io.mockk.mockk(),
            )
            val service = com.romankozak.forwardappmobile.sync.SyncFileService(
                io.mockk.mockk(), full, repository, io.mockk.mockk(), io.mockk.mockk(), context,
            )
            assertEquals("late fixture conflict", service.importWifiBackupFile(file, true).exceptionOrNull()?.message)
            assertEquals(listOf(revision), second.orientationDao().getAllAssessmentRevisions())
            assertEquals(listOf(current), second.orientationDao().getAllAssessments())
            // A locally present revision cannot repair missing closure in the incoming envelope.
            val missing = incoming.copy(orientationAssessmentRevisions = emptyList())
            file.writeText(gson.toJson(com.romankozak.forwardappmobile.core.data.models.sync.FullAppBackup(snapshotBundle = missing)))
            assertTrue(service.importWifiBackupFile(file, false).isFailure)
            assertEquals(listOf(current), second.orientationDao().getAllAssessments())
            file.writeText(gson.toJson(com.romankozak.forwardappmobile.core.data.models.sync.FullAppBackup(snapshotBundle = incoming)))
            val measurements = mutableListOf<WifiSnapshotMeasurement>()
            service.importWifiBackupFile(file, false) { measurements.add(it) }.getOrThrow()
            val merge = measurements.single { it.phase == WifiSnapshotPhase.MERGE }
            assertEquals(
                mapOf(
                    "assessmentRows" to 70L, "revisionRows" to 102L,
                    "assessmentLookupBatches" to 2L, "revisionLookupBatches" to 2L,
                    "assessmentWinners" to 2L, "revisionWinners" to 2L,
                ),
                merge.mergeCounts,
            )
            val operations = requireNotNull(merge.mergeOperationMillis)
            assertTrue(requireNotNull(operations["orientationPayload"]) >= requireNotNull(operations["orientationValidation"]))
            assertTrue("assessmentFreshness" in operations)
            assertTrue("assessmentRevisionReplay" in operations)
            assertTrue("currentAssessmentReplay" in operations)
            assertEquals(first.orientationDao().getAllAssessments(), second.orientationDao().getAllAssessments())
            assertEquals(first.orientationDao().getAllAssessmentRevisions(), second.orientationDao().getAllAssessmentRevisions())
        } finally {
            file.delete()
            first.close()
            second.close()
        }
    }

    private fun database() =
        Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

    private fun payload(version: Long, deleted: Boolean): SnapshotBundle {
        val updatedAt = version * 100
        val assessment = emptyApplicableAssessment()
        return SnapshotBundle(
            managedSubjects =
                listOf(
                    ManagedSubjectEntity(
                        id = SUBJECT_ID,
                        subjectType = "ORIENTATION",
                        title = "Goal",
                        description = null,
                        createdAt = 10,
                        updatedAt = updatedAt,
                        syncedAt = null,
                        isDeleted = deleted,
                        version = version,
                    ),
                ),
            orientations = listOf(OrientationEntity(SUBJECT_ID, "GOAL", null, "UNSET")),
            aspects = emptyList(),
            workspaces =
                listOf(
                    WorkspaceEntity(
                        id = "workspace",
                        nameOverride = "Workspace",
                        descriptionOverride = null,
                        roleCode = null,
                        createdAt = 10L,
                        updatedAt = updatedAt,
                        syncedAt = null,
                        isDeleted = deleted,
                        version = version,
                        provenance = WorkspaceProvenance.CANONICAL_ONLY.name,
                        sourceContextId = null,
                    )
                        .toWorkspaceSnapshot()
                        .withoutEmbeddedWorkspaceTopology(),
                ),
            orientationAssessments = listOf(assessmentEntity(version, updatedAt, deleted)),
            orientationAssessmentRevisions =
                listOf(
                    OrientationAssessmentRevisionEntity(
                        id = REVISION_ID,
                        orientationId = SUBJECT_ID,
                        effectiveFrom = updatedAt,
                        recordedAt = updatedAt,
                        source = "MIGRATION",
                        reason = null,
                        assessmentJson = gson.toJson(assessment),
                        createdAt = 10,
                        updatedAt = updatedAt,
                        syncedAt = null,
                        isDeleted = deleted,
                        version = version,
                    ),
                ),
            orientationScoringOverrides =
                listOf(
                    OrientationScoringOverrideEntity(
                        orientationId = SUBJECT_ID,
                        policyId = "orientation-default",
                        policyVersion = 1,
                        formulaVersion = 1,
                        importanceCoordinate = 2.5f,
                        impactCoordinate = 11f,
                        effortWeight = 1.2f,
                        costWeight = null,
                        riskWeight = null,
                        createdAt = 10,
                        updatedAt = updatedAt,
                        syncedAt = null,
                        isDeleted = deleted,
                        version = version,
                    ),
                ),
            legacySubjectMappings =
                listOf(
                    LegacySubjectMappingEntity(
                        id = SUBJECT_ID,
                        sourceType = "GOAL",
                        sourceId = "legacy-goal",
                        subjectId = SUBJECT_ID,
                        migrationVersion = 1,
                        state = "MATERIALIZED",
                        createdAt = 10,
                        updatedAt = updatedAt,
                        syncedAt = null,
                        isDeleted = deleted,
                        version = version,
                    ),
                ),
            orientationRelations = emptyList(),
            aspectOrientationRefs = emptyList(),
            workspaceBindings = emptyList(),
            workspaceCapabilityInstances = emptyList(),
            savedOrientationViews = emptyList(),
        )
    }

    private fun assessmentEntity(version: Long, updatedAt: Long, deleted: Boolean) =
        OrientationAssessmentEntity(
            orientationId = SUBJECT_ID,
            revisionId = REVISION_ID,
            importanceValue = null,
            importanceOrigin = "UNSET",
            impactValue = null,
            impactOrigin = "UNSET",
            breadthValue = null,
            breadthOrigin = "UNSET",
            expectedSpanValue = null,
            expectedSpanOrigin = "UNSET",
            targetWindowValue = null,
            targetWindowOrigin = "UNSET",
            attentionTierValue = null,
            attentionTierOrigin = "UNSET",
            commitmentValue = null,
            commitmentOrigin = "UNSET",
            confidenceValue = null,
            confidenceOrigin = "UNSET",
            provenanceJson = "[]",
            createdAt = 10,
            updatedAt = updatedAt,
            syncedAt = null,
            isDeleted = deleted,
            version = version,
        )

    private suspend fun OrientationDao.exportBundle(workspaceDao: WorkspaceDao) =
        SnapshotBundle(
            managedSubjects = getAllManagedSubjects(),
            orientations = getAllOrientations(),
            aspects = getAllAspects(),
            orientationAssessments = getAllAssessments(),
            orientationAssessmentRevisions = getAllAssessmentRevisions(),
            orientationScoringOverrides = getAllScoringOverrides(),
            legacySubjectMappings = getAllLegacyMappings(),
            orientationRelations = getAllOrientationRelations(),
            aspectOrientationRefs = getAllAspectOrientationRefs(),
            workspaces =
                workspaceDao.getAll().map {
                    it.toWorkspaceSnapshot().withoutEmbeddedWorkspaceTopology()
                },
            workspaceBindings = getAllWorkspaceBindings(),
            workspaceCapabilityInstances = getAllWorkspaceCapabilities(),
            savedOrientationViews = getAllSavedViews(),
        )

    companion object {
        private const val SUBJECT_ID = "subject"
        private const val REVISION_ID = "revision"
    }
}
