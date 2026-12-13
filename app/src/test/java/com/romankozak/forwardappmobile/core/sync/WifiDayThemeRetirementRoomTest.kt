package com.romankozak.forwardappmobile.core.sync

import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningCommitmentRelationRepository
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
class WifiDayThemeRetirementRoomTest : WifiDayThemeFixture() {
    private val other get() = canonicalDayThemeId(day.scopeId, "second")

    private suspend fun WifiTestNode.remove(plan: String = day.scopeId) {
        val id = canonicalDayThemeId(plan, "theme")
        themes().update(plan) { document ->
            document.copy(themes = document.themes.filterNot { it.id == id },
                assignments = document.assignments.mapNotNull { assignment ->
                    assignment.copy(themeIds = assignment.themeIds - id).takeIf { it.themeIds.isNotEmpty() }
                })
        }
    }

    private suspend fun WifiTestNode.linked() {
        setup()
        themes().update(day.scopeId) { doc ->
            doc.copy(themes = doc.themes + DayTheme("second", day.scopeId, "Second", order = 1, carryForward = false))
        }
        val links = CanonicalPlanningCommitmentRelationRepository(db)
        links.addRelation(canonicalDayThemeCommitmentId(other), canonicalDayThemeCommitmentId(themeId), now = 2000)
        assign("t0", 1)
    }

    @Test fun removalRelaysBothTombstonesAndPreservesOtherMemberships() = runBlocking {
        peers { a, b ->
            WifiTestNode.open(context, prefix + "C", true).use { c ->
                val cId = wifiTestIdentity(tmp.root, "c")
                val bc = bId.confirm(cId.certificate)
                val cb = cId.confirm(bId.certificate)
                suspend fun relay() = (exchange(b, c, bc, cb) as WifiPreferenceRound.Delivered).receipt.manifest
                a.linked()
                a.themes().update(day.scopeId) { doc ->
                    doc.copy(assignments = doc.assignments.map { it.copy(themeIds = it.themeIds + other) })
                }
                assertTrue(delivered(a, b).isFullRoomImage)
                assertTrue(relay().isFullRoomImage)
                val original = b.member()
                a.change { if (it.id == themeId) it.copy(isActive = false, order = 4) else it }
                a.change { if (it.id == themeId) it.copy(budgetPercent = 12) else it }
                a.remove()
                assertFalse(delivered(a, b).isFullRoomImage)
                assertFalse(relay().isFullRoomImage)
                assertTrue(c.item().isDeleted)
                assertFalse(c.item().isActive)
                assertEquals(12, c.item().budgetPercent)
                assertEquals("DROPPED", c.member().status)
                assertTrue(c.member().isDeleted)
                assertEquals(original.version + 2, c.member().version)
                assertEquals(a.item(), c.item())
                assertEquals(a.member(), c.member())
                assertEquals(setOf(other), c.memberships()?.get("t0"))
                assertTrue(c.db.planningCommitmentRelationDao().getAll().single().isDeleted)
                assertFalse(c.member(other).isDeleted)
                assertTrue(c.db.canonicalDayThemeDao().hasLiveThemeDefinition("theme"))
                compareFullMerge(a, c)
                assertEquals(WifiPreferenceRound.Idle, round(a, b))
            }
        }
    }

    @Test fun removingExistingCarriedOccurrenceSurvivesRepeatedPreparation() = runBlocking {
        peers { a, b ->
            a.setup()
            a.change { it.copy(carryForward = true) }
            val next = a.openDay(1)
            val id = canonicalDayThemeId(next, "theme")
            assertTrue(delivered(a, b).isFullRoomImage)
            val source = b.member()
            a.remove(next)
            assertFalse(delivered(a, b).isFullRoomImage)
            repeat(2) { b.themes().prepareDay(next, day.start) }
            assertTrue(b.item(id).isDeleted)
            assertTrue(b.member(id).isDeleted)
            assertEquals(source, b.member())
            assertEquals(source.id, b.member(id).provenanceSourceId)
            compareFullMerge(a, b)
            val following = canonicalDayThemeId(b.openDay(2), "theme")
            assertFalse(b.item(following).isDeleted)
            assertEquals(source.id, b.member(following).provenanceSourceId)
        }
    }

    @Test fun preparationAndRemovalInOneRoundLeaveAnExplicitTombstone() = runBlocking {
        peers { a, b ->
            a.setup()
            a.change { it.copy(carryForward = true) }
            assertTrue(delivered(a, b).isFullRoomImage)
            val plan = a.openDay(1)
            val id = canonicalDayThemeId(plan, "theme")
            a.remove(plan)
            assertFalse(delivered(a, b).isFullRoomImage)
            b.themes().prepareDay(plan, day.start)
            assertTrue(b.item(id).isDeleted)
            assertEquals(a.member(id), b.member(id))
            compareFullMerge(a, b)
        }
    }

