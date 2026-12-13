package com.romankozak.forwardappmobile.core.sync

import android.content.Context
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.romankozak.forwardappmobile.core.data.models.entities.TaskPriority
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.CanonicalDayThemeEntity
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayFocusItem
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayTask
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.ThemeDefinitionEntity
import com.romankozak.forwardappmobile.data.planning.day.CanonicalDayPlanningAdapter
import com.romankozak.forwardappmobile.data.planning.day.PersonalPlanningDay
import com.romankozak.forwardappmobile.data.workspace.CanonicalWorkspaceProblemSyncStore
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.sync.*
import com.romankozak.forwardappmobile.sync.datasource.CanonicalWorkspaceProblemSyncPayload
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalEntity
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayThemeAssignmentDocumentSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayThemeAssignmentSnapshot
import com.romankozak.forwardappmobile.data.daythemes.CanonicalDayThemeBootstrapper
import com.romankozak.forwardappmobile.data.orientation.CanonicalOrientationBootstrapper
import com.romankozak.forwardappmobile.data.orientation.ThemeOrientationBridge
import com.romankozak.forwardappmobile.data.planning.day.CanonicalDayThemePlanningAdapter
import com.romankozak.forwardappmobile.data.planning.day.DayTaskRealizationRepository
import com.romankozak.forwardappmobile.data.recurrence.*
import com.romankozak.forwardappmobile.shared.core.models.day.canonicalDayThemeId
import com.romankozak.forwardappmobile.shared.core.models.recurrence.*
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.mockkClass
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.TaskExecutionStrictness
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayFocusType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class WifiDayCheckpointRoomTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefix = UUID.randomUUID().toString()
    private val day = PersonalPlanningDay(LocalDate.parse("2030-03-31"), ZoneId.of("Europe/Kyiv"))
    private val aId by lazy { wifiTestIdentity(tmp.root, "a") }
    private val bId by lazy { wifiTestIdentity(tmp.root, "b") }
    private val ab by lazy { aId.confirm(bId.certificate) }
    private val ba by lazy { bId.confirm(aId.certificate) }

    @After fun cleanup() { listOf("A", "B").forEach { context.deleteDatabase(prefix + it) } }

    private suspend fun peers(block: suspend (WifiTestNode, WifiTestNode) -> Unit) {
        WifiTestNode.open(context, prefix + "A", true).use { a ->
            WifiTestNode.open(context, prefix + "B", true).use { b -> block(a, b) }
        }
    }

    // Actual export, Day DAOs, Planning stores and indexed merge. Unrelated feature services
    // and activation of legacy data are doubles, as in the other Room merge fixtures.
    private fun WifiTestNode.full(): WifiRoomCheckpointSnapshot {
        val problems = mockk<CanonicalWorkspaceProblemSyncStore>()
        coEvery { problems.loadAll() } returns CanonicalWorkspaceProblemSyncPayload()
        val constructor = FullBackupLocalDataSourceImpl::class.java.declaredConstructors.single { !it.isSynthetic }
        val arguments = constructor.parameterTypes.map { type ->
            when (type) {
                AppDatabase::class.java -> db
                CanonicalWorkspaceProblemSyncStore::class.java -> problems
                else -> AppDatabase::class.java.methods.firstOrNull {
                    it.parameterCount == 0 && it.returnType == type
                }?.invoke(db) ?: mockkClass(type.kotlin, relaxed = true)
            }
        }
        val backup = constructor.newInstance(*arguments.toTypedArray()) as FullBackupLocalDataSourceImpl
        return WifiRoomCheckpointSnapshot(backup, createRoomMergeSubject(db))
    }

    private suspend fun WifiTestNode.seed(count: Int) {
        CanonicalDayPlanningAdapter(db, db.dayPlanDao(), db.planningDao(), db.dayPlanningScopeExtensionDao(),
            mockk(relaxed = true)).createOrUpdate(day.start, null, 1000L, day.zone)
        db.dayFocusItemDao().insertAll(listOf(DayFocusItem(id = "p", dayPlanId = day.scopeId,
            title = "Focus", createdAt = 1000L, updatedAt = 1000L)))
        db.canonicalDayThemeDao().upsertThemeDefinitions(listOf(
            ThemeDefinitionEntity("theme", "Theme", 42L, "key", "", false, false, 1000L, 1000L, null, 1L, false)))
        db.dayTaskDao().insertTasks(List(count) { index ->
            DayTask(id = "t$index", dayPlanId = day.scopeId, title = "Task $index", priority = TaskPriority.MEDIUM,
                createdAt = 1000L, updatedAt = 1000L, notes = "x".repeat(4096), realizedDayFocusItemIds = listOf("p"))
        })
    }

    private suspend fun round(a: WifiTestNode, b: WifiTestNode, reverse: Boolean = false): WifiPreferenceRound {
        val source = a.full()
        val target = b.full()
        val (left, right) = wifiLoopback(
            { WifiEpochNegotiation(a.store, if (reverse) ba else ab).exchangeRecoverableWorkspaces(it, tmp.root, source) },
            { WifiEpochNegotiation(b.store, if (reverse) ab else ba).acceptRecoverableWorkspaces(it, tmp.root, target) },
        )
        if (left.isFailure && right.isFailure) left.exceptionOrNull()?.addSuppressed(right.exceptionOrNull()!!)
        return left.getOrThrow().also { assertEquals(it, right.getOrThrow()) }
    }

    @Test fun multiPageDayBaselineSurvivesLostReplyAndBothDatabasesReopening() = runBlocking {
        lateinit var committed: WifiDeliveryReceipt
        peers { a, b ->
            val direction = WifiDeliveryDirection(ab.bindingId, WorkspaceOwnerJournal(a.sql).window().generation,
                WorkspaceOwnerJournal(b.sql).window().generation, RECOVERABLE_WORKSPACE_COVERAGE, "initial")
            a.store.register(direction, WifiDeliveryStore.Role.SEND)
            b.store.register(direction, WifiDeliveryStore.Role.RECEIVE)
            a.seed(260)
            val first = a.store.prepareRecoverable(direction, tmp.root, b.store.receiver(direction), a.full())
                as WifiPreferencePreparation.Ready
            assertTrue(first.manifest.isFullRoomImage)
            val receiver = b.full()
            committed = a.store.withFrozenBody(first.manifest, tmp.root) { file ->
                assertTrue(file.length() > 1024 * 1024)
                b.store.receiveStream(first.manifest, tmp.root, stage = { file.copyTo(it, overwrite = true) },
                    apply = null, full = receiver)
            }
            assertEquals(first.manifest, a.store.sender(direction).pending)
            a.db.dayTaskDao().updateNotesIfLive("t259", "later", 2000L)
        }
        peers { a, b ->
            assertEquals(WifiPreferenceRound.Recovered(committed), round(a, b))
            assertEquals(260, b.db.dayTaskDao().getAllTasksSync().size)
            assertEquals(listOf("p"), b.db.dayTaskDao().getTaskById("t259")?.realizedDayFocusItemIds)
            assertEquals("Focus", b.db.dayFocusItemDao().getAllSync().single().title)
            assertEquals("Theme", b.db.canonicalDayThemeDao().getAllThemeDefinitionsSync().single().title)
            assertEquals(day.zone.id, b.db.dayPlanningScopeExtensionDao().get(day.scopeId)?.timeZoneId)
            assertEquals(4096, b.db.dayTaskDao().getTaskById("t259")?.notes?.length)
            val delta = delivered(a, b)
            assertFalse(delta.isFullRoomImage)
            assertEquals(committed.manifest.throughInclusive, delta.fromExclusive)
            assertEquals("later", b.db.dayTaskDao().getTaskById("t259")?.notes)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    private suspend fun delivered(a: WifiTestNode, b: WifiTestNode) =
        (round(a, b) as WifiPreferenceRound.Delivered).receipt.manifest

    @Test fun coalescesTaskAndPriorityEditsButThemeChangesUseFullMerge() = runBlocking {
        peers { a, b ->
            a.seed(1)
            assertTrue(delivered(a, b).isFullRoomImage)
            a.db.dayTaskDao().updateNotesIfLive("t0", "intermediate", 2000L)
            a.db.dayTaskDao().updateNotesIfLive("t0", "new notes", 3000L)
            val priority = a.db.dayFocusItemDao().getAllSync().single()
            a.db.dayFocusItemDao().update(priority.copy(title = "Renamed", version = 2, updatedAt = 3000L))
            assertFalse(delivered(a, b).isFullRoomImage)
            val task = requireNotNull(b.db.dayTaskDao().getTaskById("t0"))
            assertEquals("new notes", task.notes)
            assertEquals(2L, task.version)
            assertEquals(listOf("p"), task.realizedDayFocusItemIds)
            assertEquals("Renamed", b.db.dayFocusItemDao().getAllSync().single().title)
            a.sql.execSQL("UPDATE day_tasks SET syncedAt=1234")
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            val theme = a.db.canonicalDayThemeDao().getAllThemeDefinitionsSync().single()
            a.db.canonicalDayThemeDao().upsertThemeDefinitions(listOf(
                theme.copy(title = "New theme", updatedAt = 4000L, version = 2)))
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals("New theme", b.db.canonicalDayThemeDao().getAllThemeDefinitionsSync().single().title)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun changedReceiverRejectsTheEntireBatchBeforeRecovery() = runBlocking {
        peers { a, b ->
            a.seed(2)
            val baseline = delivered(a, b)
            a.db.dayTaskDao().updateNotesIfLive("t0", "first", 2000L)
            a.db.dayTaskDao().updateNotesIfLive("t1", "second", 2000L)
            b.db.dayTaskDao().updateNotesIfLive("t1", "local edit", 2500L)
            b.db.dayTaskDao().updateNotesIfLive("t1", "independent", 3000L)
            val direction = baseline.direction
            val next = a.store.prepareRecoverable(direction, tmp.root, b.store.receiver(direction), a.full())
                as WifiPreferencePreparation.Ready
            assertFalse(next.manifest.isFullRoomImage)
            a.store.withFrozenBody(next.manifest, tmp.root) { file ->
                val error = runCatching {
                    b.store.receive(next.manifest, file, tmp.root, b.store::applyRoomDelta)
                }.exceptionOrNull()
                assertTrue(error.toString(), error is WorkspaceFullRequired)
            }
            assertEquals(baseline, b.store.receiver(direction).lastReceipt?.manifest)
            assertEquals(4096, b.db.dayTaskDao().getTaskById("t0")?.notes?.length)
            assertEquals("independent", b.db.dayTaskDao().getTaskById("t1")?.notes)
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals("first", b.db.dayTaskDao().getTaskById("t0")?.notes)
            assertEquals("independent", b.db.dayTaskDao().getTaskById("t1")?.notes)
        }
    }

    @Test fun dayHistoryIsBoundedTransactionalAndPhysicalDeletionBlocksDelivery() = runBlocking {
        peers { a, b ->
            a.seed(260)
            val history = WorkspaceOwnerJournal(a.sql).window()
            assertEquals(256L, history.head - history.floor)
            a.sql.query("SELECT COUNT(*) FROM day_checkpoint_changes").use {
                assertTrue(it.moveToFirst())
                assertEquals(256, it.getInt(0))
            }
            val failure = runCatching {
                a.db.withTransaction {
                    a.sql.execSQL("DELETE FROM day_tasks WHERE id='t0'")
                    error("rollback")
                }
            }
            assertEquals("rollback", failure.exceptionOrNull()?.message)
            assertEquals(history, WorkspaceOwnerJournal(a.sql).window())
            a.sql.execSQL("DELETE FROM day_tasks WHERE id='t0'")
            assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
        }
    }

    @Test fun bidirectionalBaselinesAndEchoOfAnAppliedDeltaReachIdle() = runBlocking {
        peers { a, b ->
            a.seed(1)
            assertTrue(delivered(a, b).isFullRoomImage)
            assertTrue((round(b, a, reverse = true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            b.db.dayTaskDao().updateNotesIfLive("t0", "reverse", 2000L)
            val reverse = round(b, a, reverse = true) as WifiPreferenceRound.Delivered
            assertFalse(reverse.receipt.manifest.isFullRoomImage)
            assertEquals("reverse", a.db.dayTaskDao().getTaskById("t0")?.notes)
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun equalVersionTextConflictCannotBeOverwrittenByFullRecovery() = runBlocking {
        peers { a, b ->
            a.seed(1)
            val baseline = delivered(a, b)
            a.db.dayTaskDao().updateNotesIfLive("t0", "left", 2000L)
            b.db.dayTaskDao().updateNotesIfLive("t0", "right", 3000L)
            val failure = runCatching { round(a, b) }.exceptionOrNull()
            assertNotNull(failure)
            assertTrue((listOfNotNull(failure) + failure!!.suppressed).any { it.message == "Conflicting Day text revision" })
            assertEquals("right", b.db.dayTaskDao().getTaskById("t0")?.notes)
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertTrue(requireNotNull(a.store.sender(baseline.direction).pending).isFullRoomImage)
        }
    }

    @Test fun expiredSuffixRecoversPendingReceiptBeforeNegotiatingAFreshBaseline() = runBlocking {
        peers { a, b ->
            a.seed(1)
            val initial = delivered(a, b)
            val direction = initial.direction
            a.db.dayTaskDao().updateNotesIfLive("t0", "pending", 2000L)
            val frozen = a.store.prepareRecoverable(direction, tmp.root, b.store.receiver(direction), a.full())
                as WifiPreferencePreparation.Ready
            val receipt = a.store.withFrozenBody(frozen.manifest, tmp.root) { file ->
                b.store.receive(frozen.manifest, file, tmp.root, b.store::applyRoomDelta)
            }
            a.db.withTransaction {
                repeat(257) { a.db.dayTaskDao().updateNotesIfLive("t0", "edit $it", 3000L + it) }
            }
            assertTrue(WorkspaceOwnerJournal(a.sql).window().floor > frozen.manifest.throughInclusive)
            assertEquals(WifiPreferenceRound.Recovered(receipt), round(a, b))
            assertEquals("pending", b.db.dayTaskDao().getTaskById("t0")?.notes)
            val replacement = delivered(a, b)
            assertTrue(replacement.isFullRoomImage)
            assertNull(replacement.fromExclusive)
            assertNotEquals(direction.epoch, replacement.direction.epoch)
            assertEquals("edit 256", b.db.dayTaskDao().getTaskById("t0")?.notes)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun replacingAnExistingDayRowIsAnUpdateAndDuplicateThemeIdentityRollsBack() = runBlocking {
        peers { a, _ ->
            a.seed(1)
            val plan = a.db.dayPlanDao().getAllPlansSync().single()
            a.db.dayPlanDao().insert(plan.copy(name = "edited", version = plan.version + 1))
            val task = requireNotNull(a.db.dayTaskDao().getTaskById("t0"))
            a.db.dayTaskDao().insert(task.copy(title = "edited", version = task.version + 1))
            val dao = a.db.canonicalDayThemeDao()
            val row = CanonicalDayThemeEntity("d", "theme", day.scopeId, 10, 0, true, 1L, 1L, null, 1L, false)
            dao.upsertDayThemes(listOf(row))
            val updated = row.copy(budgetPercent = 20, version = 2)
            dao.upsertDayThemes(listOf(updated))
            val history = WorkspaceOwnerJournal(a.sql).window()
            assertEquals(0L, history.lastUnprovenRemoval)
            assertTrue(runCatching { dao.upsertDayThemes(listOf(row, row.copy(id = "duplicate"))) }.isFailure)
            assertEquals(updated, dao.getDayThemeById(row.id))
            assertEquals(history, WorkspaceOwnerJournal(a.sql).window())
        }
    }

    private val themeId get() = canonicalDayThemeId(day.scopeId, "theme")

    private suspend fun WifiTestNode.addTheme() {
        val dao = db.canonicalDayThemeDao()
        val row = CanonicalDayThemeEntity(themeId, "theme", day.scopeId, 25, 0, true, 1000, 1000, null, 1, false)
        dao.upsertDayThemes(listOf(row))
        val bootstrap = CanonicalOrientationBootstrapper(db, db.orientationDao(), db.goalDao(), db.mainBeaconDao(),
            db.arcQuestDao(), dao, CanonicalDayThemeBootstrapper(db, db.dayThemeDocumentDao(), dao))
        val bridge = ThemeOrientationBridge(db.orientationDao(), dao, bootstrap)
        bridge.ensureCutOver()
        CanonicalDayThemePlanningAdapter(db.planningDao(), bridge, mockk(relaxed = true), db)
            .applyProjectionChanges(listOf(row.toCanonicalSnapshot()))
    }

    private suspend fun WifiTestNode.assign(task: String?, version: Long) {
        val links = if (task == null) emptyList() else listOf(DayThemeAssignmentSnapshot(task, listOf(themeId)))
        val doc = DayThemeAssignmentDocumentSnapshot(day.scopeId, links, 2000, 2000 + version, null, version, false)
        db.canonicalDayThemeDao().upsertAssignmentDocuments(listOf(doc.toCanonicalEntity()))
    }

    private suspend fun WifiTestNode.memberships() = db.canonicalDayThemeDao()
        .getAssignmentDocumentByDayPlanId(day.scopeId)?.toCanonicalSnapshot()?.memberships()

    @Test fun assignmentAndPriorityMembershipChangeTogetherInBothDirections() = runBlocking {
        peers { a, b ->
            a.seed(1)
            a.addTheme()
            assertTrue(delivered(a, b).isFullRoomImage)
            assertTrue((round(b, a, reverse = true) as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
            a.assign("t0", 1)
            DayTaskRealizationRepository(a.db).toggle("t0", "p", 3000L)
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(mapOf("t0" to setOf(themeId)), b.memberships())
            assertEquals(emptyList<String>(), b.db.dayTaskDao().getTaskById("t0")?.realizedDayFocusItemIds)
            b.assign(null, 2)
            DayTaskRealizationRepository(b.db).toggle("t0", "p", 4000L)
            val reply = round(b, a, reverse = true) as WifiPreferenceRound.Delivered
            assertFalse(reply.receipt.manifest.isFullRoomImage)
            assertTrue(requireNotNull(a.memberships()).isEmpty())
            assertEquals(listOf("p"), a.db.dayTaskDao().getTaskById("t0")?.realizedDayFocusItemIds)
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(WifiPreferenceRound.Idle, round(b, a, reverse = true))
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun recurringTaskNotesAndOneDayThemeExceptionTravelWithoutChangingTheSeries() = runBlocking {
        peers { a, b ->
            a.seed(0)
            a.addTheme()
            val date = day.date.toString()
            val series = RecurringTaskSeries("series", 1000, 1000, null, false, 1,
                RecurrenceRule(RecurrenceFrequency.DAILY, 1, null), date, null,
                RecurringTaskTemplate("Task", null, null, emptyList(), emptyList(),
                    com.romankozak.forwardappmobile.shared.core.models.day.TaskPriority.NONE, null, 0,
                    realizesDefaults = RecurringTaskRealizesDefaults(themeDefinitionIds = setOf("theme"))))
            a.db.canonicalRecurringSeriesDao().insert(series.toAndroidEntity())
            val id = "recurrence:TASK:series:$date"
            a.db.dayTaskDao().insert(DayTask(id = id, dayPlanId = day.scopeId, title = "Task",
                createdAt = 1000, updatedAt = 1000, recurrenceSeriesId = series.id,
                recurrenceOccurrenceDayKey = date, recurrenceSourceSeriesVersion = 1))
            a.db.withTransaction { a.db.reconcileRecurringTaskLinks(day.scopeId, 2000) }
            assertEquals(mapOf(id to setOf(themeId)), a.memberships())
            assertTrue(delivered(a, b).isFullRoomImage)
            val editor = RecurringTaskRealizesEditor(a.db)
            editor.set(id, TaskRealizesKind.THEMES, setOf(themeId), selected = false, forward = false)
            a.db.dayTaskDao().updateNotesIfLive(id, "today only", 4000)
            assertFalse(delivered(a, b).isFullRoomImage)
            val local = requireNotNull(b.db.dayTaskDao().getTaskById(id))
            assertEquals("today only", local.notes)
            assertEquals(setOf("theme"), local.realizesOverride?.themes?.excluded)
            assertTrue(requireNotNull(b.memberships()).isEmpty())
            assertEquals(1L, b.db.canonicalRecurringSeriesDao().getById(series.id)?.version)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            editor.set(id, TaskRealizesKind.THEMES, setOf(themeId), selected = true, forward = false)
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(mapOf(id to setOf(themeId)), b.memberships())
            editor.set(id, TaskRealizesKind.THEMES, setOf(themeId), selected = false, forward = true)
            assertFalse(delivered(a, b).isFullRoomImage)
            assertTrue(requireNotNull(b.memberships()).isEmpty())
            assertEquals(2L, b.db.canonicalRecurringSeriesDao().getById(series.id)?.version)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun concurrentAssignmentsCannotOverwriteTheOtherDayOrCommitHalfTheBatch() = runBlocking {
        peers { a, b ->
            a.seed(2)
            a.addTheme()
            val initial = delivered(a, b)
            DayTaskRealizationRepository(a.db).toggle("t0", "p", 3000L)
            a.assign("t0", 1)
            b.assign("t1", 1)
            val failure = runCatching { round(a, b) }.exceptionOrNull()
            assertNotNull(failure)
            assertTrue((listOfNotNull(failure) + failure!!.suppressed).any {
                it.message == "Conflicting Day theme assignments"
            })
            assertEquals(initial, b.store.receiver(initial.direction).lastReceipt?.manifest)
            assertEquals(mapOf("t1" to setOf(themeId)), b.memberships())
            assertEquals(mapOf("t0" to setOf(themeId)), a.memberships())
            assertEquals(listOf("p"), b.db.dayTaskDao().getTaskById("t0")?.realizedDayFocusItemIds)
            b.assign("t1", 2)
            assertTrue(delivered(a, b).isFullRoomImage)
            assertEquals(mapOf("t1" to setOf(themeId)), b.memberships())
            assertEquals(emptyList<String>(), b.db.dayTaskDao().getTaskById("t0")?.realizedDayFocusItemIds)
        }
    }

    @Test fun coverageNineStoreUpgradesWithANewBaselineAndKeepsTheSharedSequence() = runBlocking {
        peers { a, b ->
            val old = WifiDeliveryDirection(ab.bindingId, WorkspaceOwnerJournal(a.sql).window().generation,
                WorkspaceOwnerJournal(b.sql).window().generation, 9, "old")
            a.store.register(old, WifiDeliveryStore.Role.SEND)
            b.store.register(old, WifiDeliveryStore.Role.RECEIVE)
            a.seed(1)
            val history = WorkspaceOwnerJournal(a.sql).window()
            a.db.withTransaction {
                // Keep the existing source trigger names and simulate the previous journal layout.
                a.sql.execSQL("DROP TABLE day_checkpoint_changes")
                a.sql.execSQL("""CREATE TABLE day_checkpoint_changes(sequence INTEGER PRIMARY KEY,
                    family TEXT, rowId TEXT, title TEXT, notes TEXT, version INTEGER, updatedAt INTEGER)""")
            }
            a.store.install()
            assertEquals(history, WorkspaceOwnerJournal(a.sql).window())
            val first = delivered(a, b)
            assertTrue(first.isFullRoomImage)
            assertNotEquals(old.epoch, first.direction.epoch)
            assertEquals(RECOVERABLE_WORKSPACE_COVERAGE, first.direction.coverageVersion)
            DayTaskRealizationRepository(a.db).toggle("t0", "p", 3000L)
            a.store.install()
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals(emptyList<String>(), b.db.dayTaskDao().getTaskById("t0")?.realizedDayFocusItemIds)
        }
    }

    @Test fun seriesEditsNewDayAndForwardRealizesTravelWithoutAFullImage() = runBlocking {
        peers { a, b ->
            a.seed(0)
            assertTrue(delivered(a, b).isFullRoomImage)
            val db = a.db
            val sources = recurrencePlanningSources(db)
            val materializer = CanonicalRecurrenceMaterializationAdapter(db, Dispatchers.Unconfined, sources)
            val tasks = CanonicalTaskRecurrenceAuthoringAdapter(db, materializer, sources)
            val priorities = CanonicalFocusRecurrenceAuthoringAdapter(db, materializer)
            val priority = priorities.createDailySeriesForPlan(day.scopeId, "Daily focus", null, emptyList(),
                DayFocusType.FOCUS, 10)
            val task = tasks.createSeriesForPlan(day.scopeId, "Daily task", null, null, null, null,
                emptyList(), emptyList(), TaskPriority.MEDIUM, null, 0, TaskExecutionStrictness.NORMAL,
                RecurrenceRule(RecurrenceFrequency.DAILY, 1, null))
            assertFalse("new series", delivered(a, b).isFullRoomImage)
            assertEquals(task, b.db.dayTaskDao().getTaskById(task.id))
            assertEquals(priority, b.db.dayFocusItemDao().getByIdForCanonicalRecurrenceSync(priority.id))

            val next = PersonalPlanningDay(day.date.plusDays(1), day.zone)
            CanonicalDayPlanningAdapter(db, db.dayPlanDao(), db.planningDao(), db.dayPlanningScopeExtensionDao(),
                mockk(relaxed = true)).createOrUpdate(next.start, null, 5000L, next.zone)
            materializer.materializeForPlan(next.scopeId, 6000L)
            assertFalse("new Day", delivered(a, b).isFullRoomImage)
            assertEquals(next.zone.id, b.db.dayPlanningScopeExtensionDao().get(next.scopeId)?.timeZoneId)
            val nextTask = db.dayTaskDao().getTasksForDayIncludingDeletedSync(next.scopeId).single()
            val nextFocus = db.dayFocusItemDao().getItemsForDayPlanSync(next.scopeId).single()
            assertEquals(nextTask, b.db.dayTaskDao().getTaskById(nextTask.id))
            assertEquals(nextFocus, b.db.dayFocusItemDao().getByIdForCanonicalRecurrenceSync(nextFocus.id))

            tasks.updateSeriesTemplate(task, "Updated task", "details", null, null, null,
                emptyList(), emptyList(), TaskPriority.MEDIUM, 10, 5, TaskExecutionStrictness.NORMAL)
            priorities.updateSeriesTemplate(priority, "Updated focus", "notes", emptyList(), 20)
            assertFalse("template changes", delivered(a, b).isFullRoomImage)
            assertEquals("Updated task", b.db.dayTaskDao().getTaskById(nextTask.id)?.title)
            assertEquals(20, b.db.dayFocusItemDao().getByIdForCanonicalRecurrenceSync(nextFocus.id)?.budgetPercent)

            val editor = RecurringTaskRealizesEditor(db)
            editor.set(task.id, TaskRealizesKind.PRIORITIES, setOf(priority.id), selected = true, forward = true)
            editor.set(nextTask.id, TaskRealizesKind.PRIORITIES, setOf(nextFocus.id), selected = false, forward = false)
            assertFalse("forward defaults and exception", delivered(a, b).isFullRoomImage)
            assertEquals(listOf(priority.id), b.db.dayTaskDao().getTaskById(task.id)?.realizedDayFocusItemIds)
            assertEquals(db.dayTaskDao().getTaskById(nextTask.id), b.db.dayTaskDao().getTaskById(nextTask.id))
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }
}
