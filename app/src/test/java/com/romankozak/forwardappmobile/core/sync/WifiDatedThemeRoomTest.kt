package com.romankozak.forwardappmobile.core.sync

import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalSnapshot
import com.romankozak.forwardappmobile.data.planning.day.DATED_THEME
import com.romankozak.forwardappmobile.data.planning.day.initialThemeCommitment
import com.romankozak.forwardappmobile.data.planning.toPlanningCommitmentEntity
import com.romankozak.forwardappmobile.data.planning.day.canonicalDayThemeCommitmentId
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
class WifiDatedThemeRoomTest : WifiDayThemeFixture() {
    private suspend fun WifiTestNode.enable() {
        change { it.copy(carryForward = true, budgetPercent = 35, order = 2) }
    }

    @Test fun newDayAndRuleRelayWithSubsequentEditsAndExactOriginalSource() = runBlocking {
        peers { a, b ->
            WifiTestNode.open(context, prefix + "C", true).use { c ->
                val cId = wifiTestIdentity(tmp.root, "c")
                val bc = bId.confirm(cId.certificate)
                val cb = cId.confirm(bId.certificate)
                suspend fun relay() = (exchange(b, c, bc, cb) as WifiPreferenceRound.Delivered).receipt.manifest
                a.setup()
                assertTrue(delivered(a, b).isFullRoomImage)
                assertTrue(relay().isFullRoomImage)
                a.enable()
                val middle = a.openDay(1)
                val target = a.openDay(3)
                val carried = canonicalDayThemeId(target, "theme")
                a.change(target) { it.copy(order = 4, budgetPercent = 65) }
                assertFalse(delivered(a, b).isFullRoomImage)
                assertFalse(relay().isFullRoomImage)
                assertEquals(35, c.item(canonicalDayThemeId(middle, "theme")).budgetPercent)
                assertEquals(65, c.item(carried).budgetPercent)
                assertEquals(4L, c.member(carried).commitmentOrder)
                assertEquals(a.member().id, c.member(carried).provenanceSourceId)
                assertEquals(a.item(carried), c.item(carried))
                assertEquals(a.member(carried), c.member(carried))
                compareFullMerge(a, c)
                assertEquals(WifiPreferenceRound.Idle, round(a, b))
            }
        }
    }

