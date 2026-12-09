package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.core.data.models.entities.TaskPriority
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayFocusItem
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayPlan
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayTask
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.ManagedSubjectConversionEntity
import com.romankozak.forwardappmobile.core.data.models.sync.FullAppBackup
import com.romankozak.forwardappmobile.core.data.models.sync.SettingsContent
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.SubjectConversionSnapshotAdapter
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toSnapshot
import com.romankozak.forwardappmobile.data.planning.PlanningSourceRoomFixture
import com.romankozak.forwardappmobile.sync.SyncFileService
import com.romankozak.forwardappmobile.sync.WifiSnapshotMeasurement
import com.romankozak.forwardappmobile.sync.WifiSnapshotPhase
import com.romankozak.forwardappmobile.sync.datasource.FullBackupLocalDataSource
import com.romankozak.forwardappmobile.sync.datasource.WifiDaySnapshotRows
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WifiDaySnapshotExportRoomTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun pagedExportMatchesLegacyEnvelopeIncludingTombstonesAndConversionMarker() = runBlocking {
        PlanningSourceRoomFixture().use { fixture ->
            val db = fixture.db
            val plans = db.dayPlanDao()
            val focusItems = db.dayFocusItemDao()
            val tasks = db.dayTaskDao()
            val count = DAY_SNAPSHOT_PAGE_SIZE * 2 + 5
            val days = List(count) { index ->
                DayPlan(id = "day-$index", date = 1_000L + index, createdAt = 1L, updatedAt = 1L, isDeleted = index % 5 == 0)
            }
            val priorities = days.mapIndexed { index, day ->
                DayFocusItem(
                    id = "priority-$index", dayPlanId = day.id, title = "Priority $index",
                    createdAt = 1L, updatedAt = 2L, isDeleted = index % 5 == 0,
                    recurrenceSeriesId = "focus-series", recurrenceOccurrenceDayKey = "2026-12-08",
                    recurrenceSourceSeriesVersion = 3L,
                )
            }
            val dayTasks = days.mapIndexed { index, day ->
                DayTask(
                    id = "task-$index", dayPlanId = day.id, title = "Task \"$index\"\nПлан",
                    priority = TaskPriority.MEDIUM, createdAt = 1L, updatedAt = 2L,
                    isDeleted = index % 5 == 0, realizedDayFocusItemIds = listOf(priorities[index].id),
                )
            }
            plans.insertPlans(days.reversed())
            focusItems.insertAll(priorities.reversed())
            tasks.insertTasks(dayTasks.reversed())

            val conversion = ManagedSubjectConversionEntity(
                "subject:1", "subject", 1, "ASPECT", "ORIENTATION", "PROJECT",
                1, 2, null, 0, false, 1, 2, 1, null,
            )
            val base = SnapshotBundle(version = 2, exportedAt = 42L, managedSubjectConversions = listOf(conversion))
            val settings = mapOf("theme" to "dark")
            val dataSource = mockk<FullBackupLocalDataSource>()
            coEvery { dataSource.getSettingsSnapshot() } returns settings
            coEvery { dataSource.withFullWifiSnapshot(any()) } coAnswers {
                val write = firstArg<suspend (SnapshotBundle, WifiDaySnapshotRows) -> Unit>()
                db.withTransaction { write(base, wifiDaySnapshotRows(plans, focusItems, tasks)) }
            }
            val service = SyncFileService(mockk(), dataSource, mockk(), mockk(), mockk(), mockk())

            val file = temporary.newFile()
            val measurements = mutableListOf<WifiSnapshotMeasurement>()
            service.writeFullWifiBackup(file) { measurements.add(it) }
            assertEquals(WifiSnapshotPhase.EXPORT, measurements.single().phase)
            coVerify(exactly = 0) { dataSource.loadFullSnapshotBundle() }

            val raw = file.readText()
            for (field in listOf("dayPlans", "dayFocusItems", "dayTasks")) {
                assertEquals(1, Regex("\"$field\"\\s*:").findAll(raw).count())
            }
            val emitted = JsonParser.parseString(raw).asJsonObject
            val legacy = FullAppBackup(
                exportedAt = emitted.get("exportedAt").asLong,
                settings = SettingsContent(settings),
                snapshotBundle = base.copy(
                    dayPlans = plans.getAllPlansSync().sortedBy { it.id }.map { it.toSnapshot() },
                    dayFocusItems = focusItems.getAllSync().sortedBy { it.id }.map { it.toCanonicalDaySnapshot() },
                    dayTasks = tasks.getAllTasksSync().sortedBy { it.id }.map { it.toCanonicalDaySnapshot() },
                ),
            )
            val codec = GsonBuilder().registerTypeAdapterFactory(SubjectConversionSnapshotAdapter()).create()
            assertEquals(codec.toJsonTree(legacy), emitted)
            assertEquals(legacy, codec.fromJson(raw, FullAppBackup::class.java))
        }
    }
}
