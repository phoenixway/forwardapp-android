package com.romankozak.forwardappmobile.core.sync

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.data.workspace.WorkspacePresentationPreferencesRepository
import com.romankozak.forwardappmobile.database.AppDatabase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WorkspacePreferenceCaptureRoomTest {
    private lateinit var db: AppDatabase
    private lateinit var capture: WorkspacePreferenceCapture
    private lateinit var repository: WorkspacePresentationPreferencesRepository
    private val dao get() = db.workspacePresentationPreferencesDao()
    private val owner = WorkspaceEntity("w", "W", null, null, 1, 1, null, false, 1, "STANDALONE", null)

    @Before fun open() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        capture = WorkspacePreferenceCapture(db.openHelper.writableDatabase)
        repository = WorkspacePresentationPreferencesRepository(db, db.workspaceDao(), dao)
        db.withTransaction {
            db.workspaceDao().upsert(listOf(owner))
            capture.install("original")
        }
    }

    @After fun close() = db.close()

    @Test fun capturesExportedChangesAndRemoteWinnersOnce() = runBlocking {
        repository.setShowCheckboxes(owner.id, true, 10)
        val first = dao.getAll().single().toTransportSnapshot()
        repository.setDefaultViewMode(owner.id, "LIST", 11)
        repository.toggleAttachmentsExpanded(owner.id, 12)
        repository.setDefaultViewMode(owner.id, "LIST", 13)
        val local = dao.getAll().single().toTransportSnapshot()
        val winner = local.copy(defaultViewModeName = null, updatedAt = 14)
        db.withTransaction {
            db.mergeWorkspacePresentationPreferences(listOf(winner))
            db.mergeWorkspacePresentationPreferences(listOf(winner))
            db.mergeWorkspacePresentationPreferences(listOf(local))
            assertEquals(1, dao.markSyncedIfVersionMatches(owner.id, winner.version, 15))
            dao.upsert(requireNotNull(dao.getRaw(owner.id)))
        }
        val entries = capture.entries()
        assertEquals(listOf(1L, 2L, 3L, 4L, 4L), entries.map { it.image.version })
        assertTrue(entries.none { it.removed })
        assertEquals(first, entries.first().image)
        assertEquals(winner, entries.last().image)
        assertEquals(dao.getAll().single().toTransportSnapshot(), entries.last().image)
    }

    @Test fun ownerTombstoneAndPhysicalCascadeHaveDistinctEffects() = runBlocking {
        repository.setDefaultViewMode(owner.id, "LIST", 10)
        val inserted = capture.entries().single()
        db.workspaceDao().upsert(listOf(owner.copy(isDeleted = true, version = 2)))
        assertNull(repository.getCanonicalOrNull(owner.id))
        assertEquals(listOf(inserted), capture.entries())
        db.withTransaction {
            db.openHelper.writableDatabase.execSQL("DELETE FROM workspaces WHERE id = ?", arrayOf(owner.id))
            assertNull(dao.getRaw(owner.id))
        }
        val removed = capture.entries().last()
        assertTrue(removed.removed)
        assertEquals(inserted.image, removed.image)
        assertEquals(2, capture.entries().size)
    }

    @Test fun replacementRollsBackOrStartsANewBaseline() = runBlocking {
        repository.setDefaultViewMode(owner.id, "OLD", 10)
        val previous = capture.entries()
        suspend fun replace(fail: Boolean) {
            db.withTransaction {
                capture.suspendForReplacement()
                TransactionAwareRoomClearer(db).clearAllApplicationTables()
                db.workspaceDao().upsert(listOf(owner))
                repository.setDefaultViewMode(owner.id, "RESTORED", 20)
                capture.beginGeneration("replacement")
                if (fail) error("late failure")
            }
        }

        val failure = runCatching { replace(true) }.exceptionOrNull()
        assertEquals("late failure", failure?.message)
        assertEquals("original", capture.generation())
        assertEquals(previous, capture.entries())
        assertEquals(previous.single().image, dao.getAll().single().toTransportSnapshot())

        replace(false)
        assertEquals("replacement", capture.generation())
        assertTrue(capture.entries().isEmpty())
        assertEquals("RESTORED", dao.getRaw(owner.id)?.defaultViewModeName)
        repository.setShowCheckboxes(owner.id, true, 21)
        assertEquals(dao.getAll().single().toTransportSnapshot(), capture.entries().single().image)
    }

    @Test fun lateMergeFailureRollsBackCapturedRemoteWinner() = runBlocking {
        repository.setShowCheckboxes(owner.id, true, 10)
        val before = capture.entries()
        val winner = before.single().image.copy(version = 2, showCheckboxes = false)
        val failure = runCatching {
            db.withTransaction {
                db.mergeWorkspacePresentationPreferences(listOf(winner))
                assertEquals(winner, capture.entries().last().image)
                error("later family rejected")
            }
        }.exceptionOrNull()
        assertEquals("later family rejected", failure?.message)
        assertEquals(before, capture.entries())
        assertEquals(before.single().image, dao.getAll().single().toTransportSnapshot())
    }

    @Test fun frozenCutSurvivesConcurrentWriter() = runBlocking {
        repository.setShowCheckboxes(owner.id, true, 10)
        coroutineScope {
            val start = CompletableDeferred<Unit>()
            val attemptingWrite = CompletableDeferred<Unit>()
            val writer = async(Dispatchers.IO) {
                start.await()
                attemptingWrite.complete(Unit)
                repository.setShowCheckboxes(owner.id, false, 11)
            }
            val (cut, image) = db.withTransaction {
                val through = capture.highWater()
                start.complete(Unit)
                attemptingWrite.await()
                through to dao.getAll().single().toTransportSnapshot()
            }
            writer.await()
            assertTrue(image.showCheckboxes)
            assertEquals(image, capture.entries(cut).single().image)
            val later = capture.entries().single { it.sequence > cut }
            assertFalse(later.image.showCheckboxes)
            assertEquals(dao.getAll().single().toTransportSnapshot(), later.image)
        }
    }
}