    @Test fun independentPreparationUsesLaterClockAndKeepsOneIdentity() = runBlocking {
        peers { a, b ->
            a.setup()
            a.enable()
            assertTrue(delivered(a, b).isFullRoomImage)
            assertTrue((round(b, a, true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            val next = a.openDay(1, day.start + 100)
            val id = canonicalDayThemeId(next, "theme")
            assertEquals(next, b.openDay(1, day.start + 200))
            assertFalse(delivered(a, b).isFullRoomImage)
            assertFalse((round(b, a, true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            assertEquals(day.start + 200, a.item(id).updatedAt)
            assertEquals(b.item(id), a.item(id))
            assertEquals(b.member(id), a.member(id))
            assertEquals(1, a.db.canonicalDayThemeDao().getDayThemesForDay(next).size)
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            compareFullMerge(a, b)
        }
    }

    @Test fun receivingInitialCarryDoesNotReplaceLocalDayEdits() = runBlocking {
        peers { a, b ->
            a.setup()
            a.enable()
            assertTrue(delivered(a, b).isFullRoomImage)
            val next = b.openDay(1)
            b.change(next) { it.copy(order = 8, budgetPercent = 90) }
            a.openDay(1, day.start + 100)
            val id = canonicalDayThemeId(next, "theme")
            val local = b.item(id)
            val member = b.member(id)
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(local, b.item(id))
            assertEquals(member, b.member(id))
        }
    }

    @Test fun laterIndependentClockRelaysWithoutRevertingTheEditedBudget() = runBlocking {
        peers { a, b ->
            WifiTestNode.open(context, prefix + "C", true).use { c ->
                val cId = wifiTestIdentity(tmp.root, "c")
                val bc = bId.confirm(cId.certificate)
                val cb = cId.confirm(bId.certificate)
                suspend fun relay() = (exchange(b, c, bc, cb) as WifiPreferenceRound.Delivered).receipt.manifest
                a.setup()
                a.enable()
                assertTrue(delivered(a, b).isFullRoomImage)
                val next = b.openDay(1)
                val id = canonicalDayThemeId(next, "theme")
                b.change(next) { it.copy(budgetPercent = 90) }
                val local = b.item(id)
                assertTrue(relay().isFullRoomImage)
                a.openDay(1, day.start + 200)
                assertFalse(delivered(a, b).isFullRoomImage)
                assertFalse(relay().isFullRoomImage)
                assertEquals(local, b.item(id))
                assertEquals(local, c.item(id))
                assertEquals(a.member(id), b.member(id))
                assertEquals(a.member(id), c.member(id))
                compareFullMerge(b, c)
            }
        }
    }

    @Test fun receivingInitialCarryNeverResurrectsATombstone() = runBlocking {
        peers { a, b ->
            a.setup()
            a.enable()
            assertTrue(delivered(a, b).isFullRoomImage)
            val next = b.openDay(1)
            val id = canonicalDayThemeId(next, "theme")
            b.themes().update(next) { it.copy(themes = emptyList()) }
            assertTrue(b.item(id).isDeleted)
            a.openDay(1)
            assertTrue(delivered(a, b).isFullRoomImage)
            b.themes().prepareDay(next, day.start)
            assertTrue(b.item(id).isDeleted)
            assertTrue(b.member(id).isDeleted)
        }
    }

    @Test fun missingRuleOrWrongOriginRollsBackNewDayAndAllowsRetry() = runBlocking {
        peers { a, b ->
            a.setup()
            val baseline = delivered(a, b)
            val direction = baseline.direction
            a.enable()
            val next = a.openDay(1)
            val id = canonicalDayThemeId(next, "theme")
            val frozen = a.store.prepareRecoverable(direction, tmp.root, b.store.receiver(direction), a.full())
                as WifiPreferencePreparation.Ready
            assertFalse(frozen.manifest.isFullRoomImage)
            a.store.withFrozenBody(frozen.manifest, tmp.root) { valid ->
                for (wrongOrigin in listOf(false, true)) {
                    val body = JsonParser.parseString(valid.readText()).asJsonObject
                    val edits = body.getAsJsonArray("dayEdits")
                    fun find(family: String) = edits.first { it.asJsonObject.get("family").asString == family }
                    if (wrongOrigin) find(DATED_THEME).asJsonObject.addProperty("carrySource", "wrong")
                    else edits.remove(find(THEME_DEFINITIONS))
                    val invalid = tmp.newFile().apply { writeText(body.toString()) }
                    val error = runCatching {
                        val bad = frozen.manifest.copy(sha256 = sha256Hex(invalid.readBytes()))
                        b.store.receive(bad, invalid, tmp.root, b.store::applyRoomDelta)
                    }.exceptionOrNull()
                    assertEquals(if (wrongOrigin) "Missing theme carry origin" else "Missing dated theme rule", error?.message)
                    assertNull(b.db.dayPlanDao().getPlanById(next))
                    assertNull(b.db.canonicalDayThemeDao().getDayThemeById(id))
                    assertNull(b.db.planningDao().getCommitment(canonicalDayThemeCommitmentId(id).value))
                    assertEquals(baseline, b.store.receiver(direction).lastReceipt?.manifest)
                }
            }
            assertFalse(delivered(a, b).isFullRoomImage)
            compareFullMerge(a, b)
        }
    }

    @Test fun matchingRawInsertsCannotClaimPreparationEvidence() = runBlocking {
        peers { a, b ->
            a.setup()
            a.enable()
            val next = a.openDay(1, day.start + 4 * 86_400_000L)
            assertTrue(delivered(a, b).isFullRoomImage)
            val id = canonicalDayThemeId(next, "theme")
            val row = a.item().copy(id = id, dayPlanId = next, createdAt = 0, updatedAt = day.start, version = 1)
            val member = row.toCanonicalSnapshot().initialThemeCommitment(
                a.member().orientationId, canonicalDayThemeCommitmentId(themeId))
            a.db.planningDao().upsertCommitment(member.toPlanningCommitmentEntity())
            a.db.canonicalDayThemeDao().insertDayTheme(row)
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals(row, b.item(id))
            assertEquals(a.member(id), b.member(id))
        }
    }

    @Test fun legacyCarryAndSupersededDecisionRemainFullRecoveryBarriers() = runBlocking {
        peers { a, b ->
            a.setup()
            val dao = a.db.canonicalDayThemeDao()
            val definition = requireNotNull(dao.getThemeDefinitionById("theme"))
            dao.upsertThemeDefinitions(listOf(definition.copy(carryForward = true)))
            assertTrue(delivered(a, b).isFullRoomImage)
            val legacy = canonicalDayThemeId(a.openDay(1), "theme")
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals(a.item(legacy), b.item(legacy))
            a.change { it.copy(carryForward = false) }
            a.enable()
            val next = a.openDay(2)
            a.change { it.copy(carryForward = false) }
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals(a.item(canonicalDayThemeId(next, "theme")), b.item(canonicalDayThemeId(next, "theme")))
        }
    }
}
