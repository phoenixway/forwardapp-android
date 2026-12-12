package com.romankozak.forwardappmobile.core.sync

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.sync.*
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSnapshot
import com.romankozak.forwardappmobile.data.database.HIERARCHY_ESTABLISHMENT_FRESH_DATABASE_CALLBACK
import com.romankozak.forwardappmobile.data.database.ALL_MIGRATIONS
import com.romankozak.forwardappmobile.data.database.WORKSPACE_PREFERENCE_CAPTURE_FRESH_DATABASE_CALLBACK
import com.romankozak.forwardappmobile.data.hierarchy.CanonicalHierarchyMigrationFixtureHarness
import com.romankozak.forwardappmobile.data.workspace.WorkspacePresentationPreferencesRepository
import com.romankozak.forwardappmobile.database.AppDatabase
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

    @Test fun upgradeFrom209CapturesLocalAndRemoteWinnersOnceAcrossReopen() = runBlocking {
        CanonicalHierarchyMigrationFixtureHarness(context).createFromExportedSchema(name, 209) { sql ->
            sql.execSQL("INSERT INTO workspaces(id, createdAt, updatedAt, isDeleted, version, provenance) VALUES ('original',1,1,0,1,'STANDALONE')")
            sql.execSQL("INSERT INTO workspace_presentation_preferences(workspaceId, createdAt, updatedAt, version, defaultViewModeName) VALUES ('original',2,2,1,'BEFORE')")
        }
        val generation = withOpenDatabase { db ->
            val journal = capture(db)
            assertEquals(211, db.openHelper.readableDatabase.version)
            db.openHelper.readableDatabase.query("SELECT count(*) FROM workspace_preference_conflicts").use {
                assertTrue(it.moveToFirst())
                assertEquals(0, it.getInt(0))
            }
            assertEquals("BEFORE", db.workspacePresentationPreferencesDao().getAll().single().defaultViewModeName)
            assertTrue(journal.entries().isEmpty())
            repository(db).setDefaultViewMode(original.id, "AFTER", 20)
            val local = db.workspacePresentationPreferencesDao().getAll().single().toTransportSnapshot()
            val remote = local.copy(version = local.version + 1, updatedAt = 24, showCheckboxes = true)
            db.withTransaction {
                db.mergeWorkspacePresentationPreferences(listOf(remote))
            }
            db.withTransaction {
                db.mergeWorkspacePresentationPreferences(listOf(remote))
                db.mergeWorkspacePresentationPreferences(listOf(local))
                db.workspacePresentationPreferencesDao().markSyncedIfVersionMatches(original.id, remote.version, 25)
            }
            journal.generation()
        }
        withOpenDatabase { db ->
            assertEquals(generation, capture(db).generation())
            assertEquals(db.workspacePresentationPreferencesDao().getAll().single().toTransportSnapshot(), capture(db).entries().last().image)
            assertEquals(listOf(2L, 3L), capture(db).entries().map { it.image.version })
        }
    }

    @Test fun upgradeOfPopulated210JournalStartsSharedCoverageAtExistingHead() = runBlocking {
        CanonicalHierarchyMigrationFixtureHarness(context).createFromExportedSchema(name, 210) { sql ->
            // Room's exported entity schema excludes the local journal installed by the 210 callback.
            WorkspacePreferenceCaptureStore(sql).install("preference-only")
            sql.execSQL("INSERT INTO workspaces(id,createdAt,updatedAt,isDeleted,version,provenance) VALUES ('original',1,1,0,1,'STANDALONE')")
            sql.execSQL("INSERT INTO workspace_presentation_preferences(workspaceId,createdAt,updatedAt,version) VALUES ('original',2,2,1)")
        }
        withOpenDatabase { db ->
            val sql = db.openHelper.writableDatabase
            val journal = WorkspacePreferenceJournal(sql)
            val start = journal.window()
            assertNotEquals("preference-only", start.generation)
            assertEquals(1L, start.head)
            assertEquals(start.head, start.floor)
            assertTrue(capture(db).entries().isEmpty())
            assertTrue(runCatching { journal.preferenceOnlyWindow() }.isFailure)
            val owner = requireNotNull(db.workspaceDao().getById(original.id))
            db.withTransaction {
                db.workspaceDao().upsert(listOf(owner.copy(nameOverride = "Edited", version = 2)))
                repository(db).setDefaultViewMode(original.id, "LIST", 10)
            }
            val deleted = owner.copy(nameOverride = "Edited", isDeleted = true, version = 3)
            db.workspaceDao().upsert(listOf(deleted))
            db.workspaceDao().upsert(listOf(deleted.copy(syncedAt = 11)))
            sql.query("SELECT sequence, nameOverride, isDeleted, removed FROM workspace_changes ORDER BY sequence").use {
                assertTrue(it.moveToFirst())
                assertEquals(2L, it.getLong(0))
                assertEquals("Edited", it.getString(1))
                assertEquals(0, it.getInt(2))
                assertTrue(it.moveToNext())
                assertEquals(4L, it.getLong(0))
                assertEquals(1, it.getInt(2))
                assertEquals(0, it.getInt(3))
                assertFalse(it.moveToNext())
            }
            assertEquals(3L, capture(db).entries().single().sequence)
            assertEquals(4L, journal.window().head)
        }
    }

    @Test fun interleavedWritesRetainOneWindowAndRollbackTogether() = runBlocking {
        withOpenDatabase { db ->
            seedOriginal(db)
            val sql = db.openHelper.writableDatabase
            val journal = WorkspacePreferenceJournal(sql)
            fun editBoth() {
                sql.execSQL("UPDATE workspaces SET version = version + 1 WHERE id = 'original'")
                sql.execSQL("UPDATE workspace_presentation_preferences SET version = version + 1 WHERE workspaceId = 'original'")
            }
            db.withTransaction { repeat(128) { editBoth() } }
            val boundary = journal.window()
            assertEquals(258L, boundary.head)
            assertEquals(2L, boundary.floor)
            sql.query("SELECT sequence FROM workspace_changes UNION ALL SELECT sequence FROM preference_changes ORDER BY sequence").use { rows ->
                for (sequence in 3L..258L) {
                    assertTrue(rows.moveToNext())
                    assertEquals(sequence, rows.getLong(0))
                }
                assertFalse(rows.moveToNext())
            }
            val failure = runCatching { db.withTransaction { editBoth(); error("rollback") } }
            assertEquals("rollback", failure.exceptionOrNull()?.message)
            assertEquals(boundary, journal.window())
        }
    }

    @Test fun oversizedImageExpiresBothFamiliesAndPhysicalDeleteBlocksReplay() = runBlocking {
        withOpenDatabase { db ->
            seedOriginal(db)
            val sql = db.openHelper.writableDatabase
            val journal = WorkspacePreferenceJournal(sql)
            assertEquals(2L, journal.window().head)
            db.workspaceDao().upsert(listOf(original.copy(descriptionOverride = "x".repeat(4097))))
            assertEquals(3L, journal.window().floor)
            assertTrue(capture(db).entries().isEmpty())
            sql.query("SELECT COUNT(*) FROM workspace_changes").use {
                assertTrue(it.moveToFirst())
                assertEquals(0, it.getInt(0))
            }
            sql.execSQL("DELETE FROM workspaces WHERE id = 'original'")
            assertEquals(5L, journal.window().head)
            assertEquals(journal.window().head, journal.window().lastUnprovenRemoval)
        }
    }

    @Test fun jsonRestoreRollsBackLateFailureAndRotatesGenerationOnlyOnSuccess() = runBlocking {
        val file = temp.newFile("workspace.json")
        val uri = writePreferenceBackup(file, listOf(restored), listOf(restoredPreference), settings)
        val local = mockk<FullBackupLocalDataSource>(relaxed = true)
        val (oldGeneration, oldEntries) = withOpenDatabase { db ->
            seedOriginal(db)
            val generation = capture(db).generation()
            val entries = capture(db).entries()
            val failure = preferenceRestoreService(context, db, local, failLate = true).importFullBackupFromFile(uri).exceptionOrNull()
            assertEquals("injected failure after generation rotation", failure?.message)
            coVerify(exactly = 0) { local.restoreSettings(any()) }
            generation to entries
        }
        withOpenDatabase { db ->
            assertEquals(oldGeneration, capture(db).generation())
            assertEquals(oldEntries, capture(db).entries())
            assertEquals(oldEntries.single().image, db.workspacePresentationPreferencesDao().getAll().single().toTransportSnapshot())
            assertNull(db.workspaceDao().getById(restored.id))
            preferenceRestoreService(context, db, local, failLate = false).importFullBackupFromFile(uri).getOrThrow()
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

    private fun open(): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addCallback(HIERARCHY_ESTABLISHMENT_FRESH_DATABASE_CALLBACK)
            .addCallback(WORKSPACE_PREFERENCE_CAPTURE_FRESH_DATABASE_CALLBACK)
            .addMigrations(*ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()

    private fun capture(db: AppDatabase) = WorkspacePreferenceCapture(db.openHelper.writableDatabase)

    private fun repository(db: AppDatabase) =
        WorkspacePresentationPreferencesRepository(db, db.workspaceDao(), db.workspacePresentationPreferencesDao())

    private suspend fun seedOriginal(db: AppDatabase) {
        db.workspaceDao().upsert(listOf(original))
        repository(db).setDefaultViewMode(original.id, "OLD", 10)
    }

}
