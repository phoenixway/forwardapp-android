package com.romankozak.forwardappmobile.core.sync

import android.content.Context
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.data.workspace.WorkspacePreferenceConflicts
import com.romankozak.forwardappmobile.data.workspace.WorkspacePresentationPreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class WorkspacePreferenceConflictRoomTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val name = "conflicts-${UUID.randomUUID()}"
    private val owner = WorkspaceEntity("preferences", "Workspace", null, null, 1, 1, null, false, 1, "STANDALONE", null)

    @After fun clean() { context.deleteDatabase(name) }

    @Test fun rollbackRetryReopenAndConcurrentChoices() = runBlocking {
        val offered = WifiTestNode.open(context, name).use { node ->
            val db = node.db
            db.workspaceDao().upsert(listOf(owner))
            val prefs = db.workspacePresentationPreferencesDao()
            WorkspacePresentationPreferencesRepository(db, db.workspaceDao(), prefs).setShowCheckboxes(owner.id, true, 10)
            val local = requireNotNull(prefs.getRaw(owner.id)).toTransportSnapshot()
            val first = local.copy(defaultViewModeName = "LIST")
            val inbox = WorkspacePreferenceConflicts(db)
            val rolledBack = runCatching {
                db.withTransaction {
                    db.mergeWorkspacePresentationPreferences(listOf(first))
                    error("late merge failure")
                }
            }
            assertEquals("late merge failure", rolledBack.exceptionOrNull()?.message)
            assertTrue(inbox.observe().first().isEmpty())
            db.mergeWorkspacePresentationPreferences(listOf(first))
            db.mergeWorkspacePresentationPreferences(listOf(first))
            val conflict = inbox.observe().first().single()
            assertEquals(listOf(first), conflict.alternatives)
            conflict
        }
        WifiTestNode.open(context, name).use { node ->
            val db = node.db
            val inbox = WorkspacePreferenceConflicts(db)
            assertEquals(offered, inbox.observe().first().single())
            val third = offered.local.copy(isAttachmentsExpanded = true)
            db.mergeWorkspacePresentationPreferences(listOf(third))
            assertFalse(inbox.resolve(offered, offered.local))
            val current = inbox.observe().first().single()
            assertEquals(setOf(third, offered.alternatives.single()), current.alternatives.toSet())
            assertFalse(inbox.resolve(current, offered.local.copy(createdAt = 999)))
            val pref = db.workspacePresentationPreferencesDao()
            WorkspacePresentationPreferencesRepository(db, db.workspaceDao(), pref).setDefaultViewMode(owner.id, "newer", 11)
            assertFalse(inbox.resolve(current, third))
            assertTrue(inbox.observe().first().isEmpty())
            assertEquals("newer", pref.getRaw(owner.id)?.defaultViewModeName)
        }
    }
}
