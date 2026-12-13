package com.romankozak.forwardappmobile.core.sync

import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalSnapshot
import com.romankozak.forwardappmobile.data.planning.day.CanonicalDayPlanningAdapter
import com.romankozak.forwardappmobile.data.planning.day.PersonalPlanningDay
import com.romankozak.forwardappmobile.shared.core.models.day.canonicalDayThemeId
import com.romankozak.forwardappmobile.sync.*
import io.mockk.mockk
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
class WifiThemeCarryRoomTest : WifiDayThemeFixture() {
    private suspend fun WifiTestNode.definition() =
        requireNotNull(db.canonicalDayThemeDao().getThemeDefinitionById("theme"))

    private suspend fun WifiTestNode.decisions() =
        requireNotNull(definition().toCanonicalSnapshot().carryRule).decisions

    private suspend fun WifiTestNode.openDay(offset: Long): String {
        val key = PersonalPlanningDay(day.date.plusDays(offset), day.zone)
        CanonicalDayPlanningAdapter(db, db.dayPlanDao(), db.planningDao(), db.dayPlanningScopeExtensionDao(),
            mockk(relaxed = true)).createOrUpdate(key.start, null, day.start, key.zone)
        themes().prepareDay(key.scopeId, day.start)
        return key.scopeId
    }

    @Test fun relayUsesSwitchTimeDefaultsAndKeepsAnAlreadyPreparedDay() = runBlocking {
        peers { a, b ->
            WifiTestNode.open(context, prefix + "C", true).use { c ->
                val cId = wifiTestIdentity(tmp.root, "c")
                val bc = bId.confirm(cId.certificate)
                val cb = cId.confirm(bId.certificate)
                suspend fun relay() = (exchange(b, c, bc, cb) as WifiPreferenceRound.Delivered).receipt.manifest
                a.setup()
                assertTrue(delivered(a, b).isFullRoomImage)
                assertTrue(relay().isFullRoomImage)
                a.change { it.copy(carryForward = true, budgetPercent = 35, order = 4) }
                a.change { it.copy(budgetPercent = 60, order = 1) }
                assertFalse(delivered(a, b).isFullRoomImage)
                assertFalse(relay().isFullRoomImage)
                assertEquals(a.definition(), c.definition())
                assertEquals(60, c.item().budgetPercent)
                compareFullMerge(a, c)
                val next = canonicalDayThemeId(c.openDay(1), "theme")
                val carried = c.item(next)
                val member = c.member(next)
                assertEquals(35, carried.budgetPercent)
                assertEquals(4L, carried.order)
                assertEquals(c.member().id, member.provenanceSourceId)
                a.change { it.copy(carryForward = false) }
                assertFalse(delivered(a, b).isFullRoomImage)
                assertFalse(relay().isFullRoomImage)
                assertEquals(carried, c.item(next))
                assertEquals(member, c.member(next))
                assertTrue(c.db.canonicalDayThemeDao().getDayThemesForDay(c.openDay(2)).isEmpty())
                assertEquals(WifiPreferenceRound.Idle, round(a, b))
            }
        }
    }

