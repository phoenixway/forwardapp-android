package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.core.data.models.entities.TaskStatus
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayTask
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.ManagedSubjectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationEntity
import com.romankozak.forwardappmobile.core.data.models.entities.planning.*
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningCommitmentRelationRepository
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningReferenceRepository
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningRepository
import com.romankozak.forwardappmobile.data.planning.day.*
import com.romankozak.forwardappmobile.sync.WifiDeliveryDirection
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
class WifiTaskCarryRoomTest : WifiRecurringTaskFixture() {
    private val DayTask.key get() = dayTaskParticipationId(id)
    private val WifiTestNode.writer get() = PlanningDaySourceWriter(db, CanonicalPlanningReferenceRepository(db),
        CanonicalPlanningRepository(db, db.planningDao(), db.dayPlanningScopeExtensionDao(),
            db.tacticalPlanningScopeExtensionDao()))

    private suspend fun WifiTestNode.carry(task: DayTask, offset: Long = 1, now: Long = 8000L): DayTask {
        val target = PersonalPlanningDay(day.date.plusDays(offset), day.zone)
        val plan = db.dayPlanDao().getPlanById(target.scopeId) ?: CanonicalDayPlanningAdapter(db, db.dayPlanDao(),
            db.planningDao(), db.dayPlanningScopeExtensionDao(), mockk(relaxed = true))
            .createOrUpdate(target.start, null, 5000L, target.zone)
        return writer.carryForward(task, now) { plan }
    }

    private suspend fun WifiTestNode.prepare(count: Int = 3): DayTask {
        seed(count)
        val ids = listOf("child", "parent", "incoming")
        db.orientationDao().upsertManagedSubjects(ids.map {
            ManagedSubjectEntity(it, "ORIENTATION", it, null, 1, 1, null, false, 1)
        })
        db.orientationDao().upsertOrientations(ids.map { OrientationEntity(it, "INTENT", null, "UNSET") })
        val tasks = ids.mapIndexed { index, id ->
            writer.persist(PlanningReferenceTarget(PlanningReferenceTargetKind.ORIENTATION, id), 2000L) {
                requireNotNull(db.dayTaskDao().getTaskById("t$index"))
            }
        }
        val child = tasks.first()
        CanonicalPlanningReferenceRepository(db).attach(
            PlanningReferenceOwner(PlanningReferenceOwnerKind.DAY_TASK, child.id),
            PlanningReferenceTarget(PlanningReferenceTargetKind.ORIENTATION, "parent"), PlanningReferenceRole.RELATED, 2500L)
        val links = CanonicalPlanningCommitmentRelationRepository(db)
        links.addRelation(child.key, tasks[1].key, now = 3000)
        links.addRelation(tasks[2].key, child.key, now = 4000)
        return child
    }

    @Test fun carryAndCarryAgainRelayOnlyOutgoingEdgesAndKeepHistory() = runBlocking {
        peers { a, b ->
            WifiTestNode.open(context, prefix + "C", true).use { c ->
                val cId = wifiTestIdentity(tmp.root, "c")
                val bc = bId.confirm(cId.certificate)
                val cb = cId.confirm(bId.certificate)
                suspend fun relay() = (exchange(b, c, bc, cb) as WifiPreferenceRound.Delivered).receipt.manifest
                val old = a.prepare()
                val member = a.member(old)
                val edges = a.db.planningCommitmentRelationDao().getAll()
                assertTrue(delivered(a, b).isFullRoomImage)
                assertTrue(relay().isFullRoomImage)
                val next = a.carry(old)
                assertEquals(next, a.carry(old, now = 9000))
                val last = a.carry(next, offset = 2, now = 10000)
                assertFalse("carry", delivered(a, b).isFullRoomImage)
                assertFalse("relay", relay().isFullRoomImage)
                assertEquals(old, c.db.dayTaskDao().getTaskById(old.id))
                assertEquals(member, c.member(old))
                assertEquals(old.key.value, c.member(next).provenanceSourceId)
                assertEquals(next.key.value, c.member(last).provenanceSourceId)
                val rows = c.db.planningCommitmentRelationDao().getAll()
                assertTrue(rows.containsAll(edges))
                assertEquals(4, rows.size)
                for (task in listOf(next, last)) {
                    assertTrue(task.realizedDayFocusItemIds.isEmpty())
                    assertEquals(setOf("SOURCE", "RELATED"),
                        c.db.planningReferenceDao().getForOwner("DAY_TASK", task.id).map { it.role }.toSet())
                    assertEquals(dayTaskParticipationId("t1").value,
                        rows.single { it.sourceCommitmentId == task.key.value }.targetCommitmentId)
                }
                val changed = a.member(last).copy(status = "ACTIVE", version = 2, updatedAt = 12000)
                a.db.planningDao().upsertCommitment(changed)
                assertFalse(delivered(a, b).isFullRoomImage)
                assertFalse(relay().isFullRoomImage)
                assertEquals(changed, c.member(last))
                compareFullMerge(a, c)
                assertEquals(WifiPreferenceRound.Idle, round(a, b))
            }
        }
    }

    @Test fun recurringSourceBecomesStandaloneAndAcceptsCoalescedNotes() = runBlocking {
        peers { a, b ->
            a.seed(0)
            a.orientation()
            val old = a.create(orientation, 1)
            assertTrue(delivered(a, b).isFullRoomImage)
            val next = a.carry(old, now = System.currentTimeMillis())
            a.db.dayTaskDao().updateNotesIfLive(next.id, "tomorrow", next.createdAt + 1)
            assertFalse(delivered(a, b).isFullRoomImage)
            val copy = requireNotNull(b.db.dayTaskDao().getTaskById(next.id))
            assertNull(copy.recurrenceSeriesId)
            assertNull(copy.scheduledTime)
            assertEquals(TaskStatus.NOT_STARTED, copy.status)
            assertEquals("tomorrow", copy.notes)
            assertEquals(old, b.db.dayTaskDao().getTaskById(old.id))
            compareFullMerge(a, b)
        }
    }

