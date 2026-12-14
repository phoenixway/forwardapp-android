package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.entities.orientation.ManagedSubjectConversionEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.managedSubjectConversionId
import com.romankozak.forwardappmobile.data.orientation.CanonicalOrientationRepository
import com.romankozak.forwardappmobile.data.orientation.CanonicalSubjectConversionStore
import com.romankozak.forwardappmobile.shared.core.models.orientation.OrientationKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class WifiConversionRecoveryRoomTest : WifiDayThemeFixture() {
    private suspend fun WifiTestNode.seedConversionTarget(): ManagedSubjectConversionEntity {
        val repository = CanonicalOrientationRepository(db, db.orientationDao())
        val id = repository.createOrientation(OrientationKind.PROJECT, "Project", now = 1000L)
        repository.updateOrientationSemantics(id, "Converted project", null, expectedVersion = 1L, now = 2000L)
        return ManagedSubjectConversionEntity(
            id = managedSubjectConversionId(id, 1L),
            subjectId = id,
            formatVersion = 1,
            fromType = "ASPECT",
            toType = "ORIENTATION",
            targetOrientationKind = "PROJECT",
            fromSubjectVersion = 1L,
            toSubjectVersion = 2L,
            previousAspectParentId = null,
            previousAspectOrder = 3L,
            previousAspectArchived = false,
            createdAt = 2000L,
            updatedAt = 2000L,
            version = 1L,
            syncedAt = null,
        )
    }

    @Test fun conversionFactAloneDeliversAFullImageAndPreservesTheTarget() = runBlocking {
        peers { a, b ->
            WifiTestNode.open(context, prefix + "reference", true).use { reference ->
                a.setup()
                // Baseline a valid post-conversion subject so the only later write is the fact.
                val fact = a.seedConversionTarget()
                val baseline = delivered(a, b)
                assertTrue(baseline.isFullRoomImage)
                reference.mergeFullFrom(a)
                assertEquals(WifiPreferenceRound.Idle, round(a, b))
                assertTrue(b.db.managedSubjectConversionDao().getAll().isEmpty())
                val subject = b.db.orientationDao().getManagedSubject(fact.subjectId)
                assertEquals(fact.toSubjectVersion, requireNotNull(subject).version)

                CanonicalSubjectConversionStore(a.db).merge(listOf(fact))
                val recovery = delivered(a, b)
                assertTrue(recovery.isFullRoomImage)
                assertEquals(baseline.direction, recovery.direction)
                assertEquals(baseline.throughInclusive, recovery.fromExclusive)
                assertEquals(baseline.throughInclusive + 1L, recovery.throughInclusive)
                assertEquals(recovery, b.store.receiver(recovery.direction).lastReceipt?.manifest)
                assertEquals(listOf(fact), b.db.managedSubjectConversionDao().getAll())
                assertEquals(subject, b.db.orientationDao().getManagedSubject(fact.subjectId))
                reference.mergeFullFrom(a)
                assertEquals(reference.db.managedSubjectConversionDao().getAll(), b.db.managedSubjectConversionDao().getAll())

                val journal = WorkspaceOwnerJournal(a.sql)
                val history = journal.window()
                assertEquals(1, a.db.managedSubjectConversionDao().acknowledge(fact.id, fact.version, 3000L))
                assertEquals(history, journal.window())
                assertEquals(WifiPreferenceRound.Idle, round(a, b))

                a.db.dayTaskDao().updateNotesIfLive("t0", "After recovery", 4000L)
                val delta = delivered(a, b)
                assertFalse(delta.isFullRoomImage)
                assertEquals(recovery.throughInclusive, delta.fromExclusive)
                assertEquals("After recovery", b.db.dayTaskDao().getTaskById("t0")?.notes)
            }
        }
    }

    @Test fun physicalConversionDeletionCannotBeAcknowledged() = runBlocking {
        peers { a, b ->
            val fact = a.seedConversionTarget()
            CanonicalSubjectConversionStore(a.db).merge(listOf(fact))
            val baseline = delivered(a, b)
            assertEquals(listOf(fact), b.db.managedSubjectConversionDao().getAll())

            a.sql.execSQL("DELETE FROM managed_subject_conversions WHERE id=?", arrayOf(fact.id))
            assertTrue(a.db.managedSubjectConversionDao().getAll().isEmpty())
            assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
            val sender = a.store.sender(baseline.direction)
            assertNull(sender.pending)
            assertEquals(baseline.throughInclusive, sender.acknowledgedThrough)
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertEquals(listOf(fact), b.db.managedSubjectConversionDao().getAll())
        }
    }
}
