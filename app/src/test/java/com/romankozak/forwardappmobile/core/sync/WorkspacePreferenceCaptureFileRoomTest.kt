package com.romankozak.forwardappmobile.core.sync

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.google.gson.GsonBuilder
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.sync.*
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSnapshot
import com.romankozak.forwardappmobile.data.database.HIERARCHY_ESTABLISHMENT_FRESH_DATABASE_CALLBACK
import com.romankozak.forwardappmobile.data.database.MIGRATION_207_208
import com.romankozak.forwardappmobile.data.hierarchy.CanonicalHierarchyMigrationFixtureHarness
import com.romankozak.forwardappmobile.data.workspace.WorkspacePresentationPreferencesRepository
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.sync.SnapshotRestoreRepository
import com.romankozak.forwardappmobile.sync.SyncFileService
import com.romankozak.forwardappmobile.sync.datasource.FullBackupLocalDataSource
import io.mockk.coVerify
import io.mockk.mockk
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WorkspacePreferenceCaptureFileRoomTest {
    @get:Rule val temp = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val name = "capture-${UUID.randomUUID()}"
    private val original = WorkspaceEntity("original", "Original", null, null, 1, 1, null, false, 1, "STANDALONE", null)
    private val restored = original.copy(id = "restored")
    private val restoredPreference = WorkspacePresentationPreferencesSnapshot(restored.id, "LIST", true, false, 3, 7, 2)
    private val settings = mapOf("theme" to "test")

    @After fun cleanup() { context.deleteDatabase(name) }

    @Test fun freshInstallKeepsItsGenerationHistoryAndTriggersAcrossOpens() = runBlocking {
        val generation = withOpenDatabase { db ->
            seedOriginal(db)
            capture(db).generation()
        }
        withOpenDatabase { db ->
            val journal = capture(db)
            assertEquals(generation, journal.generation())
            assertEquals("OLD", journal.entries().single().image.defaultViewModeName)
            repository(db).setShowCheckboxes(original.id, true, 18)
        }
        withOpenDatabase { db ->
            assertEquals(generation, capture(db).generation())
            assertEquals(listOf(false, true), capture(db).entries().map { it.image.showCheckboxes })
        }
    }

    @Test fun upgradeFrom207PreservesBaselineAndCapturesOnlySubsequentWrites() = runBlocking {
        CanonicalHierarchyMigrationFixtureHarness(context).createFromExportedSchema(name, 207) { sql ->
            sql.execSQL("INSERT INTO workspaces(id, createdAt, updatedAt, isDeleted, version, provenance) VALUES ('original',1,1,0,1,'STANDALONE')")
            sql.execSQL("INSERT INTO workspace_presentation_preferences(workspaceId, createdAt, updatedAt, version, defaultViewModeName) VALUES ('original',2,2,1,'BEFORE')")
        }
        val generation = withOpenDatabase { db ->
            val journal = capture(db)
            assertEquals(208, db.openHelper.readableDatabase.version)
            assertEquals("BEFORE", db.workspacePresentationPreferencesDao().getAll().single().defaultViewModeName)
            assertTrue(journal.entries().isEmpty())
            repository(db).setDefaultViewMode(original.id, "AFTER", 20)
            journal.generation()
        }
        withOpenDatabase { db ->
            assertEquals(generation, capture(db).generation())
            assertEquals(db.workspacePresentationPreferencesDao().getAll().single().toTransportSnapshot(), capture(db).entries().single().image)
            assertEquals(2L, capture(db).entries().single().image.version)
        }
    }

    @Test fun jsonRestoreRollsBackLateFailureAndRotatesGenerationOnlyOnSuccess() = runBlocking {
        val file = temp.newFile("workspace.json")
        val bundle = SnapshotBundle(
            version = 2,
            workspaces = listOf(restored.toWorkspaceSnapshot().withoutEmbeddedWorkspaceTopology()),
            workspacePresentationPreferences = listOf(restoredPreference),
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
        val uri = Uri.fromFile(file).toString()
        val local = mockk<FullBackupLocalDataSource>(relaxed = true)
        val (oldGeneration, oldEntries) = withOpenDatabase { db ->
            seedOriginal(db)
            val generation = capture(db).generation()
            val entries = capture(db).entries()
            val failure = fileService(db, local, failLate = true).importFullBackupFromFile(uri).exceptionOrNull()
            assertEquals("injected failure after generation rotation", failure?.message)
            coVerify(exactly = 0) { local.restoreSettings(any()) }
            generation to entries
        }
        withOpenDatabase { db ->
            assertEquals(oldGeneration, capture(db).generation())
            assertEquals(oldEntries, capture(db).entries())
            assertEquals(oldEntries.single().image, db.workspacePresentationPreferencesDao().getAll().single().toTransportSnapshot())
            assertNull(db.workspaceDao().getById(restored.id))
            fileService(db, local, failLate = false).importFullBackupFromFile(uri).getOrThrow()
            coVerify(exactly = 1) { local.restoreSettings(settings) }
        }
        withOpenDatabase { db ->
            val journal = capture(db)
            assertNotEquals(oldGeneration, journal.generation())
            assertTrue(journal.entries().isEmpty())
            assertNull(db.workspaceDao().getById(original.id))
            assertEquals(restoredPreference, db.workspacePresentationPreferencesDao().getAll().single().toTransportSnapshot())
            repository(db).setShowCheckboxes(restored.id, true, 25)
            assertEquals(restoredPreference.version + 1, journal.entries().single().image.version)
        }
    }

    private inline fun <T> withOpenDatabase(block: (AppDatabase) -> T): T {
        val db = open()
        return try {
            block(db)
        } finally {
            db.close()
        }
    }

    private fun open(): AppDatabase {
        // Install the prototype using the two distinct entry points available to a future rollout.
        val fresh = object : RoomDatabase.Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) = install(db)
        }
        val upgrade = object : Migration(207, 208) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_207_208.migrate(db)
                install(db)
            }
        }
        return Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addCallback(HIERARCHY_ESTABLISHMENT_FRESH_DATABASE_CALLBACK)
            .addCallback(fresh).addMigrations(upgrade).allowMainThreadQueries().build()
    }

    private fun install(sql: SupportSQLiteDatabase) =
        WorkspacePreferenceCapture(sql).install(UUID.randomUUID().toString())

    private fun capture(db: AppDatabase) = WorkspacePreferenceCapture(db.openHelper.writableDatabase)

    private fun repository(db: AppDatabase) =
        WorkspacePresentationPreferencesRepository(db, db.workspaceDao(), db.workspacePresentationPreferencesDao())

    private suspend fun seedOriginal(db: AppDatabase) {
        db.workspaceDao().upsert(listOf(original))
        repository(db).setDefaultViewMode(original.id, "OLD", 10)
    }

    private fun fileService(db: AppDatabase, local: FullBackupLocalDataSource, failLate: Boolean): SyncFileService {
        val journal = capture(db)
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
}
