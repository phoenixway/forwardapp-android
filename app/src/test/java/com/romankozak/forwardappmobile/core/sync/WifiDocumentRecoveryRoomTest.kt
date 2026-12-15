package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.entities.AttachmentEntity
import com.romankozak.forwardappmobile.core.data.models.entities.NoteDocumentEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceCapabilityInstanceEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceConnectionEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.sync.bumpSync
import com.romankozak.forwardappmobile.core.data.models.sync.softDelete
import com.romankozak.forwardappmobile.data.repository.NoteDocumentRepository
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
class WifiDocumentRecoveryRoomTest : WifiDayCheckpointFixture() {
    private val document = NoteDocumentEntity(
        id = "doc", name = "Field notes", content = "First draft",
        createdAt = 1000L, updatedAt = 1000L, version = 1L,
    )

    @Test fun editorMovesOnlyTheLocalCursorAndARealEditPreservesTheOtherCursor() = runBlocking {
        peers { a, b ->
            val source = a.db.noteDocumentDao()
            val receiver = b.db.noteDocumentDao()
            val editor = NoteDocumentRepository(source, mockk(), mockk(relaxed = true), mockk())
            source.insertDocument(document)
            val baseline = delivered(a, b)
            val head = WorkspaceOwnerJournal(a.sql).window()
            editor.saveEditorState(document, document.name, "First draft", 4)
            assertEquals(document.copy(lastCursorPosition = 4), source.getDocumentById(document.id))
            assertEquals(head, WorkspaceOwnerJournal(a.sql).window())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            assertEquals(document, receiver.getDocumentById(document.id))

            receiver.updateLocalCursor(document.id, document.version, document.updatedAt, 3)
            val current = requireNotNull(source.getDocumentById(document.id))
            editor.saveEditorState(current, "Edited title", "Second draft", 8)
            val changed = requireNotNull(source.getDocumentById(document.id))
            assertEquals("Second draft", changed.content)
            assertEquals("Edited title", changed.name)
            assertEquals(2L, changed.version)
            // Late cursor write based on the first revision cannot reset the new position.
            editor.saveEditorState(current, current.name, "First draft", 2)
            assertEquals(changed, source.getDocumentById(document.id))
            val full = delivered(a, b)
            assertTrue(full.isFullRoomImage)
            assertEquals(baseline.throughInclusive, full.fromExclusive)
            assertEquals(changed.copy(lastCursorPosition = 3), receiver.getDocumentById(document.id))

            val retired = changed.softDelete(changed.updatedAt + 1)
            source.insertDocument(retired)
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals(retired.copy(lastCursorPosition = 3), receiver.getDocumentById(document.id))
        }
    }

    @Test fun largeDocumentChangesCrossBatchesWithoutRewritingPlacementAndMatchFullMerge() = runBlocking {
        peers { a, b ->
            val workspace = WorkspaceEntity(
                id = "owner", nameOverride = "Workspace", descriptionOverride = null, roleCode = null,
                createdAt = 1000L, updatedAt = 1000L, syncedAt = null, isDeleted = false, version = 1L,
                provenance = "CANONICAL_ONLY", sourceContextId = null,
            )
            val capability = WorkspaceCapabilityInstanceEntity(
                id = "connections", workspaceId = workspace.id, capabilityType = "CONNECTIONS",
                instanceKey = "default", capabilityOrder = 0L, state = "ACTIVE", configurationVersion = 1,
                configuration = "{}", createdAt = 1000L, updatedAt = 1000L, syncedAt = null, isDeleted = false, version = 1L,
            )
            val attachment = AttachmentEntity(
                id = "attachment", attachmentType = "NOTE_DOCUMENT", entityId = document.id, ownerContextId = "",
                createdAt = 1000L, updatedAt = 1000L, version = 1L,
            )
            val connection = WorkspaceConnectionEntity(
                id = "connection", workspaceId = workspace.id, capabilityInstanceId = capability.id,
                attachmentId = attachment.id, connectionOrder = 0L, createdAt = 1000L, updatedAt = 1000L,
                syncedAt = null, isDeleted = false, version = 1L,
            )
            a.db.workspaceDao().upsert(listOf(workspace))
            a.db.orientationDao().upsertWorkspaceCapabilities(listOf(capability))
            val source = a.db.noteDocumentDao()
            source.insertAllDocuments(List(9) { document.copy(id = "other-$it") } + document)
            a.db.attachmentDao().insertAttachment(attachment)
            a.db.workspaceConnectionDao().upsert(listOf(connection))
            delivered(a, b)
            val changed = document.copy(content = "Запис 📌\n".repeat(16_384)).bumpSync(2000L)
            source.updateDocument(changed)
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals(changed, b.db.noteDocumentDao().getDocumentById(document.id))
            assertEquals(attachment, b.db.attachmentDao().getAttachmentById(attachment.id))
            assertEquals(connection, b.db.workspaceConnectionDao().getById(connection.id))
            WifiTestNode.open(context, prefix + "reference", true).use { ref ->
                ref.mergeFullFrom(a)
                assertEquals(ref.db.noteDocumentDao().getAllDocumentsRaw().associateBy { it.id },
                    b.db.noteDocumentDao().getAllDocumentsRaw().associateBy { it.id })
            }

            val before = WorkspaceOwnerJournal(b.sql).window()
            b.mergeFullFrom(a)
            assertEquals(before, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun emptyAndNullHaveTheSameProjectionAndAReceiverEditTravelsBack() = runBlocking {
        peers { a, b ->
            val source = a.db.noteDocumentDao()
            val receiver = b.db.noteDocumentDao()
            source.insertDocument(document.copy(content = null))
            delivered(a, b)
            assertEquals("", receiver.getDocumentById(document.id)?.content)
            assertTrue(round(b, a, reverse = true) is WifiPreferenceRound.Delivered)
            assertNull(requireNotNull(source.getDocumentById(document.id)).content)
            val before = WorkspaceOwnerJournal(a.sql).window()
            source.insertAllDocuments(listOf(document.copy(content = "", syncedAt = 1500L)))
            assertEquals(before, WorkspaceOwnerJournal(a.sql).window())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))

            val newer = document.copy(content = "Receiver").bumpSync(3000L)
            receiver.updateDocument(newer)
            source.insertDocument(document.copy(id = "unrelated"))
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals(newer, receiver.getDocumentById(document.id))
            assertTrue(round(b, a, reverse = true) is WifiPreferenceRound.Delivered)
            assertEquals(newer, source.getDocumentById(document.id))
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun physicalDeleteDoesNotConfirmThePendingRange() = runBlocking {
        peers { a, b ->
            a.db.noteDocumentDao().insertDocument(document)
            val baseline = delivered(a, b)
            a.db.noteDocumentDao().deleteDocumentById(document.id)
            assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
            assertEquals(baseline.throughInclusive, a.store.sender(baseline.direction).acknowledgedThrough)
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertEquals(document, b.db.noteDocumentDao().getDocumentById(document.id))
        }
    }
}
