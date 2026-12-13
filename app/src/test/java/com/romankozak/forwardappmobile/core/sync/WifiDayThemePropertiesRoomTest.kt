package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalSnapshot
import com.romankozak.forwardappmobile.data.daythemes.CanonicalDayThemeBootstrapper
import com.romankozak.forwardappmobile.data.orientation.CanonicalOrientationBootstrapper
import com.romankozak.forwardappmobile.data.orientation.ThemeOrientationBridge
import com.romankozak.forwardappmobile.data.planning.day.CanonicalDayPlanningAdapter
import com.romankozak.forwardappmobile.data.planning.day.PersonalPlanningDay
import com.romankozak.forwardappmobile.data.planning.day.CanonicalDayThemePlanningAdapter
import com.romankozak.forwardappmobile.data.planning.day.canonicalDayThemeCommitmentId
import com.romankozak.forwardappmobile.data.recurrence.CanonicalRecurrenceMaterializationAdapter
import com.romankozak.forwardappmobile.data.recurrence.recurrencePlanningSources
import com.romankozak.forwardappmobile.features.daymanagement.ui.daythemes.DayTheme
import com.romankozak.forwardappmobile.features.daymanagement.ui.daythemes.DayThemeRepository
import com.romankozak.forwardappmobile.shared.core.models.day.canonicalDayThemeId
import com.romankozak.forwardappmobile.sync.*
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

abstract class WifiDayThemeFixture : WifiDayCheckpointFixture() {
    internal fun WifiTestNode.themes(): DayThemeRepository {
        val dao = db.canonicalDayThemeDao()
        val bootstrap = CanonicalOrientationBootstrapper(db, db.orientationDao(), db.goalDao(), db.mainBeaconDao(),
            db.arcQuestDao(), dao, CanonicalDayThemeBootstrapper(db, db.dayThemeDocumentDao(), dao))
        val bridge = ThemeOrientationBridge(db.orientationDao(), dao, bootstrap)
        return DayThemeRepository(db, dao, bridge,
            CanonicalDayThemePlanningAdapter(db.planningDao(), bridge, mockk(relaxed = true), db))
    }

    internal suspend fun WifiTestNode.item(id: String = themeId) =
        requireNotNull(db.canonicalDayThemeDao().getDayThemeById(id))

    internal suspend fun WifiTestNode.member(id: String = themeId) =
        requireNotNull(db.planningDao().getCommitment(canonicalDayThemeCommitmentId(id).value))

    internal suspend fun WifiTestNode.change(plan: String = day.scopeId, transform: (DayTheme) -> DayTheme) {
        themes().update(plan) { it.copy(themes = it.themes.map(transform)) }
    }

    internal suspend fun WifiTestNode.openDay(offset: Long, now: Long = day.start): String {
        val key = PersonalPlanningDay(day.date.plusDays(offset), day.zone)
        CanonicalDayPlanningAdapter(db, db.dayPlanDao(), db.planningDao(), db.dayPlanningScopeExtensionDao(),
            mockk(relaxed = true)).createOrUpdate(key.start, null, day.start, key.zone)
        themes().prepareDay(key.scopeId, now)
        return key.scopeId
    }

