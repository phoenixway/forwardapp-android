package com.romankozak.forwardappmobile.core.sync

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.data.database.WORKSPACE_PREFERENCE_CAPTURE_FRESH_DATABASE_CALLBACK
import com.romankozak.forwardappmobile.data.workspace.WorkspacePresentationPreferencesRepository
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.sync.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WorkspaceOwnerFreezeRoomTest {
    @get:Rule val tmp = TemporaryFolder()
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
        .addCallback(WORKSPACE_PREFERENCE_CAPTURE_FRESH_DATABASE_CALLBACK).allowMainThreadQueries().build()
    private val dao = db.workspaceDao()
    private val sql get() = db.openHelper.writableDatabase
    private val journal get() = WorkspaceOwnerJournal(sql)
    private val store = WifiDeliveryStore(db) { journal.window().generation }
    private val prefs = WorkspacePresentationPreferencesRepository(db, dao, db.workspacePresentationPreferencesDao())
    private val direction get() = WifiDeliveryDirection("a-b", journal.window().generation, "b", WorkspaceOwnerJournal.COVERAGE, "owners")
    private val owner = WorkspaceEntity("old", "Initial", null, null, 1, 1, 8, false, 1, "STANDALONE", null)

    @After fun close() = db.close()

    private suspend fun prepare() = store.prepareWorkspaceOwners(direction, tmp.root)
    private suspend fun ready() = (prepare() as WifiPreferencePreparation.Ready).manifest
    private suspend fun body(m: WifiDeliveryManifest) = store.withFrozenBody(m, tmp.root) { JsonParser.parseString(it.readText()).asJsonObject }
    private suspend fun start() {
        store.install()
        store.register(direction, WifiDeliveryStore.Role.SEND)
    }

    @Test fun deltaIncludesOwnerOutsideRetentionAndRetryKeepsFrozenValues() = runBlocking {
        dao.upsert(listOf(owner, owner.copy(id = "busy"), owner.copy(id = "dead", isDeleted = true),
            owner.copy(id = "legacy", provenance = "CONTEXT_BACKED", sourceContextId = "legacy")))
        prefs.setDefaultViewMode("old", "LIST", 2)
        db.withTransaction { repeat(257) { sql.execSQL("UPDATE workspaces SET version=version+1 WHERE id='busy'") } }
        start()
        assertTrue(journal.window().floor >= 1)
        val baseline = ready()
        assertNull(baseline.fromExclusive)
        val owners = body(baseline).getAsJsonArray("workspaces")
        assertEquals(listOf("busy", "dead", "old"), owners.map { it.asJsonObject["id"].asString })
        assertTrue(owners[1].asJsonObject["isDeleted"].asBoolean)
        assertFalse(owners[2].asJsonObject.has("syncedAt"))
        assertEquals("LIST", body(baseline).getAsJsonArray("workspacePresentationPreferences").single().asJsonObject["defaultViewModeName"].asString)
        assertTrue(store.acknowledge(WifiDeliveryReceipt(baseline)))

        prefs.setDefaultViewMode("old", "BOARD", 3)
        prefs.setDefaultViewMode("old", "GRID", 4)
        val delta = ready()
        assertEquals(baseline.throughInclusive, delta.fromExclusive)
        assertEquals(baseline.throughInclusive + 2, delta.throughInclusive)
        val frozen = body(delta)
        assertEquals("Initial", frozen["workspaces"].asJsonArray.single().asJsonObject["nameOverride"].asString)
        assertEquals("GRID", frozen["workspacePresentationPreferences"].asJsonArray.single().asJsonObject["defaultViewModeName"].asString)
        dao.upsert(listOf(owner.copy(nameOverride = "Later", version = 2)))
        assertEquals(delta, ready())
        assertEquals(frozen, body(delta))
        assertTrue(store.acknowledge(WifiDeliveryReceipt(delta)))
        val rename = ready()
        assertEquals("Later", body(rename)["workspaces"].asJsonArray.single().asJsonObject["nameOverride"].asString)
        assertEquals(0, body(rename)["workspacePresentationPreferences"].asJsonArray.size())
        assertTrue(store.acknowledge(WifiDeliveryReceipt(rename)))
        assertEquals(WifiPreferencePreparation.NoChanges, prepare())
    }

    @Test fun unsafeRemovalAndExpiredCursorDoNotAdvanceDelivery() = runBlocking {
        dao.upsert(listOf(owner))
        start()
        val baseline = ready()
        assertTrue(store.acknowledge(WifiDeliveryReceipt(baseline)))
        db.withTransaction { repeat(257) { sql.execSQL("UPDATE workspaces SET version=version+1") } }
        assertEquals(WifiPreferencePreparation.RebaselineRequired, prepare())
        sql.execSQL("DELETE FROM workspaces")
        assertEquals(WifiPreferencePreparation.DeletionEvidenceRequired, prepare())
        assertNull(store.sender(direction).pending)
        assertEquals(baseline.throughInclusive, store.sender(direction).acknowledgedThrough)
    }

    @Test fun ownerLeavingScopeCannotDisappearFromDelta() = runBlocking {
        dao.upsert(listOf(owner))
        start()
        val baseline = ready()
        assertTrue(store.acknowledge(WifiDeliveryReceipt(baseline)))
        dao.upsert(listOf(owner.copy(provenance = "CONTEXT_BACKED", sourceContextId = owner.id, version = 2)))
        assertTrue(runCatching { ready() }.exceptionOrNull()?.message.orEmpty().contains("provenance"))
        assertNull(store.sender(direction).pending)
    }
}
