package com.romankozak.forwardappmobile.core.sync

import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.data.orientation.requireLiveThemeSubjectId
import com.romankozak.forwardappmobile.data.planning.day.MANUAL_THEME
import com.romankozak.forwardappmobile.data.planning.day.canonicalDayThemeCommitmentId
import com.romankozak.forwardappmobile.features.daymanagement.ui.daythemes.DayTheme
import com.romankozak.forwardappmobile.shared.core.models.day.canonicalDayThemeId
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
class WifiManualThemeRoomTest : WifiDayThemeFixture() {
    private val key = "new-theme"
    private val id get() = canonicalDayThemeId(day.scopeId, key)
    private suspend fun WifiTestNode.create(plan: String = day.scopeId, carry: Boolean = false, title: String = "New") {
        themes().update(plan) { doc ->
            doc.copy(themes = doc.themes + DayTheme(key, plan, title, order = 1, iconKey = "brain",
                budgetPercent = 30, carryForward = carry, comment = "Опис"))
        }
    }

    private suspend fun WifiTestNode.definition() =
        requireNotNull(db.canonicalDayThemeDao().getThemeDefinitionById(key))

    private suspend fun WifiTestNode.semanticRows(): List<Any> {
        val dao = db.orientationDao()
        val subject = dao.requireLiveThemeSubjectId(key)
        val assessment = dao.getAssessmentsFor(listOf(subject)).single()
        return listOf(requireNotNull(dao.getManagedSubject(subject)), requireNotNull(dao.getOrientation(subject)),
            assessment, dao.getAssessmentRevisionsByIds(listOf(assessment.revisionId)).single(),
            requireNotNull(dao.getLegacyMapping("THEME_DEFINITION", key)))
    }

    @Test fun editorCreationRelaysAllEightRowsAndKeepsTheSameIdentity() = runBlocking {
        peers { a, b ->
            WifiTestNode.open(context, prefix + "C", true).use { c ->
                val cId = wifiTestIdentity(tmp.root, "c")
                val bc = bId.confirm(cId.certificate)
                val cb = cId.confirm(bId.certificate)
                suspend fun relay() = (exchange(b, c, bc, cb) as WifiPreferenceRound.Delivered).receipt.manifest
                a.setup()
                assertTrue(delivered(a, b).isFullRoomImage)
                assertTrue(relay().isFullRoomImage)
                a.create()
                assertFalse(delivered(a, b).isFullRoomImage)
                assertFalse(relay().isFullRoomImage)
                assertEquals(a.semanticRows(), c.semanticRows())
                assertEquals(a.definition(), c.definition())
                assertEquals(a.item(id), c.item(id))
                assertEquals(a.member(id), c.member(id))
                assertEquals("DAY_THEME", c.member(id).provenanceSourceType)
                assertEquals(id, c.member(id).provenanceSourceId)
                compareFullMerge(a, c)
                assertEquals(WifiPreferenceRound.Idle, round(a, b))
            }
        }
    }

    @Test fun creationPrecedesTextDailyCarryAndAssignmentChangesInSameRound() = runBlocking {
        peers { a, b ->
            a.setup()
            assertTrue(delivered(a, b).isFullRoomImage)
            a.create(carry = true)
            a.change { if (it.id == id) it.copy(title = "After", budgetPercent = 65, order = 4, colorArgb = 99L) else it }
            a.themes().toggleEntityTheme(day.scopeId, "t0", id)
            val next = canonicalDayThemeId(a.openDay(1), key)
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(a.semanticRows(), b.semanticRows())
            assertEquals(a.definition(), b.definition())
            assertEquals("After", b.definition().title)
            assertEquals(65, b.item(id).budgetPercent)
            assertEquals(30, b.item(next).budgetPercent)
            assertEquals(1L, b.item(next).order)
            assertEquals(b.member(id).id, b.member(next).provenanceSourceId)
            assertEquals(setOf(id), b.memberships()?.get("t0"))
            compareFullMerge(a, b)
        }
    }

    @Test fun newDayAndImmediateRemovalLeaveHistoryInsteadOfAnOrphan() = runBlocking {
        peers { a, b ->
            a.setup()
            assertTrue(delivered(a, b).isFullRoomImage)
            val plan = a.openDay(1)
            val dailyId = canonicalDayThemeId(plan, key)
            a.create(plan)
            a.themes().update(plan) { it.copy(themes = emptyList()) }
            assertFalse(delivered(a, b).isFullRoomImage)
            assertTrue(b.item(dailyId).isDeleted)
            assertEquals("DROPPED", b.member(dailyId).status)
            assertEquals(a.semanticRows(), b.semanticRows())
            compareFullMerge(a, b)
        }
    }