    internal suspend fun WifiTestNode.setup() {
        seed(1)
        addTheme()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class WifiDayThemePropertiesRoomTest : WifiDayThemeFixture() {
    @Test fun budgetOnlyPreservesPlanningClockAndCanBeEditedInReverse() = runBlocking {
        peers { a, b ->
            a.setup()
            assertTrue(delivered(a, b).isFullRoomImage)
            assertTrue((round(b, a, true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            val member = a.member()
            a.change { it.copy(budgetPercent = 0) }
            a.assign("t0", 1)
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(member, b.member())
            assertEquals(a.memberships(), b.memberships())
            assertEquals(0, b.item().budgetPercent)
            b.change { it.copy(budgetPercent = 100) }
            assertFalse((round(b, a, true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            assertEquals(100, a.item().budgetPercent)
            assertEquals(member, a.member())
        }
    }

    @Test fun twoThemeReorderAndLaterBudgetRelayAsOneConsistentProjection() = runBlocking {
        peers { a, b ->
            WifiTestNode.open(context, prefix + "C", true).use { c ->
                val cId = wifiTestIdentity(tmp.root, "c")
                val bc = bId.confirm(cId.certificate)
                val cb = cId.confirm(bId.certificate)
                suspend fun relay() = (exchange(b, c, bc, cb) as WifiPreferenceRound.Delivered).receipt.manifest
                a.setup()
                a.themes().update(day.scopeId) { doc ->
                    doc.copy(themes = doc.themes + DayTheme("second", day.scopeId, "Second", order = 1, carryForward = false))
                }
                val second = canonicalDayThemeId(day.scopeId, "second")
                assertTrue(delivered(a, b).isFullRoomImage)
                assertTrue(relay().isFullRoomImage)
                a.change { it.copy(order = 1L - it.order) }
                a.change { if (it.id == themeId) it.copy(budgetPercent = 40) else it }
                assertFalse(delivered(a, b).isFullRoomImage)
                assertFalse(relay().isFullRoomImage)
                assertEquals(1L, c.member().commitmentOrder)
                assertEquals(0L, c.member(second).commitmentOrder)
                assertEquals(40, c.item().budgetPercent)
                for (id in listOf(themeId, second)) {
                    assertEquals(a.item(id), c.item(id))
                    assertEquals(a.member(id), c.member(id))
                }
                compareFullMerge(a, c)
                assertEquals(WifiPreferenceRound.Idle, round(a, b))
            }
        }
    }

    @Test fun dailyEditsDoNotRewriteDatedCarryDefaultsOrItsOrigin() = runBlocking {
        peers { a, b ->
            a.setup()
            a.change { it.copy(carryForward = true) }
            val original = a.db.canonicalDayThemeDao().getThemeDefinitionById("theme")
            assertNotNull(original?.carryRuleJson)
            assertTrue(delivered(a, b).isFullRoomImage)
            a.change { it.copy(budgetPercent = 65, order = 3) }
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(original, b.db.canonicalDayThemeDao().getThemeDefinitionById("theme"))
            val next = a.tomorrow(CanonicalRecurrenceMaterializationAdapter(a.db, Dispatchers.Unconfined, recurrencePlanningSources(a.db)))
            a.themes().prepareDay(next, day.start)
            val carried = canonicalDayThemeId(next, "theme")
            assertEquals(25, a.item(carried).budgetPercent)
            assertEquals(0L, a.item(carried).order)
            assertFalse(delivered(a, b).isFullRoomImage)
            val origin = b.member(carried).provenanceSourceId
            assertEquals(a.member().id, origin)
            a.change(next) { it.copy(order = 2, budgetPercent = 15) }
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(origin, b.member(carried).provenanceSourceId)
            assertEquals(15, b.item(carried).budgetPercent)
            assertEquals(2L, b.member(carried).commitmentOrder)
            assertEquals(65, b.item().budgetPercent)
            compareFullMerge(a, b)
        }
    }

    @Test fun missingOrderEvidenceRollsBackAndValidRetryCommits() = runBlocking {
        peers { a, b ->
            a.setup()
            val baseline = delivered(a, b)
            val direction = baseline.direction
            a.change { it.copy(order = 5, budgetPercent = 35) }
            val frozen = a.store.prepareRecoverable(direction, tmp.root, b.store.receiver(direction), a.full())
                as WifiPreferencePreparation.Ready
            assertFalse(frozen.manifest.isFullRoomImage)
            a.store.withFrozenBody(frozen.manifest, tmp.root) { valid ->
                val body = JsonParser.parseString(valid.readText()).asJsonObject
                val row = body.getAsJsonArray("dayEdits").single().asJsonObject
                for (field in listOf("planningPrevious", "version", "updatedAt", "commitmentOrder")) assertNotNull(row.remove(field))
                val invalid = tmp.newFile().apply { writeText(body.toString()) }
                val manifest = frozen.manifest.copy(sha256 = sha256Hex(invalid.readBytes()))
                val failure = runCatching {
                    b.store.receive(manifest, invalid, tmp.root, b.store::applyRoomDelta)
                }.exceptionOrNull()
                assertEquals("Incomplete Day theme projection", failure?.message)
                assertEquals(25, b.item().budgetPercent)
                assertEquals(0L, b.member().commitmentOrder)
                assertEquals(baseline, b.store.receiver(direction).lastReceipt?.manifest)
            }
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(a.member(), b.member())
            assertEquals(a.item(), b.item())
        }
    }

    @Test fun equalRevisionDifferentBudgetsBlockDeltaAndFullRetry() = runBlocking {
        for (full in listOf(false, true)) {
            try {
                peers { a, b ->
                    a.setup()
                    if (full) b.setup() else delivered(a, b)
                    a.change { it.copy(budgetPercent = 55) }
                    b.change { it.copy(budgetPercent = 60) }
                    val failure = runCatching { round(a, b) }.exceptionOrNull()
                    assertNotNull(failure)
                    assertTrue((listOfNotNull(failure) + failure!!.suppressed).any {
                        it.message.orEmpty().contains("Conflicting Day theme properties")
                    })
                    assertEquals(60, b.item().budgetPercent)
                }
            } finally {
                cleanup()
            }
        }
    }

    @Test fun fullBudgetCheckDoesNotMistakeStaleProjectionForAnOrderConflict() = runBlocking {
        peers { a, b ->
            a.setup()
            assertTrue(delivered(a, b).isFullRoomImage)
            val committed = a.item().toCanonicalSnapshot()
            b.db.canonicalDayThemeDao().projectPlanningFields(themeId, 9, true)
            b.db.withTransaction {
                b.db.requireCompatibleDayText(SnapshotBundle(dayThemes = listOf(committed)))
            }
            assertEquals(9L, b.item().order)
            assertEquals(committed.order, b.member().commitmentOrder)
        }
    }

    @Test fun sameRevisionOrderConflictBlocksFullRecoveryInPlanning() = runBlocking {
        peers { a, b ->
            a.setup()
            assertTrue(delivered(a, b).isFullRoomImage)
            a.change { it.copy(order = 1) }
            b.change { it.copy(order = 2) }
            // No reverse baseline exists, so this attempts a full merge.
            val failure = runCatching { round(b, a, true) }.exceptionOrNull()
            assertNotNull(failure)
            assertTrue((listOfNotNull(failure) + failure!!.suppressed).any {
                it.message.orEmpty().contains("Equal-version Planning commitment divergence")
            })
            assertEquals(1L, a.member().commitmentOrder)
            assertEquals(1L, a.item().order)
        }
    }

    @Test fun carrySwitchUsesDeltaWhileActivationStillRequiresFullRecovery() = runBlocking {
        peers { a, b ->
            a.setup()
            assertTrue(delivered(a, b).isFullRoomImage)
            a.change { it.copy(carryForward = true) }
            assertFalse(delivered(a, b).isFullRoomImage)
            assertTrue(requireNotNull(b.db.canonicalDayThemeDao().getThemeDefinitionById("theme")).carryForward)
            a.change { it.copy(isActive = false) }
            assertTrue(delivered(a, b).isFullRoomImage)
            assertFalse(b.item().isActive)
            assertEquals("PAUSED", b.member().status)
        }
    }
}
