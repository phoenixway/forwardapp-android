package com.romankozak.forwardappmobile.core.sync

import com.google.gson.JsonParser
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
class WifiThemeAppearanceRoomTest : WifiDayThemeFixture() {
    private suspend fun WifiTestNode.definition() =
        requireNotNull(db.canonicalDayThemeDao().getThemeDefinitionById("theme"))

    @Test fun appearanceWithoutCarryAndReverseEditKeepDailyRevisions() = runBlocking {
        peers { a, b ->
            a.setup()
            assertTrue(delivered(a, b).isFullRoomImage)
            assertTrue((round(b, a, true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            val daily = a.item()
            val member = a.member()
            val original = a.definition()
            a.change { it.copy(colorArgb = 0xff128dc0L) }
            a.change { it.copy(iconKey = "mind") }
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(original.version + 2, b.definition().version)
            assertEquals("brain", b.definition().iconKey)
            assertEquals(0xff128dc0L, b.definition().colorArgb)
            assertNull(b.definition().carryRuleJson)
            b.change { it.copy(iconKey = "flag", colorArgb = 0L) }
            assertFalse((round(b, a, true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            assertEquals("target", a.definition().iconKey)
            assertEquals(0L, a.definition().colorArgb)
            assertEquals(b.definition(), a.definition())
            assertEquals(daily, a.item())
            assertEquals(member, a.member())
            compareFullMerge(b, a)
        }
    }

    @Test fun combinedRevisionAndLaterAppearanceRelayKeepSwitchTimeDefaults() = runBlocking {
        peers { a, b ->
            WifiTestNode.open(context, prefix + "C", true).use { c ->
                val cId = wifiTestIdentity(tmp.root, "c")
                val bc = bId.confirm(cId.certificate)
                val cb = cId.confirm(bId.certificate)
                suspend fun relay() = (exchange(b, c, bc, cb) as WifiPreferenceRound.Delivered).receipt.manifest
                a.setup()
                assertTrue(delivered(a, b).isFullRoomImage)
                assertTrue(relay().isFullRoomImage)
                val initial = a.definition()
                a.change { it.copy(carryForward = true, colorArgb = 123L, iconKey = "spark", budgetPercent = 35) }
                val switched = a.definition()
                assertEquals(initial.version + 1, switched.version)
                assertNotNull(switched.carryRuleJson)
                a.change { it.copy(colorArgb = 456L, budgetPercent = 55) }
                a.change { it.copy(iconKey = "target") }
                assertFalse(delivered(a, b).isFullRoomImage)
                assertFalse(relay().isFullRoomImage)
                assertEquals(a.definition(), c.definition())
                assertEquals(456L, c.definition().colorArgb)
                assertEquals("target", c.definition().iconKey)
                assertEquals(switched.carryRuleJson, c.definition().carryRuleJson)
                assertEquals(55, c.item().budgetPercent)
                compareFullMerge(a, c)
                assertEquals(35, c.item(canonicalDayThemeId(c.openDay(1), "theme")).budgetPercent)
            }
        }
    }

    @Test fun sameAppearanceWithoutRuleTakesLaterClockAndBecomesIdle() = runBlocking {
        peers { a, b ->
            a.setup()
            assertTrue(delivered(a, b).isFullRoomImage)
            assertTrue((round(b, a, true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            a.change { it.copy(iconKey = "target") }
            b.change { it.copy(iconKey = "target") }
            val winner = a.definition().copy(updatedAt = maxOf(a.definition().updatedAt, b.definition().updatedAt) + 100)
            a.db.canonicalDayThemeDao().upsertThemeDefinitions(listOf(winner))
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(winner, b.definition())
            assertFalse((round(b, a, true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            assertEquals(winner, a.definition())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun concurrentAppearanceConflictBlocksDeltaAndReverseFullRetry() = runBlocking {
        peers { a, b ->
            a.setup()
            val baseline = delivered(a, b)
            a.change { it.copy(colorArgb = 19L) }
            b.change { it.copy(iconKey = "brain") }
            val localA = a.definition()
            val localB = b.definition()
            val delta = runCatching { round(a, b) }.exceptionOrNull()
            assertNotNull(delta)
            assertTrue((listOfNotNull(delta) + delta!!.suppressed).any {
                it.message.orEmpty().contains("Conflicting Day theme definition")
            })
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            val full = runCatching { round(b, a, true) }.exceptionOrNull()
            assertNotNull(full)
            assertTrue((listOfNotNull(full) + full!!.suppressed).any {
                it.message.orEmpty().contains("Conflicting Day theme appearance")
            })
            assertEquals(localA, a.definition())
            assertEquals(localB, b.definition())
        }
    }

    @Test fun tamperedSecondEditRollsBackWithoutTransmittingCommonText() = runBlocking {
        peers { a, b ->
            a.setup()
            val baseline = delivered(a, b)
            val direction = baseline.direction
            val old = b.definition()
            val subject = b.db.orientationDao().getAllManagedSubjects()
            a.change { it.copy(colorArgb = 21L) }
            a.change { it.copy(iconKey = "brain") }
            val frozen = a.store.prepareRecoverable(direction, tmp.root, b.store.receiver(direction), a.full())
                as WifiPreferencePreparation.Ready
            assertFalse(frozen.manifest.isFullRoomImage)
            a.store.withFrozenBody(frozen.manifest, tmp.root) { valid ->
                val body = JsonParser.parseString(valid.readText()).asJsonObject
                val row = body.getAsJsonArray("dayEdits").single().asJsonObject
                val image = JsonParser.parseString(row.get("image").asString).asJsonObject
                val edits = image.getAsJsonArray("edits")
                assertEquals(2, edits.size())
                assertEquals(setOf("colorArgb", "version", "updatedAt", "digest"), edits[0].asJsonObject.keySet())
                assertEquals(setOf("iconKey", "version", "updatedAt", "digest"), edits[1].asJsonObject.keySet())
                edits[1].asJsonObject.addProperty("iconKey", "target")
                row.addProperty("image", image.toString())
                val invalid = tmp.newFile().apply { writeText(body.toString()) }
                val failure = runCatching {
                    val bad = frozen.manifest.copy(sha256 = sha256Hex(invalid.readBytes()))
                    b.store.receive(bad, invalid, tmp.root, b.store::applyRoomDelta)
                }.exceptionOrNull()
                assertEquals("Incomplete Day theme definition edit", failure?.message)
                assertEquals(old, b.definition())
                assertEquals(baseline, b.store.receiver(direction).lastReceipt?.manifest)
            }
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(a.definition(), b.definition())
            assertEquals(subject, b.db.orientationDao().getAllManagedSubjects())
        }
    }

    @Test fun oversizedAppearanceHistoryRecoversAndResumes() = runBlocking {
        peers { a, b ->
            a.setup()
            assertTrue(delivered(a, b).isFullRoomImage)
            repeat(65) { index -> a.change { it.copy(colorArgb = 1000L + index) } }
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals(a.definition(), b.definition())
            a.change { it.copy(iconKey = "sparkles") }
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(a.definition(), b.definition())
        }
    }
}