    @Test fun independentCopiesDoNotOverwriteEachOther() = runBlocking {
        peers { a, b ->
            a.seed(1)
            val baseline = delivered(a, b)
            val old = requireNotNull(a.db.dayTaskDao().getTaskById("t0"))
            val left = a.carry(old)
            val right = b.carry(old, now = 9000)
            assertEquals(left.id, right.id)
            val failure = runCatching { round(a, b) }.exceptionOrNull()
            assertNotNull(failure)
            assertTrue((listOfNotNull(failure) + failure!!.suppressed).any {
                it.message.orEmpty().contains("Conflicting task carry")
            })
            assertEquals(right, b.db.dayTaskDao().getTaskById(right.id))
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
        }
    }

    @Test fun coverageFifteenJournalRebaselinesAndCarriesUnlinkedTask() = runBlocking {
        peers { a, b ->
            val old = WifiDeliveryDirection(ab.bindingId, WorkspaceOwnerJournal(a.sql).window().generation,
                WorkspaceOwnerJournal(b.sql).window().generation, 15, "previous")
            a.store.register(old, WifiDeliveryStore.Role.SEND)
            b.store.register(old, WifiDeliveryStore.Role.RECEIVE)
            a.seed(1)
            val history = WorkspaceOwnerJournal(a.sql).window()
            a.db.withTransaction {
                val ddl = a.sql.query("SELECT sql FROM sqlite_master WHERE name='day_checkpoint_changes'").use {
                    it.moveToFirst()
                    it.getString(0)
                }
                a.sql.execSQL("DROP TABLE day_checkpoint_changes")
                a.sql.execSQL(ddl.substringBefore(", carrySource TEXT") + ")")
            }
            a.store.install()
            assertEquals(history, WorkspaceOwnerJournal(a.sql).window())
            val baseline = delivered(a, b)
            assertTrue(baseline.isFullRoomImage)
            assertNotEquals(old.epoch, baseline.direction.epoch)
            val source = requireNotNull(a.db.dayTaskDao().getTaskById("t0"))
            val next = a.carry(source)
            a.store.install()
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(next, b.db.dayTaskDao().getTaskById(next.id))
            assertTrue(b.db.planningDao().getAllCommitments().isEmpty())
        }
    }

    @Test fun expiredCarryRebaselinesThenRetiresOnlyTheCopyByDelta() = runBlocking {
        peers { a, b ->
            val old = a.prepare(260)
            assertTrue(delivered(a, b).isFullRoomImage)
            val next = a.carry(old)
            a.db.withTransaction {
                for (i in 3..259) a.db.dayTaskDao().updateNotesIfLive("t$i", "import $i", 9000L)
            }
            assertTrue("expired suffix", delivered(a, b).isFullRoomImage)
            assertEquals(next, b.db.dayTaskDao().getTaskById(next.id))
            assertEquals("import 259", b.db.dayTaskDao().getTaskById("t259")?.notes)
            a.writer.deleteTask(next.id, 10000L) { a.db.dayTaskDao().softDelete(next.id, 10000L) }
            assertFalse("retirement", delivered(a, b).isFullRoomImage)
            assertTrue(b.member(next).isDeleted)
            assertFalse(b.member(old).isDeleted)
            assertEquals(2, b.db.planningCommitmentRelationDao().liveRelations().size)
            compareFullMerge(a, b)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun missingLinksOrWrongOriginRollBackDayAndAllowValidRetry() = runBlocking {
        peers { a, b ->
            val old = a.prepare()
            val baseline = delivered(a, b)
            val direction = baseline.direction
            val next = a.carry(old)
            val frozen = a.store.prepareRecoverable(direction, tmp.root, b.store.receiver(direction), a.full())
                as WifiPreferencePreparation.Ready
            assertFalse(frozen.manifest.isFullRoomImage)
            a.store.withFrozenBody(frozen.manifest, tmp.root) { valid ->
                for (family in listOf(COMPOSITION, DAY_REFERENCES, TASK_PARTICIPATION, "day_tasks")) {
                    val body = JsonParser.parseString(valid.readText()).asJsonObject
                    val edits = body.getAsJsonArray("dayEdits")
                    val row = edits.first { it.asJsonObject.get("family").asString == family &&
                        (family != DAY_REFERENCES || "RELATED" in it.asJsonObject.get("image").asString) }
                    if (family == "day_tasks") row.asJsonObject.addProperty("carrySource", "t1") else edits.remove(row)
                    val invalid = tmp.newFile().apply { writeText(body.toString()) }
                    val manifest = frozen.manifest.copy(sha256 = sha256Hex(invalid.readBytes()))
                    val failure = runCatching {
                        b.store.receive(manifest, invalid, tmp.root, b.store::applyRoomDelta)
                    }.exceptionOrNull()
                    assertNotNull(family, failure)
                    if (family == COMPOSITION || family == DAY_REFERENCES) {
                        assertEquals("Incomplete task carry", failure?.message)
                    }
                    assertNull(b.db.dayTaskDao().getTaskById(next.id))
                    assertNull(b.db.dayPlanDao().getPlanById(next.dayPlanId))
                    assertEquals(baseline, b.store.receiver(direction).lastReceipt?.manifest)
                }
            }
            assertFalse(delivered(a, b).isFullRoomImage)
            compareFullMerge(a, b)
        }
    }
}
