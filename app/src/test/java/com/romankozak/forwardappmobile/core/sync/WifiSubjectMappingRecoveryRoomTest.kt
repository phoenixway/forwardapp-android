package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.google.gson.Gson
import com.romankozak.forwardappmobile.core.data.models.entities.Goal
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.ThemeDefinitionEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.LegacySubjectMappingEntity
import com.romankozak.forwardappmobile.data.orientation.CanonicalOrientationBootstrapper
import com.romankozak.forwardappmobile.data.orientation.LegacySubjectUuid
import com.romankozak.forwardappmobile.data.orientation.toCanonicalRows
import com.romankozak.forwardappmobile.data.orientation.toCutOverCanonicalThemeRows
import com.romankozak.forwardappmobile.data.orientation.toEffectiveOrientation
import com.romankozak.forwardappmobile.shared.core.models.orientation.LegacySubjectMappingState
import com.romankozak.forwardappmobile.sync.WifiDeliveryManifest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class WifiSubjectMappingRecoveryRoomTest : WifiDayThemeFixture() {
    @Test fun goalMappingAloneRequiresFullRecoveryOnInsertAndStateChange() = runBlocking {
        peers { a, b ->
            val inserted = a.setupGoal()
            val baseline = delivered(a, b)
            assertTrue(baseline.isFullRoomImage)
            assertNull(b.mapping(inserted))
            assertEquals(a.db.orientationDao().getManagedSubject(inserted.subjectId),
                b.db.orientationDao().getManagedSubject(inserted.subjectId))

            a.db.orientationDao().upsertLegacyMappings(listOf(inserted))
            val first = assertFullAfter(a, b, baseline)
            assertEquals(inserted, b.mapping(inserted))

            val activated = inserted.copy(state = LegacySubjectMappingState.CUT_OVER.name, updatedAt = 3000L, version = 2L)
            a.db.orientationDao().upsertLegacyMappings(listOf(activated))
            assertFullAfter(a, b, first)
            assertEquals(activated, b.mapping(activated))
            compareWithFullMerge(a, b, activated)

            assertEquals(1, a.db.orientationDao().markLegacyMappingSynced(activated.id, activated.version, 4000L))
            assertEquals(4000L, a.mapping(activated)?.syncedAt)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun physicalGoalMappingRemovalCannotBeAcknowledged() = runBlocking {
        peers { a, b ->
            val row = a.setupGoal()
            a.db.orientationDao().upsertLegacyMappings(listOf(row))
            val baseline = delivered(a, b)
            assertEquals(row, b.mapping(row))

            a.sql.execSQL("DELETE FROM legacy_subject_mappings WHERE id=?", arrayOf(row.id))

            assertNull(a.mapping(row))
            assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
            val sender = a.store.sender(baseline.direction)
            assertNull(sender.pending)
            assertEquals(baseline.throughInclusive, sender.acknowledgedThrough)
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertEquals(row, b.mapping(row))
        }
    }

    @Test fun unmarkedThemeSubjectThenMappingRequiresFullRecovery() = runBlocking {
        assertUnmarkedThemeRequiresFull(mappingFirst = false)
    }

    @Test fun unmarkedThemeMappingThenSubjectRequiresFullRecovery() = runBlocking {
        assertUnmarkedThemeRequiresFull(mappingFirst = true)
    }

    private suspend fun assertUnmarkedThemeRequiresFull(mappingFirst: Boolean) {
        peers { a, b ->
            a.setup()
            val definition = ThemeDefinitionEntity(
                id = "raw-theme", title = "Raw Theme", colorArgb = 42L, iconKey = "key", description = "",
                carryForward = false, archived = false, createdAt = 2000L, updatedAt = 2000L,
                syncedAt = null, version = 1L, isDeleted = false,
            )
            val rows = definition.toCutOverCanonicalThemeRows(Gson(), CanonicalOrientationBootstrapper.CURRENT_BOOTSTRAP_VERSION)
            // The baseline carries the definition without any Day occurrence or Planning participant.
            a.db.canonicalDayThemeDao().upsertThemeDefinitions(listOf(definition))
            val baseline = delivered(a, b)
            assertNull(b.mapping(rows.mapping))
            assertNull(b.db.orientationDao().getManagedSubject(rows.subject.id))

            val dao = a.db.orientationDao()
            a.db.withTransaction {
                if (mappingFirst) {
                    a.sql.execSQL("PRAGMA defer_foreign_keys = TRUE")
                    dao.upsertLegacyMappings(listOf(rows.mapping))
                }
                // Write only the endpoint and mapping. An assessment or Day write would also force full recovery.
                dao.upsertManagedSubjects(listOf(rows.subject))
                dao.upsertOrientations(listOf(rows.orientation))
                if (!mappingFirst) dao.upsertLegacyMappings(listOf(rows.mapping))
            }

            assertFullAfter(a, b, baseline)
            assertEquals(rows.mapping, b.mapping(rows.mapping))
            assertEquals(rows.subject, b.db.orientationDao().getManagedSubject(rows.subject.id))
            assertEquals(rows.orientation, b.db.orientationDao().getOrientation(rows.subject.id))
            compareWithFullMerge(a, b, rows.mapping)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    private suspend fun WifiTestNode.setupGoal(): LegacySubjectMappingEntity {
        setup()
        val goal = Goal(id = "source-goal", text = "Source Goal", completed = false,
            createdAt = 2000L, updatedAt = 2000L, version = 1L)
        val rows = goal.toEffectiveOrientation(LegacySubjectUuid)
            .toCanonicalRows(Gson(), CanonicalOrientationBootstrapper.CURRENT_BOOTSTRAP_VERSION)
        db.goalDao().insertGoal(goal)
        db.orientationDao().apply {
            upsertManagedSubjects(listOf(rows.subject))
            upsertOrientations(listOf(rows.orientation))
            upsertAssessmentRevisions(listOf(rows.revision))
            upsertAssessments(listOf(rows.assessment))
        }
        return rows.mapping
    }

    private suspend fun WifiTestNode.mapping(row: LegacySubjectMappingEntity) =
        db.orientationDao().getLegacyMapping(row.sourceType, row.sourceId)

    private suspend fun assertFullAfter(a: WifiTestNode, b: WifiTestNode, baseline: WifiDeliveryManifest) =
        delivered(a, b).also {
            assertTrue(it.isFullRoomImage)
            assertEquals(baseline.direction, it.direction)
            assertEquals(baseline.throughInclusive, it.fromExclusive)
            assertTrue(it.throughInclusive > baseline.throughInclusive)
        }

    private suspend fun compareWithFullMerge(a: WifiTestNode, b: WifiTestNode, row: LegacySubjectMappingEntity) {
        WifiTestNode.open(context, prefix + "reference", true).use { reference ->
            reference.mergeFullFrom(a)
            assertEquals(reference.mapping(row), b.mapping(row))
            val expected = reference.db.orientationDao()
            val actual = b.db.orientationDao()
            assertEquals(expected.getManagedSubject(row.subjectId), actual.getManagedSubject(row.subjectId))
            assertEquals(expected.getOrientation(row.subjectId), actual.getOrientation(row.subjectId))
        }
    }
}