    @Test fun invalidSecondCreationRollsBackTheFirstAndReceiptBeforeRetry() = runBlocking {
        peers { a, b ->
            a.setup()
            val baseline = delivered(a, b)
            val direction = baseline.direction
            a.create()
            a.themes().update(day.scopeId) { doc ->
                doc.copy(themes = doc.themes + DayTheme("another", day.scopeId, "Other", order = 2))
            }
            val frozen = a.store.prepareRecoverable(direction, tmp.root, b.store.receiver(direction), a.full())
                as WifiPreferencePreparation.Ready
            assertFalse(frozen.manifest.isFullRoomImage)
            a.store.withFrozenBody(frozen.manifest, tmp.root) { valid ->
                val body = JsonParser.parseString(valid.readText()).asJsonObject
                val edits = body.getAsJsonArray("dayEdits").filter { it.asJsonObject.get("family").asString == MANUAL_THEME }
                assertEquals(2, edits.size)
                edits.last().asJsonObject.addProperty("result", "0".repeat(64))
                val invalid = tmp.newFile().apply { writeText(body.toString()) }
                val failure = runCatching {
                    b.store.receive(frozen.manifest.copy(sha256 = sha256Hex(invalid.readBytes())),
                        invalid, tmp.root, b.store::applyRoomDelta)
                }.exceptionOrNull()
                assertEquals("Different Day theme creation proof", failure?.message)
                val dao = b.db.orientationDao()
                val subject = a.db.orientationDao().requireLiveThemeSubjectId(key)
                assertNull(b.db.canonicalDayThemeDao().getThemeDefinitionById(key))
                assertNull(b.db.canonicalDayThemeDao().getDayThemeById(id))
                assertNull(b.db.planningDao().getCommitment(canonicalDayThemeCommitmentId(id).value))
                assertNull(dao.getManagedSubject(subject))
                assertNull(dao.getLegacyMapping("THEME_DEFINITION", key))
                assertTrue(dao.getAssessmentsFor(listOf(subject)).isEmpty())
                assertTrue(dao.getAllAssessmentRevisions().none { it.orientationId == subject })
                assertEquals(baseline, b.store.receiver(direction).lastReceipt?.manifest)
            }
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(a.semanticRows(), b.semanticRows())
        }
    }

    @Test fun receiverIdentityCollisionDoesNotReplaceExistingText() = runBlocking {
        peers { a, b ->
            a.setup()
            val baseline = delivered(a, b)
            a.create(title = "A")
            b.create(title = "B")
            val local = b.semanticRows()
            val failure = runCatching { round(a, b) }.exceptionOrNull()
            assertNotNull(failure)
            assertEquals(local, b.semanticRows())
            assertEquals("B", b.definition().title)
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
        }
    }

    @Test fun unrelatedRevisionCannotTravelUnderANewThemeCreation() = runBlocking {
        peers { a, b ->
            a.setup()
            assertTrue(delivered(a, b).isFullRoomImage)
            val dao = a.db.orientationDao()
            val subject = dao.requireLiveThemeSubjectId("theme")
            val current = dao.getAssessmentsFor(listOf(subject)).single()
            val original = dao.getAssessmentRevisionsByIds(listOf(current.revisionId)).single()
            val extra = original.copy(id = "unrelated", source = "USER", effectiveFrom = original.effectiveFrom + 1L,
                recordedAt = original.recordedAt + 1L, updatedAt = original.updatedAt + 1L)
            dao.upsertAssessmentRevisions(listOf(extra))
            a.create()
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals(extra, b.db.orientationDao().getAssessmentRevisionsByIds(listOf(extra.id)).single())
            assertEquals(a.semanticRows(), b.semanticRows())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun completeButUnmarkedInsertsRequireFullRecovery() = runBlocking {
        peers { a, b ->
            a.setup()
            assertTrue(delivered(a, b).isFullRoomImage)
            a.create()
            val sql = a.db.openHelper.writableDatabase
            sql.execSQL("UPDATE day_checkpoint_changes SET family=NULL,manualThemeImage=NULL WHERE family=?",
                arrayOf(MANUAL_THEME))
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals(a.definition(), b.definition())
            assertEquals(a.member(id), b.member(id))
        }
    }
}