    @Test fun coalescedSwitchesReplaceOnlyTheDatedSuffixAndReverseFromIntermediateState() = runBlocking {
        peers { a, b ->
            a.setup()
            a.change { it.copy(carryForward = true) }
            val second = a.openDay(1)
            val third = a.openDay(2)
            val original = a.decisions().single()
            assertTrue(delivered(a, b).isFullRoomImage)
            assertTrue((round(b, a, true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            a.change(third) { it.copy(carryForward = false) }
            a.change(second) { it.copy(carryForward = false) }
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(listOf(day.scopeId, second), b.decisions().map { it.sourceDayPlanId })
            assertEquals(original, b.decisions().first())
            assertFalse(b.definition().carryForward)
            b.change(second) { it.copy(carryForward = true, budgetPercent = 45) }
            assertFalse((round(b, a, true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            assertEquals(b.definition(), a.definition())
            assertEquals(original, a.decisions().first())
            assertEquals(45, a.decisions().last().budgetPercent)
            assertEquals(25, a.item(canonicalDayThemeId(third, "theme")).budgetPercent)
            compareFullMerge(b, a)
        }
    }

    @Test fun independentSameVersionDifferentDatesBlockDeltaAndFullMerge() = runBlocking {
        peers { a, b ->
            a.setup()
            a.change { it.copy(carryForward = true) }
            val second = a.openDay(1)
            val baseline = delivered(a, b)
            a.change { it.copy(carryForward = false) }
            b.change(second) { it.copy(carryForward = false) }
            val localA = a.definition()
            val localB = b.definition()
            assertEquals(localA.version, localB.version)
            assertNotEquals(localA.carryRuleJson, localB.carryRuleJson)
            val failure = runCatching { round(a, b) }.exceptionOrNull()
            assertNotNull(failure)
            assertTrue((listOfNotNull(failure) + failure!!.suppressed).any {
                it.message.orEmpty().contains("Conflicting Day theme carry rule")
            })
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            val full = runCatching { round(b, a, true) }.exceptionOrNull()
            assertNotNull(full)
            assertTrue((listOfNotNull(full) + full!!.suppressed).any {
                it.message.orEmpty().contains("Concurrent Day Theme carry rule edits")
            })
            assertEquals(localA, a.definition())
            assertEquals(localB, b.definition())
        }
    }

    @Test fun identicalConcurrentIntentTakesLaterClockAndDoesNotLoop() = runBlocking {
        peers { a, b ->
            a.setup()
            assertTrue(delivered(a, b).isFullRoomImage)
            assertTrue((round(b, a, true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            a.change { it.copy(carryForward = true) }
            b.change { it.copy(carryForward = true) }
            val winner = a.definition().copy(updatedAt = maxOf(a.definition().updatedAt, b.definition().updatedAt) + 100)
            a.db.canonicalDayThemeDao().upsertThemeDefinitions(listOf(winner))
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(winner, b.definition())
            assertFalse((round(b, a, true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            assertEquals(winner, a.definition())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun invalidSecondDecisionRollsBackTheFirstAndAllowsValidRetry() = runBlocking {
        peers { a, b ->
            a.setup()
            val baseline = delivered(a, b)
            val direction = baseline.direction
            val old = b.definition()
            a.change { it.copy(carryForward = true) }
            a.change { it.copy(carryForward = false) }
            val frozen = a.store.prepareRecoverable(direction, tmp.root, b.store.receiver(direction), a.full())
                as WifiPreferencePreparation.Ready
            assertFalse(frozen.manifest.isFullRoomImage)
            a.store.withFrozenBody(frozen.manifest, tmp.root) { valid ->
                val body = JsonParser.parseString(valid.readText()).asJsonObject
                val row = body.getAsJsonArray("dayEdits").single().asJsonObject
                val image = JsonParser.parseString(row.get("image").asString).asJsonObject
                val edits = image.getAsJsonArray("edits")
                assertEquals(2, edits.size())
                edits[1].asJsonObject.getAsJsonObject("decision").addProperty("afterDayStartMillis", day.start + 1)
                row.addProperty("image", image.toString())
                val invalid = tmp.newFile().apply { writeText(body.toString()) }
                val failure = runCatching {
                    val bad = frozen.manifest.copy(sha256 = sha256Hex(invalid.readBytes()))
                    b.store.receive(bad, invalid, tmp.root, b.store::applyRoomDelta)
                }.exceptionOrNull()
                assertEquals("Mismatched Day theme carry source", failure?.message)
                assertEquals(old, b.definition())
                assertEquals(baseline, b.store.receiver(direction).lastReceipt?.manifest)
            }
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(a.definition(), b.definition())
            assertFalse(b.decisions().single().enabled)
        }
    }

    @Test fun firstDatedSwitchKeepsLegacyPolicyForEarlierDays() = runBlocking {
        peers { a, b ->
            a.setup()
            a.db.canonicalDayThemeDao().upsertThemeDefinitions(listOf(a.definition().copy(carryForward = true)))
            val next = a.openDay(1)
            assertTrue(delivered(a, b).isFullRoomImage)
            a.change(next) { it.copy(carryForward = false) }
            assertFalse(delivered(a, b).isFullRoomImage)
            val rule = requireNotNull(b.definition().toCanonicalSnapshot().carryRule)
            assertTrue(rule.legacyEnabled)
            assertTrue(rule.switchOn(day.start))
            assertFalse(rule.switchOn(rule.decisions.single().afterDayStartMillis))
            assertEquals(next, rule.decisions.single().sourceDayPlanId)
            assertTrue(b.db.canonicalDayThemeDao().getDayThemesForDay(b.openDay(2)).isEmpty())
        }
    }

    @Test fun boundedSwitchHistoryRecoversThenResumesDeltas() = runBlocking {
        peers { a, b ->
            a.setup()
            assertTrue(delivered(a, b).isFullRoomImage)
            repeat(65) { a.change { theme -> theme.copy(carryForward = !theme.carryForward) } }
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals(a.definition(), b.definition())
            assertTrue(b.definition().carryForward)
            a.change { it.copy(carryForward = false) }
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(a.definition(), b.definition())
            assertFalse(b.definition().carryForward)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun colorAndSwitchInSameSaveStillRequireFullRecovery() = runBlocking {
        peers { a, b ->
            a.setup()
            assertTrue(delivered(a, b).isFullRoomImage)
            a.change { it.copy(colorArgb = 88L, carryForward = true) }
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals(88L, b.definition().colorArgb)
            assertEquals(a.decisions(), b.decisions())
        }
    }
}
