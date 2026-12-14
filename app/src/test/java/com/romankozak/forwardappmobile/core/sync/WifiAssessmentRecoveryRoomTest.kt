package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.google.gson.Gson
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationAssessmentRevisionEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationScoringOverrideEntity
import com.romankozak.forwardappmobile.data.orientation.requireLiveThemeSubjectId
import com.romankozak.forwardappmobile.data.orientation.toCanonicalAssessment
import com.romankozak.forwardappmobile.data.orientation.withCanonicalAssessment
import com.romankozak.forwardappmobile.shared.core.domain.orientation.DEFAULT_ORIENTATION_SCORING_POLICY_V1
import com.romankozak.forwardappmobile.shared.core.models.orientation.AxisAssessment
import com.romankozak.forwardappmobile.shared.core.models.orientation.ImportanceValue
import com.romankozak.forwardappmobile.shared.core.models.orientation.ValueOrigin
import com.romankozak.forwardappmobile.sync.WifiDeliveryManifest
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
class WifiAssessmentRecoveryRoomTest : WifiDayThemeFixture() {
    private val gson = Gson()

    private suspend fun WifiTestNode.assessment() = db.orientationDao().let { dao ->
        dao.getAssessmentsFor(listOf(dao.requireLiveThemeSubjectId("theme"))).single()
    }

    private suspend fun WifiTestNode.revision(id: String) =
        db.orientationDao().getAssessmentRevisionsByIds(listOf(id)).single()

    private suspend fun WifiTestNode.scoringOverride() = db.orientationDao().getScoringOverride(assessment().orientationId)

    private suspend fun WifiTestNode.newOverride(): OrientationScoringOverrideEntity {
        val policy = DEFAULT_ORIENTATION_SCORING_POLICY_V1
        return OrientationScoringOverrideEntity(
            assessment().orientationId, policy.id, policy.version, policy.formulaVersion,
            0.5f, null, null, null, null, 2000L, 2000L, null, false, 1L,
        )
    }

    private fun OrientationAssessmentRevisionEntity.additionalRevision(assessmentJson: String = this.assessmentJson) = copy(
        id = "$id:additional",
        effectiveFrom = effectiveFrom + 1L,
        recordedAt = recordedAt + 1L,
        createdAt = createdAt + 1L,
        updatedAt = updatedAt + 1L,
        syncedAt = null,
        source = "USER",
        assessmentJson = assessmentJson,
    )

    private suspend fun assertFullAfter(a: WifiTestNode, b: WifiTestNode, baseline: WifiDeliveryManifest) =
        delivered(a, b).also {
            assertTrue(it.isFullRoomImage)
            assertEquals(baseline.direction, it.direction)
            assertEquals(baseline.throughInclusive, it.fromExclusive)
            assertTrue(it.throughInclusive > baseline.throughInclusive)
        }

