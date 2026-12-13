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
class WifiDayThemeActivityRoomTest : WifiDayThemeFixture() {
    @Test fun pauseAndReverseResumeKeepAssignmentsAndIntermediateRevisions() = runBlocking {
        peers { a, b ->
            a.setup()
            a.assign("t0", 1)
            assertTrue(delivered(a, b).isFullRoomImage)
            assertTrue((round(b, a, true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            val initial = a.member()
            a.change { it.copy(isActive = false) }
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals("PAUSED", b.member().status)
            assertEquals(initial.version + 1, b.member().version)
            assertFalse(b.item().isActive)
            assertEquals(a.memberships(), b.memberships())
            b.change { it.copy(isActive = true) }
            assertFalse((round(b, a, true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            assertEquals("ACTIVE", a.member().status)
            assertEquals(initial.version + 2, a.member().version)
            assertTrue(a.item().isActive)
            assertEquals(b.item(), a.item())
            assertEquals(b.member(), a.member())
            assertEquals(a.memberships(), b.memberships())
            compareFullMerge(b, a)
        }
    }

    @Test fun pauseResumeBetweenRoundsAdvancesBothRevisions() = runBlocking {
        peers { a, b ->
            a.setup()
            assertTrue(delivered(a, b).isFullRoomImage)
            val initial = b.item()
            val member = b.member()
            a.change { it.copy(isActive = false) }
            a.change { it.copy(budgetPercent = 19) }
            a.change { it.copy(isActive = true) }
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(initial.version + 3, b.item().version)
            assertEquals(member.version + 2, b.member().version)
            assertEquals("ACTIVE", b.member().status)
            assertEquals(19, b.item().budgetPercent)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            compareFullMerge(a, b)
        }
    }

    @Test fun datedCreationPauseReorderAndLaterBudgetRelayWithoutChangingDefaults() = runBlocking {
        peers { a, b ->
            WifiTestNode.open(context, prefix + "C", true).use { c ->
                val cId = wifiTestIdentity(tmp.root, "c")
                val bc = bId.confirm(cId.certificate)
                val cb = cId.confirm(bId.certificate)
                suspend fun relay() = (exchange(b, c, bc, cb) as WifiPreferenceRound.Delivered).receipt.manifest
                a.setup()
                assertTrue(delivered(a, b).isFullRoomImage)
                assertTrue(relay().isFullRoomImage)
                a.change { it.copy(carryForward = true) }
                a.change { it.copy(isActive = false) }
                val next = a.openDay(1)
                val id = canonicalDayThemeId(next, "theme")
                a.change(next) { it.copy(isActive = false, order = 3) }
                a.change(next) { it.copy(budgetPercent = 65) }
                val following = canonicalDayThemeId(a.openDay(2), "theme")
                assertFalse(delivered(a, b).isFullRoomImage)
                assertFalse(relay().isFullRoomImage)
                assertEquals("PAUSED", c.member().status)
                assertEquals("PAUSED", c.member(id).status)
                assertEquals(3L, c.member(id).commitmentOrder)
                assertEquals(65, c.item(id).budgetPercent)
                assertEquals(a.member(id), c.member(id))
                assertEquals(a.item(id), c.item(id))
                assertEquals("ACTIVE", c.member(following).status)
                assertEquals(25, c.item(following).budgetPercent)
                assertEquals(c.member().id, c.member(following).provenanceSourceId)
                compareFullMerge(a, c)
            }
        }
    }

    @Test fun mismatchedStatusAndMissingHistoryRollbackBeforeValidRetry() = runBlocking {
        peers { a, b ->
            a.setup()
            val baseline = delivered(a, b)
            val direction = baseline.direction
            val original = b.item()
            val participant = b.member()
            a.change { it.copy(isActive = false) }
            val frozen = a.store.prepareRecoverable(direction, tmp.root, b.store.receiver(direction), a.full())
                as WifiPreferencePreparation.Ready
            assertFalse(frozen.manifest.isFullRoomImage)
            a.store.withFrozenBody(frozen.manifest, tmp.root) { valid ->
                for (field in listOf("commitmentStatus", "planningPrevious", "previous")) {
                    val body = JsonParser.parseString(valid.readText()).asJsonObject
                    val row = body.getAsJsonArray("dayEdits").single().asJsonObject
                    assertEquals("PAUSED", row.get("commitmentStatus").asString)
                    when (field) {
                        "commitmentStatus" -> row.addProperty(field, "ACTIVE")
                        else -> row.add(field, JsonParser.parseString("[\"" + "0".repeat(64) + "\"]"))
                    }
                    val invalid = tmp.newFile().apply { writeText(body.toString()) }
                    val manifest = frozen.manifest.copy(sha256 = sha256Hex(invalid.readBytes()))
                    val failure = runCatching {
                        b.store.receive(manifest, invalid, tmp.root, b.store::applyRoomDelta)
                    }.exceptionOrNull()
                    val expected = when (field) {
                        "commitmentStatus" -> "Incomplete Day theme projection"
                        "previous" -> "Conflicting Day theme properties"
                        else -> "Conflicting Day theme participation"
                    }
                    assertEquals(expected, failure?.message)
                    assertEquals(original, b.item())
                    assertEquals(participant, b.member())
                    assertEquals(baseline, b.store.receiver(direction).lastReceipt?.manifest)
                }
            }
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(a.member(), b.member())
            assertEquals(a.item(), b.item())
        }
    }

    @Test fun unpairedProjectionRoundTripRequiresFullRecoveryEvenWhenActiveAgain() = runBlocking {
        peers { a, b ->
            a.setup()
            assertTrue(delivered(a, b).isFullRoomImage)
            val initial = a.item()
            val paused = initial.copy(isActive = false, version = initial.version + 1, updatedAt = 2000)
            val active = paused.copy(isActive = true, version = paused.version + 1, updatedAt = 3000)
            val dao = a.db.canonicalDayThemeDao()
            dao.updateDayTheme(paused)
            dao.updateDayTheme(active)
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals(active, b.item())
            assertEquals(a.member(), b.member())
        }
    }

    @Test fun concurrentPauseAndReorderDoNotOverwriteLocalParticipation() = runBlocking {
        peers { a, b ->
            a.setup()
            val baseline = delivered(a, b)
            a.change { it.copy(isActive = false) }
            b.change { it.copy(order = 2) }
            val local = b.member()
            val conflict = runCatching { round(a, b) }.exceptionOrNull()
            assertNotNull(conflict)
            assertTrue((listOfNotNull(conflict) + conflict!!.suppressed).any {
                it.message.orEmpty().contains("Conflicting Day theme properties")
            })
            assertEquals(local, b.member())
            assertTrue(b.item().isActive)
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            val full = runCatching { round(b, a, true) }.exceptionOrNull()
            assertNotNull(full)
            assertTrue((listOfNotNull(full) + full!!.suppressed).any {
                it.message.orEmpty().contains("Equal-version Planning commitment divergence")
            })
            assertEquals("PAUSED", a.member().status)
            assertFalse(a.item().isActive)
        }
    }
}
