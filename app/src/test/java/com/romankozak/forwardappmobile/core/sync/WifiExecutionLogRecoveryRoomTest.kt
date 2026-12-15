package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.romankozak.forwardappmobile.core.data.models.entities.ContextLog
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.shared.core.models.orientation.WorkspaceProvenance
import com.romankozak.forwardappmobile.sync.WifiDeliveryManifest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class WifiExecutionLogRecoveryRoomTest : WifiDayCheckpointFixture() {
    private val workspace = WorkspaceEntity(
        id = "workspace",
        nameOverride = "Work",
        descriptionOverride = null,
        roleCode = null,
        createdAt = 1000L,
        updatedAt = 1000L,
        syncedAt = null,
        isDeleted = false,
        version = 1L,
        provenance = WorkspaceProvenance.STANDALONE.name,
    )
    private val log = ContextLog(
        id = "log",
        timestamp = 1800L,
        type = "COMMENT",
        description = "Initial note",
        details = "First observation",
        updatedAt = 2000L,
        version = 1L,
        workspaceId = workspace.id,
    )

    @Test fun isolatedLogInsertEditAndTombstoneRequireFullRecovery() = runBlocking {
        peers { a, b ->
            a.db.workspaceDao().upsert(listOf(workspace))
            val baseline = delivered(a, b)
            assertTrue(baseline.isFullRoomImage)
            assertEquals(workspace, b.db.workspaceDao().getById(workspace.id))
            assertNull(b.executionLog())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))

            val dao = a.db.contextManagementDao()
            dao.insertLog(log)
            val inserted = assertFullAfter(a, b, baseline)
            assertEquals(log, b.executionLog())

            val window = WorkspaceOwnerJournal(a.sql).window()
            assertEquals(1, dao.markCanonicalExecutionLogSyncedIfVersionMatches(log.id, log.version, 2500L))
            assertEquals(window, WorkspaceOwnerJournal(a.sql).window())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))

            val edited = log.copy(
                timestamp = 1900L,
                description = "Revised note",
                details = null,
                updatedAt = 3000L,
                version = 2L,
            )
            dao.insertLog(edited)
            val updated = assertFullAfter(a, b, inserted)
            assertEquals(edited, b.executionLog())
            dao.insertAllLogs(listOf(edited))
            assertEquals(WifiPreferenceRound.Idle, round(a, b))

            val tombstone = edited.copy(updatedAt = 4000L, version = 3L, isDeleted = true)
            dao.insertLog(tombstone)
            assertFullAfter(a, b, updated)
            assertEquals(tombstone, b.executionLog())
            assertEquals(workspace, a.db.workspaceDao().getById(workspace.id))
            assertEquals(workspace, b.db.workspaceDao().getById(workspace.id))
            WifiTestNode.open(context, prefix + "reference", true).use { reference ->
                reference.mergeFullFrom(a)
                assertEquals(reference.executionLog(), b.executionLog())
            }
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun failedMixedBatchRollsBackAndRetriesTheFrozenImageBeforeDeltas() = runBlocking {
        peers { a, b ->
            a.seed(1)
            a.db.workspaceDao().upsert(listOf(workspace))
            val baseline = delivered(a, b)
            val direction = baseline.direction
            val originalTask = b.db.dayTaskDao().getTaskById("t0")
            val beforeJournal = WorkspaceOwnerJournal(b.sql).window()
            a.db.withTransaction {
                a.db.dayTaskDao().updateNotesIfLive("t0", "First edit", 2000L)
                a.db.contextManagementDao().insertLog(log)
            }

            b.sql.execSQL(
                """CREATE TRIGGER fail_execution_log_receipt BEFORE UPDATE ON wifi_delivery
                   WHEN NEW.role='RECEIVE' BEGIN SELECT RAISE(ABORT, 'test execution log receipt failure'); END""",
            )
            val failure = requireNotNull(runCatching { round(a, b) }.exceptionOrNull()).stackTraceToString()
            assertTrue(failure, failure.contains("test execution log receipt failure"))
            val sender = a.store.sender(direction)
            val frozen = requireNotNull(sender.pending)
            assertTrue(frozen.isFullRoomImage)
            assertEquals(baseline.throughInclusive, frozen.fromExclusive)
            assertEquals(baseline.throughInclusive, sender.acknowledgedThrough)
            assertEquals(baseline, b.store.receiver(direction).lastReceipt?.manifest)
            assertEquals(beforeJournal, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(originalTask, b.db.dayTaskDao().getTaskById("t0"))
            assertNull(b.executionLog())

            b.sql.execSQL("DROP TRIGGER fail_execution_log_receipt")
            a.db.dayTaskDao().updateNotesIfLive("t0", "Second edit", 3000L)
            assertEquals(frozen, delivered(a, b))
            assertEquals("First edit", b.db.dayTaskDao().getTaskById("t0")?.notes)
            assertEquals(log, b.executionLog())

            val delta = delivered(a, b)
            assertFalse(delta.isFullRoomImage)
            assertEquals(frozen.throughInclusive, delta.fromExclusive)
            assertEquals("Second edit", b.db.dayTaskDao().getTaskById("t0")?.notes)
            assertEquals(log, b.executionLog())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun physicalLogDeletionBlocksAnOtherwiseSupportedTaskEdit() = runBlocking {
        peers { a, b ->
            a.seed(1)
            a.db.workspaceDao().upsert(listOf(workspace))
            a.db.contextManagementDao().insertLog(log)
            val baseline = delivered(a, b)
            assertEquals(log, b.executionLog())
            val originalTask = b.db.dayTaskDao().getTaskById("t0")

            a.sql.execSQL("DELETE FROM context_execution_logs WHERE id=?", arrayOf(log.id))
            a.db.dayTaskDao().updateNotesIfLive("t0", "Blocked edit", 3000L)

            assertNull(a.executionLog())
            assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
            val sender = a.store.sender(baseline.direction)
            assertNull(sender.pending)
            assertEquals(baseline.throughInclusive, sender.acknowledgedThrough)
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertEquals(log, b.executionLog())
            assertEquals(originalTask, b.db.dayTaskDao().getTaskById("t0"))
        }
    }

    private suspend fun WifiTestNode.executionLog() = db.contextManagementDao().getLogById(log.id)

    private suspend fun assertFullAfter(a: WifiTestNode, b: WifiTestNode, previous: WifiDeliveryManifest) =
        delivered(a, b).also {
            assertTrue(it.isFullRoomImage)
            assertEquals(previous.direction, it.direction)
            assertEquals(previous.throughInclusive, it.fromExclusive)
            assertTrue(it.throughInclusive > previous.throughInclusive)
        }
}