    @Test fun currentAssessmentAloneRequiresFullRecovery() = runBlocking {
        peers { a, b ->
            a.setup()
            val current = a.assessment()
            val values = current.toCanonicalAssessment().copy(
                importance = AxisAssessment(ImportanceValue.HIGH.name, ValueOrigin.EXPLICIT),
            )
            // Import already-valid history before the baseline so only the current row changes after it.
            val alternate = a.revision(current.revisionId).additionalRevision(gson.toJson(values))
            a.db.orientationDao().upsertAssessmentRevisions(listOf(alternate))
            val baseline = delivered(a, b)
            assertTrue(baseline.isFullRoomImage)
            assertEquals(current, b.assessment())
            assertEquals(alternate, b.revision(alternate.id))

            val edited = current.withCanonicalAssessment(values, alternate.id, alternate.updatedAt, gson)
            a.db.orientationDao().upsertAssessments(listOf(edited))
            assertFullAfter(a, b, baseline)
            assertEquals(edited, b.assessment())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun immutableRevisionAloneRequiresFullRecovery() = runBlocking {
        peers { a, b ->
            a.setup()
            val current = a.assessment()
            val baseline = delivered(a, b)
            val extra = a.revision(current.revisionId).additionalRevision()
            a.db.orientationDao().upsertAssessmentRevisions(listOf(extra))

            assertFullAfter(a, b, baseline)
            assertEquals(extra, b.revision(extra.id))
            assertEquals(current, b.assessment())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun scoringOverrideAloneRequiresFullRecoveryOnInsertAndUpdate() = runBlocking {
        peers { a, b ->
            a.setup()
            val baseline = delivered(a, b)
            val inserted = a.newOverride()
            a.db.orientationDao().upsertScoringOverrides(listOf(inserted))
            val first = assertFullAfter(a, b, baseline)
            assertEquals(inserted, b.scoringOverride())

            val edited = inserted.copy(importanceCoordinate = 0.75f, updatedAt = 3000L, version = 2L)
            a.db.orientationDao().upsertScoringOverrides(listOf(edited))
            assertFullAfter(a, b, first)
            assertEquals(edited, b.scoringOverride())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun mixedFullBatchRollsBackWithReceiptThenRetriesBeforeReturningToDeltas() = runBlocking {
        peers { a, b ->
            a.setup()
            val baseline = delivered(a, b)
            val direction = baseline.direction
            val before = b.db.dayTaskDao().getTaskById("t0")
            val override = a.newOverride()
            val beforeJournal = WorkspaceOwnerJournal(b.sql).window()
            a.db.withTransaction {
                a.db.dayTaskDao().updateNotesIfLive("t0", "mixed", 2000L)
                a.db.orientationDao().upsertScoringOverrides(listOf(override))
            }
            b.sql.execSQL(
                """CREATE TRIGGER fail_assessment_receipt BEFORE UPDATE ON wifi_delivery
                   WHEN NEW.role='RECEIVE' BEGIN SELECT RAISE(ABORT, 'test assessment receipt failure'); END""",
            )
            val failure = requireNotNull(runCatching { round(a, b) }.exceptionOrNull())
            val trace = failure.stackTraceToString()
            assertTrue(trace, trace.contains("test assessment receipt failure"))
            val sender = a.store.sender(direction)
            val frozen = requireNotNull(sender.pending)
            assertTrue(frozen.isFullRoomImage)
            assertEquals(baseline.throughInclusive, sender.acknowledgedThrough)
            assertEquals(baseline, b.store.receiver(direction).lastReceipt?.manifest)
            assertEquals(beforeJournal, WorkspaceOwnerJournal(b.sql).window())
            assertEquals(before, b.db.dayTaskDao().getTaskById("t0"))
            assertNull(b.scoringOverride())

            b.sql.execSQL("DROP TRIGGER fail_assessment_receipt")
            a.db.dayTaskDao().updateNotesIfLive("t0", "later", 3000L)
            assertEquals(frozen, delivered(a, b))
            assertEquals("mixed", b.db.dayTaskDao().getTaskById("t0")?.notes)
            assertEquals(override, b.scoringOverride())
            val delta = delivered(a, b)
            assertFalse(delta.isFullRoomImage)
            assertEquals(frozen.throughInclusive, delta.fromExclusive)
            assertEquals("later", b.db.dayTaskDao().getTaskById("t0")?.notes)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun reinstallAddsMissingCaptureToExistingJournalAndPreservesTheCursor() = runBlocking {
        peers { a, b ->
            a.setup()
            val baseline = delivered(a, b)
            val window = WorkspaceOwnerJournal(a.sql).window()
            a.sql.execSQL("DROP TRIGGER capture_day_checkpoint_orientation_scoring_overrides_INSERT")
            a.store.install()
            a.store.install()
            assertEquals(window, WorkspaceOwnerJournal(a.sql).window())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            val override = a.newOverride()
            a.db.orientationDao().upsertScoringOverrides(listOf(override))
            val next = assertFullAfter(a, b, baseline)
            assertEquals(baseline.throughInclusive + 1L, next.throughInclusive)
            assertEquals(override, b.scoringOverride())
        }
    }

    @Test fun syncedAtAcknowledgementsDoNotAdvanceTheJournal() = runBlocking {
        peers { a, b ->
            a.setup()
            val current = a.assessment()
            val revision = a.revision(current.revisionId)
            val override = a.newOverride()
            val dao = a.db.orientationDao()
            dao.upsertScoringOverrides(listOf(override))
            val baseline = delivered(a, b)
            val history = WorkspaceOwnerJournal(a.sql).window()
            assertEquals(1, dao.markAssessmentSynced(current.orientationId, current.version, 5000L))
            assertEquals(1, dao.markAssessmentRevisionSynced(revision.id, revision.version, 5000L))
            assertEquals(1, dao.markScoringOverrideSynced(override.orientationId, override.version, 5000L))
            assertEquals(history, WorkspaceOwnerJournal(a.sql).window())
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
        }
    }

    @Test fun physicalAssessmentDeletionCannotBeAcknowledged() = runBlocking {
        peers { a, b ->
            a.setup()
            val current = a.assessment()
            val baseline = delivered(a, b)
            a.sql.execSQL("DELETE FROM orientation_assessments WHERE orientationId=?", arrayOf(current.orientationId))
            assertDeletionBlocked(a, b, baseline)
            assertEquals(current, b.assessment())
        }
    }

    @Test fun physicalHistoryDeletionCannotBeAcknowledged() = runBlocking {
        peers { a, b ->
            a.setup()
            val extra = a.revision(a.assessment().revisionId).additionalRevision()
            a.db.orientationDao().upsertAssessmentRevisions(listOf(extra))
            val baseline = delivered(a, b)
            a.sql.execSQL("DELETE FROM orientation_assessment_revisions WHERE id=?", arrayOf(extra.id))
            assertDeletionBlocked(a, b, baseline)
            assertEquals(extra, b.revision(extra.id))
        }
    }

    @Test fun physicalScoringOverrideDeletionCannotBeAcknowledged() = runBlocking {
        peers { a, b ->
            a.setup()
            val override = a.newOverride()
            a.db.orientationDao().upsertScoringOverrides(listOf(override))
            val baseline = delivered(a, b)
            a.sql.execSQL("DELETE FROM orientation_scoring_overrides WHERE orientationId=?", arrayOf(override.orientationId))
            assertDeletionBlocked(a, b, baseline)
            assertEquals(override, b.scoringOverride())
        }
    }

    private suspend fun assertDeletionBlocked(a: WifiTestNode, b: WifiTestNode, baseline: WifiDeliveryManifest) {
        assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
        val sender = a.store.sender(baseline.direction)
        assertNull(sender.pending)
        assertEquals(baseline.throughInclusive, sender.acknowledgedThrough)
        assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
    }
}
