package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.SavedOrientationViewEntity
import com.romankozak.forwardappmobile.data.orientation.CanonicalSemanticTagRepository
import com.romankozak.forwardappmobile.data.orientation.requireLiveThemeSubjectId
import com.romankozak.forwardappmobile.shared.core.models.orientation.ManagedSubjectRef
import com.romankozak.forwardappmobile.shared.core.models.orientation.ManagedSubjectType
import com.romankozak.forwardappmobile.shared.core.models.orientation.ORIENTATION_FILTER_AST_VERSION
import com.romankozak.forwardappmobile.sync.WifiDeliveryManifest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class WifiTagAndViewRecoveryRoomTest : WifiDayThemeFixture() {
    private val view = SavedOrientationViewEntity(
        "view", "Read", ORIENTATION_FILTER_AST_VERSION, """{"query":"read"}""", "TITLE",
        null, """["title"]""", 2000L, 2000L, null, false, 1L,
    )

    private suspend fun WifiTestNode.subject() =
        ManagedSubjectRef(ManagedSubjectType.ORIENTATION, db.orientationDao().requireLiveThemeSubjectId("theme"))

    private fun WifiTestNode.tags() = CanonicalSemanticTagRepository(db)

    private suspend fun WifiTestNode.assertSingleChange(b: WifiTestNode, previous: WifiDeliveryManifest) =
        delivered(this, b).also {
            assertTrue(it.isFullRoomImage)
            assertEquals(previous.direction, it.direction)
            assertEquals(previous.throughInclusive, it.fromExclusive)
            assertEquals(previous.throughInclusive + 1L, it.throughInclusive)
        }

    @Test fun viewOnlyChangesRequireFullAfterInstallingOverAnExistingJournal() = runBlocking {
        peers { a, b ->
            a.setup()
            val dao = a.db.orientationDao()
            val baseline = delivered(a, b)
            a.sql.execSQL("DROP TRIGGER capture_day_checkpoint_saved_orientation_views_INSERT")
            a.store.install()
            a.store.install()
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            dao.upsertSavedViews(listOf(view))
            val first = a.assertSingleChange(b, baseline)
            assertEquals(view, b.db.orientationDao().getAllSavedViews().single())
            assertEquals(1, dao.markSavedViewSynced(view.id, view.version, 2500L))
            dao.upsertSavedViews(dao.getAllSavedViews())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))

            val edited = view.copy(filterJson = """{"query":"write"}""", grouping = "KIND",
                version = 2L, updatedAt = 3000L)
            dao.upsertSavedViews(listOf(edited))
            val second = a.assertSingleChange(b, first)
            assertEquals(edited, b.db.orientationDao().getAllSavedViews().single())
            val retired = edited.copy(isDeleted = true, version = 3L, updatedAt = 4000L)
            dao.upsertSavedViews(listOf(retired))
            a.assertSingleChange(b, second)
            assertEquals(retired, b.db.orientationDao().getAllSavedViews().single())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun acceptedTagAndRemovalAreVisibleToAnotherPeerAfterBaseline() = runBlocking {
        peers { a, b ->
            WifiTestNode.open(context, prefix + "C", true).use { c ->
                val cId = wifiTestIdentity(tmp.root, "c")
                val bc = bId.confirm(cId.certificate)
                val cb = cId.confirm(bId.certificate)
                suspend fun relay() = exchange(b, c, bc, cb)
                a.setup()
                val baseline = delivered(a, b)
                assertTrue((relay() as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
                val subject = a.subject()
                val dao = a.db.managedSubjectTagDao()
                a.tags().addTag(subject, "health", 2000L)
                val tagged = a.assertSingleChange(b, baseline)
                val row = dao.getAll().single()
                assertEquals(row, b.db.managedSubjectTagDao().getAll().single())
                assertTrue((relay() as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
                assertEquals(row, c.db.managedSubjectTagDao().getAll().single())
                assertEquals(1, dao.markSynced(row.id, row.version, 2500L))
                assertEquals(WifiPreferenceRound.Idle, round(a, b))
                a.tags().removeTag(subject, "health", 3000L)
                a.assertSingleChange(b, tagged)
                assertTrue((relay() as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
                assertTrue(dao.getAll().single().isDeleted)
                assertEquals(dao.getAll(), c.db.managedSubjectTagDao().getAll())
                assertEquals(WifiPreferenceRound.Idle, relay())
            }
        }
    }

    @Test fun failedMixedImageRetriesTheFrozenViewAndTagBeforeResumingDeltas() = runBlocking {
        peers { a, b ->
            a.setup()
            val baseline = delivered(a, b)
            val original = b.db.dayTaskDao().getTaskById("t0")
            val before = WorkspaceOwnerJournal(b.sql).window()
            a.db.withTransaction {
                a.db.dayTaskDao().updateNotesIfLive("t0", "first edit", 2000L)
                a.db.orientationDao().upsertSavedViews(listOf(view))
                a.tags().addTag(a.subject(), "health", 2000L)
            }
            b.sql.execSQL("""CREATE TRIGGER fail_view_receipt BEFORE UPDATE ON wifi_delivery
                WHEN NEW.role='RECEIVE' BEGIN SELECT RAISE(ABORT,'test view receipt failure'); END""")
            val failure = requireNotNull(runCatching { round(a, b) }.exceptionOrNull())
            assertTrue(failure.stackTraceToString().contains("test view receipt failure"))
            val sender = a.store.sender(baseline.direction)
            val frozen = requireNotNull(sender.pending)
            assertTrue(frozen.isFullRoomImage)
            assertEquals(baseline.throughInclusive, sender.acknowledgedThrough)
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertEquals(before, WorkspaceOwnerJournal(b.sql).window())
            assertTrue(b.db.managedSubjectTagDao().getAll().isEmpty())
            assertTrue(b.db.orientationDao().getAllSavedViews().isEmpty())
            assertEquals(original, b.db.dayTaskDao().getTaskById("t0"))

            b.sql.execSQL("DROP TRIGGER fail_view_receipt")
            a.db.dayTaskDao().updateNotesIfLive("t0", "second edit", 3000L)
            assertEquals(frozen, delivered(a, b))
            assertEquals("first edit", b.db.dayTaskDao().getTaskById("t0")?.notes)
            assertEquals(view, b.db.orientationDao().getAllSavedViews().single())
            WifiTestNode.open(context, prefix + "reference", true).use { ref ->
                ref.mergeFullFrom(a)
                assertEquals(ref.db.orientationDao().getAllSavedViews(), b.db.orientationDao().getAllSavedViews())
                assertEquals(ref.db.managedSubjectTagDao().getAll(), b.db.managedSubjectTagDao().getAll())
            }
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals("second edit", b.db.dayTaskDao().getTaskById("t0")?.notes)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun incompleteFullImageCannotReachTheReceiptTransaction() = runBlocking {
        peers { a, b ->
            a.setup()
            val image = tmp.newFile()
            a.full().write(image)
            val original = JsonParser.parseString(image.readText()).asJsonObject
            val receiver = b.full()
            for (field in listOf("managedSubjectTagRefs", "orientationScoringOverrides", "orientationRelations",
                "aspectOrientationRefs", "savedOrientationViews", "managedSubjectConversions",
                "canonicalExecutionLogs", "workspaceConnections", "workspaceBacklogEntries",
                "workspaceProblems", "workspaceProblemWorkspaceRefs", "workspaceProblemAttachmentRefs",
                "attachments", "linkItemEntities", "checklists", "checklistItems",
                "documents", "musicNotes", "scripts", "notes", "goals",
                "tacticalMissions", "tacticalMissionAttachments", "tacticalIterations", "missionStreams",
                "tacticalActivitySlots", "arcQuests")) {
                val partial = original.deepCopy()
                assertNotNull(field, partial.getAsJsonObject("snapshotBundle").remove(field))
                image.writeText(partial.toString())
                var reachedCommit = false
                val result = runCatching {
                    receiver.withPreparedMerge(image, {}) { reachedCommit = true }
                }
                assertTrue(field, result.isFailure)
                assertFalse(field, reachedCommit)
            }
        }
    }

    @Test fun tagRemovalWithoutATombstoneBlocksTheWholeBatch() = runBlocking {
        peers { a, b ->
            a.setup()
            a.tags().addTag(a.subject(), "health", 2000L)
            val baseline = delivered(a, b)
            a.db.managedSubjectTagDao().clear()
            a.db.orientationDao().upsertSavedViews(listOf(view))
            assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
            assertEquals(baseline.throughInclusive, a.store.sender(baseline.direction).acknowledgedThrough)
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertFalse(b.db.managedSubjectTagDao().getAll().single().isDeleted)
            assertTrue(b.db.orientationDao().getAllSavedViews().isEmpty())
        }
    }

    @Test fun changedViewKeyCannotBeAcknowledgedAsAnInsert() = runBlocking {
        peers { a, b ->
            a.setup()
            a.db.orientationDao().upsertSavedViews(listOf(view))
            val baseline = delivered(a, b)
            a.sql.execSQL("UPDATE saved_orientation_views SET id='different' WHERE id='view'")
            assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
            assertNull(a.store.sender(baseline.direction).pending)
            assertEquals(view, b.db.orientationDao().getAllSavedViews().single())
        }
    }
}
