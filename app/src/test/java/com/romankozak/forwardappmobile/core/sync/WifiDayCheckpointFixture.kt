package com.romankozak.forwardappmobile.core.sync

import android.content.Context
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.CanonicalDayThemeEntity
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalEntity
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayThemeAssignmentDocumentSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayThemeAssignmentSnapshot
import com.romankozak.forwardappmobile.data.daythemes.CanonicalDayThemeBootstrapper
import com.romankozak.forwardappmobile.data.orientation.CanonicalOrientationBootstrapper
import com.romankozak.forwardappmobile.data.orientation.ThemeOrientationBridge
import com.romankozak.forwardappmobile.data.planning.day.CanonicalDayThemePlanningAdapter
import com.romankozak.forwardappmobile.shared.core.models.day.canonicalDayThemeId
import androidx.room.withTransaction
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import androidx.test.core.app.ApplicationProvider
import com.romankozak.forwardappmobile.core.data.models.entities.TaskPriority
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayFocusItem
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayTask
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.ThemeDefinitionEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.ManagedSubjectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationEntity
import com.romankozak.forwardappmobile.data.planning.day.CanonicalDayPlanningAdapter
import com.romankozak.forwardappmobile.data.planning.day.PersonalPlanningDay
import com.romankozak.forwardappmobile.data.recurrence.CanonicalRecurrenceMaterializationAdapter
import com.romankozak.forwardappmobile.data.recurrence.toCanonicalSeries
import com.romankozak.forwardappmobile.data.workspace.CanonicalWorkspaceProblemSyncStore
import com.romankozak.forwardappmobile.data.workspace.CanonicalWorkspaceBacklogSyncStore
import com.romankozak.forwardappmobile.data.workspace.CanonicalWorkspaceConnectionSyncStore
import com.romankozak.forwardappmobile.data.workspace.capability.CanonicalBacklogTargetValidator
import com.romankozak.forwardappmobile.data.workspace.capability.CanonicalExecutionLogSyncStore
import com.romankozak.forwardappmobile.features.attachments.data.AttachmentDao
import com.romankozak.forwardappmobile.features.contexts.data.dao.LinkItemDao
import com.romankozak.forwardappmobile.features.contexts.data.dao.ChecklistDao
import com.romankozak.forwardappmobile.features.contexts.data.dao.NoteDocumentDao
import com.romankozak.forwardappmobile.features.contexts.data.dao.MusicNoteDao
import com.romankozak.forwardappmobile.data.dao.ScriptDao
import com.romankozak.forwardappmobile.data.dao.LegacyNoteDao
import com.romankozak.forwardappmobile.features.contexts.data.dao.GoalDao
import com.romankozak.forwardappmobile.features.missions.data.MissionStreamDao
import com.romankozak.forwardappmobile.features.missions.data.TacticalActivitySlotDao
import com.romankozak.forwardappmobile.features.missions.data.TacticalIterationDao
import com.romankozak.forwardappmobile.features.mainscreen.arc.ArcQuestDao
import com.romankozak.forwardappmobile.features.missions.data.TacticalMissionDao
import com.romankozak.forwardappmobile.data.orientation.CanonicalScoringAuthorityActivator
import com.romankozak.forwardappmobile.sync.datasource.MergeLocalDataSource
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.sync.*
import io.mockk.mockk
import io.mockk.mockkClass
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.rules.TemporaryFolder

abstract class WifiDayCheckpointFixture {
    @get:Rule val tmp = TemporaryFolder()
    internal val context = ApplicationProvider.getApplicationContext<Context>()
    internal val prefix = UUID.randomUUID().toString()
    internal val day = PersonalPlanningDay(LocalDate.parse("2030-03-31"), ZoneId.of("Europe/Kyiv"))
    private val aId by lazy { wifiTestIdentity(tmp.root, "a") }
    internal val bId by lazy { wifiTestIdentity(tmp.root, "b") }
    internal val ab by lazy { aId.confirm(bId.certificate) }
    internal val ba by lazy { bId.confirm(aId.certificate) }

    @After fun cleanup() { listOf("A", "B", "C", "reference").forEach { context.deleteDatabase(prefix + it) } }

    internal suspend fun peers(block: suspend (WifiTestNode, WifiTestNode) -> Unit) {
        WifiTestNode.open(context, prefix + "A", true).use { a ->
            WifiTestNode.open(context, prefix + "B", true).use { b -> block(a, b) }
        }
    }

