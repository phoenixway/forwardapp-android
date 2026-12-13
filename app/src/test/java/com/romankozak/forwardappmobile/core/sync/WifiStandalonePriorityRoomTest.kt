package com.romankozak.forwardappmobile.core.sync

import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayFocusItem
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayFocusType
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningReferenceRepository
import com.romankozak.forwardappmobile.data.planning.day.DayPriorityRepository
import com.romankozak.forwardappmobile.data.planning.day.DayTaskRealizationRepository
import com.romankozak.forwardappmobile.data.recurrence.*
import com.romankozak.forwardappmobile.data.repository.DayFocusesRepository
import com.romankozak.forwardappmobile.shared.core.models.recurrence.*
import com.romankozak.forwardappmobile.sync.*
import kotlinx.coroutines.Dispatchers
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
class WifiStandalonePriorityRoomTest : WifiDayCheckpointFixture() {
    private fun WifiTestNode.priorities() =
        DayPriorityRepository(db, DayFocusesRepository(db), CanonicalPlanningReferenceRepository(db))

    private suspend fun WifiTestNode.sourced() =
        priorities().create(day.scopeId, "o", "Important", DayFocusType.RESPONSIBILITY)

    private suspend fun WifiTestNode.item(id: String) =
        requireNotNull(db.dayFocusItemDao().getByIdForCanonicalRecurrenceSync(id))

    private suspend fun WifiTestNode.edit(id: String, budget: Int?, type: DayFocusType = DayFocusType.FOCUS) =
        DayFocusesRepository(db).updateItem(item(id), "Edited", "today", emptyList(), type, budget)

    @Test fun sourceAndQuickCreationRelayWithOrderThemeAndSameDayTask() = runBlocking {
        peers { a, b ->
            WifiTestNode.open(context, prefix + "C", true).use { c ->
                val cId = wifiTestIdentity(tmp.root, "c")
                val bc = bId.confirm(cId.certificate)
                val cb = cId.confirm(bId.certificate)
                suspend fun relay() = (exchange(b, c, bc, cb) as WifiPreferenceRound.Delivered).receipt.manifest
                a.seed(1)
                a.orientation()
                a.addTheme()
                assertTrue(delivered(a, b).isFullRoomImage)
                assertTrue(relay().isFullRoomImage)
                val source = a.sourced()
                val repo = DayFocusesRepository(a.db)
                val quick = repo.addItem(day.scopeId, "Quick", null, emptyList(), DayFocusType.FOCUS, 2, null)
                a.edit(source.id, 35, DayFocusType.RESPONSIBILITY)
                repo.reorderItems(listOf(quick, source, a.item("p")))
                DayTaskRealizationRepository(a.db).toggle("t0", source.id)
                a.assign(source.id, 1)
                assertFalse(delivered(a, b).isFullRoomImage)
                assertFalse(relay().isFullRoomImage)
                assertEquals(a.item(source.id), c.item(source.id))
                assertEquals(quick.id, c.db.dayFocusItemDao().getAllSync().first().id)
                assertEquals("o", c.db.planningReferenceDao().getForOwner("DAY_FOCUS", source.id).single().targetId)
                assertTrue(c.db.planningReferenceDao().getForOwner("DAY_FOCUS", quick.id).isEmpty())
                assertEquals(a.memberships(), c.memberships())
                assertEquals(a.db.dayTaskDao().getTaskById("t0"), c.db.dayTaskDao().getTaskById("t0"))
                compareFullMerge(a, c)
                assertEquals(WifiPreferenceRound.Idle, round(a, b))
            }
        }
    }