    @Test fun missingAssignmentOrRelationOrWrongStatusRollsBackAndAllowsRetry() = runBlocking {
        peers { a, b ->
            a.linked()
            val baseline = delivered(a, b)
            val direction = baseline.direction
            val initial = b.item()
            val member = b.member()
            a.remove()
            val frozen = a.store.prepareRecoverable(direction, tmp.root, b.store.receiver(direction), a.full())
                as WifiPreferencePreparation.Ready
            assertFalse(frozen.manifest.isFullRoomImage)
            a.store.withFrozenBody(frozen.manifest, tmp.root) { valid ->
                for (family in listOf(ASSIGNMENTS, COMPOSITION, DAY_THEMES)) {
                    val body = JsonParser.parseString(valid.readText()).asJsonObject
                    val edits = body.getAsJsonArray("dayEdits")
                    val row = edits.single { it.asJsonObject.get("family").asString == family }
                    if (family == DAY_THEMES) row.asJsonObject.addProperty("commitmentStatus", "ACTIVE")
                    else assertTrue(edits.remove(row))
                    val invalid = tmp.newFile().apply { writeText(body.toString()) }
                    val manifest = frozen.manifest.copy(sha256 = sha256Hex(invalid.readBytes()))
                    val failure = runCatching {
                        b.store.receive(manifest, invalid, tmp.root, b.store::applyRoomDelta)
                    }.exceptionOrNull()
                    val message = when (family) {
                        ASSIGNMENTS -> "Retired Day theme still has assignments"
                        COMPOSITION -> "Retired Day theme still has composition links"
                        else -> "Incomplete Day theme projection"
                    }
                    assertEquals(message, failure?.message)
                    assertEquals(initial, b.item())
                    assertEquals(member, b.member())
                    assertEquals(setOf(themeId), b.memberships()?.get("t0"))
                    assertFalse(b.db.planningCommitmentRelationDao().getAll().single().isDeleted)
                    assertEquals(baseline, b.store.receiver(direction).lastReceipt?.manifest)
                }
            }
            assertFalse(delivered(a, b).isFullRoomImage)
            assertTrue(b.item().isDeleted)
            assertTrue(b.memberships()!!.isEmpty())
            assertTrue(b.db.planningCommitmentRelationDao().getAll().single().isDeleted)
        }
    }

    @Test fun receiverOnlyAssignmentBlocksBothDeltaAndFullRemoval() = runBlocking {
        peers { a, b ->
            a.setup()
            val baseline = delivered(a, b)
            b.assign("t0", 1)
            a.remove()
            val failure = runCatching { round(a, b) }.exceptionOrNull()
            assertNotNull(failure)
            assertTrue((listOfNotNull(failure) + failure!!.suppressed).any {
                it.message.orEmpty().contains("Retired Day theme still has assignments")
            })
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertFalse(b.item().isDeleted)
            assertEquals(setOf(themeId), b.memberships()?.get("t0"))
            WifiTestNode.open(context, prefix + "C", true).use { c ->
                val cId = wifiTestIdentity(tmp.root, "c")
                // The new direction has no cursor. The full import must also roll back.
                val bc = bId.confirm(cId.certificate)
                val cb = cId.confirm(bId.certificate)
                c.setup()
                c.remove()
                val full = runCatching { exchange(c, b, cb, bc) }.exceptionOrNull()
                assertNotNull(full)
                assertTrue((listOfNotNull(full) + full!!.suppressed).any {
                    it.message.orEmpty().contains("Retired Day theme still has assignments")
                })
                assertFalse(b.member().isDeleted)
                assertFalse(b.item().isDeleted)
            }
        }
    }

    @Test fun equalDailyRevisionBudgetVersusRemovalCannotBeDecidedByTimestamp() = runBlocking {
        peers { a, b ->
            a.setup()
            assertTrue(delivered(a, b).isFullRoomImage)
            a.change { it.copy(budgetPercent = 55) }
            b.remove()
            val full = runCatching { round(b, a, true) }.exceptionOrNull()
            assertNotNull(full)
            assertTrue((listOfNotNull(full) + full!!.suppressed).any {
                it.message.orEmpty().contains("Conflicting Day theme retirement")
            })
            assertEquals(55, a.item().budgetPercent)
            assertFalse(a.member().isDeleted)
        }
    }

    @Test fun newerLocalBudgetCannotSurviveWithADroppedCommitmentInFullMerge() = runBlocking {
        peers { a, b ->
            a.setup()
            assertTrue(delivered(a, b).isFullRoomImage)
            a.change { it.copy(budgetPercent = 35) }
            a.change { it.copy(budgetPercent = 45) }
            b.remove()
            val full = runCatching { round(b, a, true) }.exceptionOrNull()
            assertNotNull(full)
            assertTrue((listOfNotNull(full) + full!!.suppressed).any {
                it.message.orEmpty().contains("Inconsistent Day theme retirement")
            })
            assertEquals(45, a.item().budgetPercent)
            assertFalse(a.member().isDeleted)
        }
    }
}