    // Actual export, Day DAOs, Planning stores and indexed merge. Unrelated feature services
    // and activation of legacy data are doubles, as in the other Room merge fixtures.
    internal open val useCanonicalScoring = false
    internal open fun configurePlanningMerge(
        db: AppDatabase,
        stores: MutableMap<Class<*>, Any>,
    ) = Unit

    internal fun WifiTestNode.full(reference: Boolean = false): WifiRoomCheckpointSnapshot {
        val stores = mutableMapOf<Class<*>, Any>(
            AttachmentDao::class.java to db.attachmentDao(),
            LinkItemDao::class.java to db.linkItemDao(),
            ChecklistDao::class.java to db.checklistDao(),
            NoteDocumentDao::class.java to db.noteDocumentDao(),
            MusicNoteDao::class.java to db.musicNoteDao(),
            ScriptDao::class.java to db.scriptDao(),
            GoalDao::class.java to db.goalDao(),
            ArcQuestDao::class.java to db.arcQuestDao(),
            TacticalMissionDao::class.java to db.tacticalMissionDao(),
            TacticalActivitySlotDao::class.java to db.tacticalActivitySlotDao(),
            TacticalIterationDao::class.java to db.tacticalIterationDao(),
            MissionStreamDao::class.java to db.missionStreamDao(),
            LegacyNoteDao::class.java to db.legacyNoteDao(),
            CanonicalWorkspaceProblemSyncStore::class.java to CanonicalWorkspaceProblemSyncStore(
                db, db.workspaceProblemDao(), db.workspaceDao(), db.orientationDao(), db.attachmentDao()),
            CanonicalWorkspaceConnectionSyncStore::class.java to CanonicalWorkspaceConnectionSyncStore(
                db, db.workspaceConnectionDao(), db.workspaceDao(), db.orientationDao(), db.attachmentDao()),
            CanonicalWorkspaceBacklogSyncStore::class.java to CanonicalWorkspaceBacklogSyncStore(
                db, db.workspaceBacklogEntryDao(), db.workspaceDao(), db.orientationDao(), CanonicalBacklogTargetValidator(db)),
            CanonicalExecutionLogSyncStore::class.java to CanonicalExecutionLogSyncStore(
                db, db.contextManagementDao(), db.workspaceDao()),
        )
        configurePlanningMerge(db, stores)
        if (useCanonicalScoring) {
            stores[CanonicalScoringAuthorityActivator::class.java] = CanonicalScoringAuthorityActivator(
                db, db.orientationDao(), db.goalDao(), db.contextDao(), db.canonicalScoringAuthorityStateDao())
        }
        val constructor = FullBackupLocalDataSourceImpl::class.java.declaredConstructors.single { !it.isSynthetic }
        val arguments = constructor.parameterTypes.map { type ->
            when (type) {
                AppDatabase::class.java -> db
                else -> stores[type] ?: AppDatabase::class.java.methods.firstOrNull {
                    it.parameterCount == 0 && it.returnType == type
                }?.invoke(db) ?: mockkClass(type.kotlin, relaxed = true)
            }
        }
        val backup = constructor.newInstance(*arguments.toTypedArray()) as FullBackupLocalDataSourceImpl
        val target = createRoomMergeSubject(db, stores)
        // Reference imports deliberately exercise ordinary indexed merge without receipt admission.
        val receiver = if (!reference) target else object : MergeLocalDataSource by target {
            override suspend fun applyRoomCheckpoint(bundle: SnapshotBundle, prepare: suspend () -> Unit) =
                target.applyIndexedSnapshot(bundle, prepare)
        }
        return WifiRoomCheckpointSnapshot(backup, receiver)
    }