    @Test fun budgetTypeAndOrderChangesCanBeReversedAndCleared() = runBlocking {
        peers { a, b ->
            a.seed(0)
            a.orientation()
            val source = a.sourced()
            assertTrue(delivered(a, b).isFullRoomImage)
            assertTrue((round(b, a, true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            a.edit(source.id, 45)
            DayFocusesRepository(a.db).reorderItems(listOf(a.item(source.id), a.item("p")))
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(a.item(source.id), b.item(source.id))
            assertEquals(1L, b.item("p").order)
            val revised = b.edit(source.id, null, DayFocusType.RESPONSIBILITY)
            assertFalse((round(b, a, true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            assertEquals(revised, a.item(source.id))
            assertNull(a.item(source.id).budgetPercent)
            assertEquals("o", a.db.planningReferenceDao().getForOwner("DAY_FOCUS", source.id).single().targetId)
        }
    }

    @Test fun omittedSourceThemeTaskOrCreationRollsBackAndAllowsRetry() = runBlocking {
        peers { a, b ->
            a.seed(1)
            a.orientation()
            a.addTheme()
            val baseline = delivered(a, b)
            val direction = baseline.direction
            val source = a.sourced()
            a.assign(source.id, 1)
            DayTaskRealizationRepository(a.db).toggle("t0", source.id)
            val frozen = a.store.prepareRecoverable(direction, tmp.root, b.store.receiver(direction), a.full())
                as WifiPreferencePreparation.Ready
            assertFalse(frozen.manifest.isFullRoomImage)
            a.store.withFrozenBody(frozen.manifest, tmp.root) { valid ->
                for (family in listOf(DAY_REFERENCES, ASSIGNMENTS, "day_tasks", "day_focus_items")) {
                    val body = JsonParser.parseString(valid.readText()).asJsonObject
                    val edits = body.getAsJsonArray("dayEdits")
                    val row = edits.first { it.asJsonObject.get("family").asString == family }
                    if (family == "day_focus_items") row.asJsonObject.remove("creation") else edits.remove(row)
                    val invalid = tmp.newFile().apply { writeText(body.toString()) }
                    val manifest = frozen.manifest.copy(sha256 = sha256Hex(invalid.readBytes()))
                    val failure = runCatching {
                        b.store.receive(manifest, invalid, tmp.root, b.store::applyRoomDelta)
                    }.exceptionOrNull()
                    assertEquals(if (family == "day_focus_items") "Unproven standalone priority" else "Incomplete priority creation",
                        failure?.message)
                    assertNull(b.db.dayFocusItemDao().getByIdForCanonicalRecurrenceSync(source.id))
                    assertEquals(listOf("p"), b.db.dayTaskDao().getTaskById("t0")?.realizedDayFocusItemIds)
                    assertTrue(b.db.planningReferenceDao().getAll().isEmpty())
                    assertEquals(baseline, b.store.receiver(direction).lastReceipt?.manifest)
                }
            }
            assertFalse(delivered(a, b).isFullRoomImage)
            compareFullMerge(a, b)
        }
    }

    @Test fun conflictingBudgetsBlockDeltaAndFullAdmission() = runBlocking {
        for (full in listOf(false, true)) {
            try {
                peers { a, b ->
                    a.seed(0)
                    if (full) b.seed(0)
                    val baseline = if (full) null else delivered(a, b)
                    a.edit("p", 15)
                    b.edit("p", 20)
                    val failure = runCatching { round(a, b) }.exceptionOrNull()
                    assertNotNull(failure)
                    val expected = if (full) "Conflicting Day priority properties" else "Conflicting priority revision"
                    assertTrue((listOfNotNull(failure) + failure!!.suppressed).any {
                        it.message.orEmpty().contains(expected)
                    })
                    assertEquals(20, b.item("p").budgetPercent)
                    if (baseline != null) assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
                }
            } finally {
                cleanup()
            }
        }
    }

    @Test fun convertedBeforeFirstDeliveryKeepsRetirementAndNewSource() = runBlocking {
        peers { a, b ->
            a.seed(0)
            a.orientation()
            assertTrue(delivered(a, b).isFullRoomImage)
            val source = a.sourced()
            val materializer = CanonicalRecurrenceMaterializationAdapter(a.db, Dispatchers.Unconfined, recurrencePlanningSources(a.db))
            val author = CanonicalFocusRecurrenceAuthoringAdapter(a.db, materializer)
            val occurrence = author.convertOneOffToSeries(source, "Daily", null, emptyList(),
                DayFocusType.RESPONSIBILITY, 20, RecurrenceRule(RecurrenceFrequency.DAILY, 1, null), "o")
            assertFalse(delivered(a, b).isFullRoomImage)
            assertTrue(b.item(source.id).isDeleted)
            val bridge = FocusRecurrenceSourceBridge(b.db, CanonicalPlanningReferenceRepository(b.db))
            assertNull(bridge.sourceOrientationId(source.id))
            assertEquals("o", bridge.sourceOrientationId(occurrence.id))
            compareFullMerge(a, b)
        }
    }

    @Test fun mixedReorderRollsBackAsAUnitThenTravelsWithTheOccurrence() = runBlocking {
        peers { a, b ->
            a.seed(0)
            val materializer = CanonicalRecurrenceMaterializationAdapter(a.db, Dispatchers.Unconfined, recurrencePlanningSources(a.db))
            val recurring = CanonicalFocusRecurrenceAuthoringAdapter(a.db, materializer)
                .createDailySeriesForPlan(day.scopeId, "Daily", null, emptyList(), DayFocusType.FOCUS, 10)
            assertTrue(delivered(a, b).isFullRoomImage)
            val repo = DayFocusesRepository(a.db)
            val old = a.item(recurring.id)
            val order = listOf(old, a.item("p"))
            a.sql.execSQL("""CREATE TRIGGER reject_order BEFORE UPDATE ON day_focus_items
                WHEN OLD.id='p' BEGIN SELECT RAISE(ABORT, 'test sort failure'); END""")
            try {
                assertTrue(runCatching { repo.reorderItems(order) }.isFailure)
                assertEquals(old, a.item(recurring.id))
                assertEquals(WifiPreferenceRound.Idle, round(a, b))
            } finally {
                a.sql.execSQL("DROP TRIGGER reject_order")
            }
            repo.reorderItems(order)
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(a.item(recurring.id), b.item(recurring.id))
            assertEquals(1L, b.item("p").order)
        }
    }

    @Test fun unmarkedInsertRequiresFullRecovery() = runBlocking {
        peers { a, b ->
            a.seed(0)
            assertTrue(delivered(a, b).isFullRoomImage)
            a.db.dayFocusItemDao().insert(DayFocusItem(id = "raw", dayPlanId = day.scopeId, title = "Raw", version = 1))
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals("Raw", b.item("raw").title)
        }
    }
}
