package com.romankozak.forwardappmobile.core.sync

import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceBindingEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.data.orientation.requireLiveThemeSubjectId
import com.romankozak.forwardappmobile.sync.*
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
class WifiThemeTextRoomTest : WifiDayThemeFixture() {
    private suspend fun WifiTestNode.definition() =
        requireNotNull(db.canonicalDayThemeDao().getThemeDefinitionById("theme"))

    private suspend fun WifiTestNode.subject() = db.orientationDao().let {
        requireNotNull(it.getManagedSubject(it.requireLiveThemeSubjectId("theme")))
    }

    private suspend fun WifiTestNode.link() {
        db.workspaceDao().upsert(listOf(WorkspaceEntity("w", "W", null, null, 1, 1, null, false, 1, "STANDALONE", null)))
        db.orientationDao().upsertWorkspaceBindings(listOf(
            WorkspaceBindingEntity("binding", "w", subject().id, "SUPPORTS", false, 0, 1, 1, null, false, 1)))
    }

    @Test fun standaloneTextAndReverseEditLeaveDefinitionAndPlanningRevisionsAlone() = runBlocking {
        peers { a, b ->
            a.setup()
            assertTrue(delivered(a, b).isFullRoomImage)
            assertTrue((round(b, a, true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            val original = a.definition()
            val daily = a.item()
            val member = a.member()
            a.change { it.copy(title = "Оновлена тема", comment = "Перший опис") }
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(a.subject(), b.subject())
            assertEquals(original.copy(title = "Оновлена тема", description = "Перший опис"), b.definition())
            b.change { it.copy(comment = "") }
            assertFalse((round(b, a, true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            assertEquals("", a.definition().description)
            assertEquals("Оновлена тема", a.subject().title)
            assertEquals(b.subject(), a.subject())
            assertEquals(original.version, a.definition().version)
            assertEquals(daily, a.item())
            assertEquals(member, a.member())
            compareFullMerge(b, a)
        }
    }

    @Test fun mixedTextAppearanceCarryAndBudgetRelayWithOneSemanticOwner() = runBlocking {
        peers { a, b ->
            WifiTestNode.open(context, prefix + "C", true).use { c ->
                val cId = wifiTestIdentity(tmp.root, "c")
                val bc = bId.confirm(cId.certificate)
                val cb = cId.confirm(bId.certificate)
                suspend fun relay() = (exchange(b, c, bc, cb) as WifiPreferenceRound.Delivered).receipt.manifest
                a.setup()
                assertTrue(delivered(a, b).isFullRoomImage)
                assertTrue(relay().isFullRoomImage)
                a.change { it.copy(title = "First", iconKey = "brain", colorArgb = 72L,
                    comment = "Description", carryForward = true, budgetPercent = 55) }
                a.change { it.copy(title = "Second") }
                assertFalse(delivered(a, b).isFullRoomImage)
                assertFalse(relay().isFullRoomImage)
                assertEquals(a.subject(), c.subject())
                assertEquals(a.definition(), c.definition())
                assertEquals("Second", c.definition().title)
                assertEquals("Description", c.definition().description)
                assertEquals(55, c.item().budgetPercent)
                assertEquals("brain", c.definition().iconKey)
                assertTrue(c.definition().carryForward)
                compareFullMerge(a, c)
                assertEquals(WifiPreferenceRound.Idle, round(a, b))
            }
        }
    }

    @Test fun linkedSubjectNeedsTextEvidenceBeforeWorkspaceCanAdvance() = runBlocking {
        peers { a, b ->
            a.setup()
            a.link()
            val baseline = delivered(a, b)
            val direction = baseline.direction
            val before = b.subject()
            val old = b.definition()
            a.change { it.copy(title = "Linked") }
            val frozen = a.store.prepareRecoverable(direction, tmp.root, b.store.receiver(direction), a.full())
                as WifiPreferencePreparation.Ready
            assertFalse(frozen.manifest.isFullRoomImage)
            a.store.withFrozenBody(frozen.manifest, tmp.root) { valid ->
                val body = JsonParser.parseString(valid.readText()).asJsonObject
                assertEquals(1, body.getAsJsonArray("workspaces").size())
                val edits = body.getAsJsonArray("dayEdits")
                assertEquals(THEME_TEXT, edits.single().asJsonObject.get("family").asString)
                edits.remove(0)
                val invalid = tmp.newFile().apply { writeText(body.toString()) }
                val failure = runCatching {
                    b.store.receive(frozen.manifest.copy(sha256 = sha256Hex(invalid.readBytes())),
                        invalid, tmp.root, b.store::applyRoomDelta)
                }.exceptionOrNull()
                assertEquals("Missing Workspace theme text evidence", failure?.message)
                assertEquals(before, b.subject())
                assertEquals(old, b.definition())
                assertEquals(baseline, b.store.receiver(direction).lastReceipt?.manifest)
            }
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals("Linked", b.definition().title)
            assertEquals(a.subject(), b.subject())
            assertEquals(a.db.orientationDao().getAllWorkspaceBindings(), b.db.orientationDao().getAllWorkspaceBindings())
        }
    }

    @Test fun concurrentLinkedTextCannotBeResolvedByWorkspaceClockOrFullRetry() = runBlocking {
        peers { a, b ->
            a.setup()
            a.link()
            val baseline = delivered(a, b)
            a.change { it.copy(title = "Local A") }
            b.change { it.copy(title = "Local B") }
            val originalA = a.subject()
            val originalB = b.subject()
            for (reverse in listOf(false, true)) {
                val error = runCatching {
                    if (reverse) round(b, a, true) else round(a, b)
                }.exceptionOrNull()
                assertNotNull(error)
                assertTrue((listOfNotNull(error) + error!!.suppressed).any {
                    it.message.orEmpty().contains("Conflicting Day theme text")
                })
                assertEquals(originalA, a.subject())
                assertEquals(originalB, b.subject())
                assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            }
        }
    }

    @Test fun directSubjectWriteRefreshesProjectionAndCanClearNullableDescription() = runBlocking {
        peers { a, b ->
            a.setup()
            a.change { it.copy(comment = "Original") }
            assertTrue(delivered(a, b).isFullRoomImage)
            val before = a.subject()
            val next = before.copy(title = "New title", description = null, updatedAt = before.updatedAt + 10,
                version = before.version + 1, syncedAt = null)
            a.db.orientationDao().upsertManagedSubjects(listOf(next))
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(next, b.subject())
            assertEquals("New title", b.definition().title)
            assertEquals("", b.definition().description)
            assertEquals(a.definition().version, b.definition().version)
        }
    }

    @Test fun orientationLifecycleChangeCannotBeAcknowledgedAsTextOrIdle() = runBlocking {
        peers { a, b ->
            a.setup()
            val baseline = delivered(a, b)
            val dao = a.db.orientationDao()
            val orientation = requireNotNull(dao.getOrientation(a.subject().id))
            val lifecycle = if (orientation.lifecycle == "PAUSED") "ACTIVE" else "PAUSED"
            dao.upsertOrientations(listOf(orientation.copy(lifecycle = lifecycle, lifecycleOrigin = "EXPLICIT")))
            val direction = baseline.direction
            val frozen = a.store.prepareRecoverable(direction, tmp.root, b.store.receiver(direction), a.full())
                as WifiPreferencePreparation.Ready
            assertTrue(frozen.manifest.isFullRoomImage)
        }
    }

    @Test fun projectedTextAloneCannotBecomeTheCanonicalTitle() = runBlocking {
        peers { a, b ->
            a.setup()
            assertTrue(delivered(a, b).isFullRoomImage)
            val before = b.subject()
            a.db.canonicalDayThemeDao().projectThemeCommonFields("theme", "Wrong", "Unowned", false)
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals(before, b.subject())
            assertEquals(before.title, b.definition().title)
        }
    }
}