    internal suspend fun WifiTestNode.seed(count: Int) {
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

    internal suspend fun round(a: WifiTestNode, b: WifiTestNode, reverse: Boolean = false): WifiPreferenceRound =
        exchange(a, b, if (reverse) ba else ab, if (reverse) ab else ba)

    internal suspend fun exchange(
        a: WifiTestNode, b: WifiTestNode, outgoing: WifiPairChannel, incoming: WifiPairChannel,
    ): WifiPreferenceRound {
        val source = a.full()
        val target = b.full()
        val (left, right) = wifiLoopback(
            { WifiEpochNegotiation(a.store, outgoing).exchangeRecoverableWorkspaces(it, tmp.root, source) },
            { WifiEpochNegotiation(b.store, incoming).acceptRecoverableWorkspaces(it, tmp.root, target) },
        )
        if (left.isFailure && right.isFailure) left.exceptionOrNull()?.addSuppressed(right.exceptionOrNull()!!)
        return left.getOrThrow().also { assertEquals(it, right.getOrThrow()) }
    }

    internal suspend fun delivered(a: WifiTestNode, b: WifiTestNode) =
        (round(a, b) as WifiPreferenceRound.Delivered).receipt.manifest

    internal suspend fun WifiTestNode.mergeFullFrom(source: WifiTestNode) {
        val image = tmp.newFile()
        source.full().write(image)
        full(reference = true).withPreparedMerge(image, { db.requireCompatibleDayText(it) }) { merge ->
            db.withTransaction { merge() }
        }
    }

    internal suspend fun compareFullMerge(a: WifiTestNode, b: WifiTestNode) {
        WifiTestNode.open(context, prefix + "reference", true).use { ref ->
            ref.mergeFullFrom(a)
            assertEquals(ref.db.planningReferenceDao().getAll(), b.db.planningReferenceDao().getAll())
            assertEquals(ref.db.planningDao().getAllCommitments().toSet(), b.db.planningDao().getAllCommitments().toSet())
            assertEquals(ref.db.planningCommitmentRelationDao().getAll(), b.db.planningCommitmentRelationDao().getAll())
            fun byPlan(tasks: List<DayTask>) = tasks.associateBy { it.id }
            assertEquals(byPlan(ref.db.dayTaskDao().getAllTasksSync()), byPlan(b.db.dayTaskDao().getAllTasksSync()))
            suspend fun definitions(db: AppDatabase) = db.canonicalDayThemeDao().getAllThemeDefinitionsSync()
                .associate { it.id to it.copy(title = "", description = "", syncedAt = null) }
            assertEquals(definitions(ref.db), definitions(b.db))
            assertEquals(ref.db.canonicalDayThemeDao().getAllDayThemesSync().associateBy { it.id },
                b.db.canonicalDayThemeDao().getAllDayThemesSync().associateBy { it.id })
            assertEquals(ref.db.dailyMetricDao().getAll().toSet(), b.db.dailyMetricDao().getAll().toSet())
            assertEquals(ref.db.dayFocusItemDao().getAllSync().associateBy { it.id },
                b.db.dayFocusItemDao().getAllSync().associateBy { it.id })
            assertEquals(ref.db.canonicalRecurringSeriesDao().getAllSync().map { it.toCanonicalSeries() }.toSet(),
                b.db.canonicalRecurringSeriesDao().getAllSync().map { it.toCanonicalSeries() }.toSet())
            assertEquals(ref.db.dayPlanDao().getAllPlansSync().associateBy { it.id },
                b.db.dayPlanDao().getAllPlansSync().associateBy { it.id })
            assertEquals(ref.db.dayPlanningScopeExtensionDao().getAll().toSet(),
                b.db.dayPlanningScopeExtensionDao().getAll().toSet())
        }
    }

    internal suspend fun WifiTestNode.tomorrow(
        materializer: CanonicalRecurrenceMaterializationAdapter, now: Long = 6000L,
    ): String {
        val next = PersonalPlanningDay(day.date.plusDays(1), day.zone)
        CanonicalDayPlanningAdapter(db, db.dayPlanDao(), db.planningDao(), db.dayPlanningScopeExtensionDao(),
            mockk(relaxed = true)).createOrUpdate(next.start, null, 5000L, next.zone)
        materializer.materializeForPlan(next.scopeId, now)
        return next.scopeId
    }

    internal val themeId get() = canonicalDayThemeId(day.scopeId, "theme")

    internal suspend fun WifiTestNode.addTheme() {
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

    internal suspend fun WifiTestNode.assign(task: String?, version: Long) {
        val links = if (task == null) emptyList() else listOf(DayThemeAssignmentSnapshot(task, listOf(themeId)))
        val doc = DayThemeAssignmentDocumentSnapshot(day.scopeId, links, 2000, 2000 + version, null, version, false)
        db.canonicalDayThemeDao().upsertAssignmentDocuments(listOf(doc.toCanonicalEntity()))
    }

    internal suspend fun WifiTestNode.memberships() = db.canonicalDayThemeDao()
        .getAssignmentDocumentByDayPlanId(day.scopeId)?.toCanonicalSnapshot()?.memberships()

    internal suspend fun WifiTestNode.orientation() {
        db.orientationDao().upsertManagedSubjects(listOf(
            ManagedSubjectEntity("o", "ORIENTATION", "Meaning", null, 1, 1, null, false, 1)))
        db.orientationDao().upsertOrientations(listOf(OrientationEntity("o", "INTENT", null, "UNSET")))
    }
}
