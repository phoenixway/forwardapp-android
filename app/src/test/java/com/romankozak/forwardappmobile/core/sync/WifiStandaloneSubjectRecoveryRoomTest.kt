package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.AspectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.ManagedSubjectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationEntity
import com.romankozak.forwardappmobile.sync.WifiDeliveryManifest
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
class WifiStandaloneSubjectRecoveryRoomTest : WifiDayThemeFixture() {
    private val subject = ManagedSubjectEntity(
        id = "standalone",
        subjectType = "ORIENTATION",
        title = "Read",
        description = null,
        createdAt = 2000L,
        updatedAt = 2000L,
        syncedAt = null,
        isDeleted = false,
        version = 1L,
    )
    private val orientation = OrientationEntity(subject.id, "INTENT", "ACTIVE", "EXPLICIT")
    private val aspectSubject = subject.copy(id = "aspect", subjectType = "ASPECT", title = "Area")
    private val aspect = AspectEntity(aspectSubject.id, null, 0L, false)

    @Test fun standaloneCreationCommonEditsAndRetirementUseFullRecovery() = runBlocking {
        peers { a, b ->
            a.setup()
            val baseline = delivered(a, b)
            val source = a.db.orientationDao()
            val receiver = b.db.orientationDao()
            assertNull(receiver.getManagedSubject(subject.id))

            a.addStandaloneOrientation()
            val created = assertFullAfter(a, b, baseline)
            assertEquals(subject, receiver.getManagedSubject(subject.id))
            assertEquals(orientation, receiver.getOrientation(subject.id))

            assertEquals(1, source.markSubjectSynced(subject.id, subject.version, 2500L))
            assertEquals(WifiPreferenceRound.Idle, round(a, b))

            val edited = subject.copy(title = "Write", description = "Journal", updatedAt = 3000L, version = 2L)
            source.upsertManagedSubjects(listOf(edited))
            val updated = assertFullAfter(a, b, created)
            assertEquals(edited, receiver.getManagedSubject(subject.id))
            assertEquals(orientation, receiver.getOrientation(subject.id))

            val retired = edited.copy(updatedAt = 4000L, isDeleted = true, version = 3L)
            source.upsertManagedSubjects(listOf(retired))
            assertFullAfter(a, b, updated)
            assertEquals(retired, receiver.getManagedSubject(subject.id))
            compareSubjectsWithFullMerge(a, b)

            assertEquals(1, source.markSubjectSynced(retired.id, retired.version, 4500L))
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            a.db.dayTaskDao().updateNotesIfLive("t0", "After recovery", 5000L)
            assertFalse(delivered(a, b).isFullRoomImage)
            assertEquals("After recovery", b.db.dayTaskDao().getTaskById("t0")?.notes)
        }
    }

    @Test fun versionedStandaloneLifecycleAndAspectEditsMatchFullMerge() = runBlocking {
        peers { a, b ->
            a.setup()
            a.addStandaloneOrientation()
            a.addStandaloneAspect()
            val baseline = delivered(a, b)
            val source = a.db.orientationDao()
            val receiver = b.db.orientationDao()
            assertEquals(aspect, receiver.getAspect(aspect.subjectId))

            val paused = orientation.copy(lifecycle = "PAUSED")
            a.db.withTransaction {
                source.upsertOrientations(listOf(paused))
                source.upsertManagedSubjects(listOf(subject.copy(updatedAt = 3000L, version = 2L)))
            }
            val updated = assertFullAfter(a, b, baseline)
            assertEquals(paused, receiver.getOrientation(subject.id))

            val archived = aspect.copy(aspectOrder = 3L, archived = true)
            a.db.withTransaction {
                source.upsertManagedSubjects(listOf(aspectSubject.copy(updatedAt = 4000L, version = 2L)))
                source.upsertAspects(listOf(archived))
            }
            assertFullAfter(a, b, updated)
            assertEquals(archived, receiver.getAspect(aspect.subjectId))
            compareSubjectsWithFullMerge(a, b)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun unversionedOrientationLifecycleChangeRequiresFullButCannotBeAcknowledged() = runBlocking {
        peers { a, b ->
            a.setup()
            a.addStandaloneOrientation()
            val baseline = delivered(a, b)
            a.db.orientationDao().upsertOrientations(listOf(orientation.copy(lifecycle = "PAUSED")))

            assertUnversionedChangeBlocked(a, b, baseline)
            assertEquals(orientation, b.db.orientationDao().getOrientation(subject.id))
        }
    }

    @Test fun unversionedAspectOrderAndArchiveChangeRequiresFullButCannotBeAcknowledged() = runBlocking {
        peers { a, b ->
            a.setup()
            a.addStandaloneAspect()
            val baseline = delivered(a, b)
            a.db.orientationDao().upsertAspects(listOf(aspect.copy(aspectOrder = 4L, archived = true)))

            assertUnversionedChangeBlocked(a, b, baseline)
            assertEquals(aspect, b.db.orientationDao().getAspect(aspect.subjectId))
        }
    }

    @Test fun physicalSubjectRemovalCannotBeAcknowledgedEvenWithAnOtherwiseSupportedEdit() = runBlocking {
        peers { a, b ->
            a.setup()
            a.addStandaloneOrientation()
            val baseline = delivered(a, b)
            val task = b.db.dayTaskDao().getTaskById("t0")
            a.sql.execSQL("DELETE FROM managed_subjects WHERE id=?", arrayOf(subject.id))
            a.db.dayTaskDao().updateNotesIfLive("t0", "Blocked edit", 3000L)

            assertNull(a.db.orientationDao().getManagedSubject(subject.id))
            assertNull(a.db.orientationDao().getOrientation(subject.id))
            assertDeletionBlocked(a, b, baseline)
            assertEquals(subject, b.db.orientationDao().getManagedSubject(subject.id))
            assertEquals(orientation, b.db.orientationDao().getOrientation(subject.id))
            assertEquals(task, b.db.dayTaskDao().getTaskById("t0"))
        }
    }

    @Test fun physicalOrientationRemovalCannotBeAcknowledged() = runBlocking {
        peers { a, b ->
            a.setup()
            a.addStandaloneOrientation()
            val baseline = delivered(a, b)
            a.sql.execSQL("DELETE FROM orientations WHERE subjectId=?", arrayOf(subject.id))

            assertNull(a.db.orientationDao().getOrientation(subject.id))
            assertDeletionBlocked(a, b, baseline)
            assertEquals(orientation, b.db.orientationDao().getOrientation(subject.id))
        }
    }

    @Test fun physicalAspectRemovalCannotBeAcknowledged() = runBlocking {
        peers { a, b ->
            a.setup()
            a.addStandaloneAspect()
            val baseline = delivered(a, b)
            a.sql.execSQL("DELETE FROM aspects WHERE subjectId=?", arrayOf(aspect.subjectId))

            assertNull(a.db.orientationDao().getAspect(aspect.subjectId))
            assertDeletionBlocked(a, b, baseline)
            assertEquals(aspect, b.db.orientationDao().getAspect(aspect.subjectId))
        }
    }

    private suspend fun WifiTestNode.addStandaloneOrientation() = db.withTransaction {
        db.orientationDao().upsertManagedSubjects(listOf(subject))
        db.orientationDao().upsertOrientations(listOf(orientation))
    }

    private suspend fun WifiTestNode.addStandaloneAspect() = db.withTransaction {
        db.orientationDao().upsertManagedSubjects(listOf(aspectSubject))
        db.orientationDao().upsertAspects(listOf(aspect))
    }

    private suspend fun assertFullAfter(a: WifiTestNode, b: WifiTestNode, baseline: WifiDeliveryManifest) =
        delivered(a, b).also {
            assertTrue(it.isFullRoomImage)
            assertEquals(baseline.direction, it.direction)
            assertEquals(baseline.throughInclusive, it.fromExclusive)
            assertTrue(it.throughInclusive > baseline.throughInclusive)
        }

    private suspend fun assertUnversionedChangeBlocked(
        a: WifiTestNode,
        b: WifiTestNode,
        baseline: WifiDeliveryManifest,
    ) {
        assertTrue(runCatching { round(a, b) }.isFailure)
        val sender = a.store.sender(baseline.direction)
        assertTrue(requireNotNull(sender.pending).isFullRoomImage)
        assertEquals(baseline.throughInclusive, sender.acknowledgedThrough)
        assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
    }

    private suspend fun assertDeletionBlocked(
        a: WifiTestNode,
        b: WifiTestNode,
        baseline: WifiDeliveryManifest,
    ) {
        assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
        val sender = a.store.sender(baseline.direction)
        assertNull(sender.pending)
        assertEquals(baseline.throughInclusive, sender.acknowledgedThrough)
        assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
    }

    private suspend fun compareSubjectsWithFullMerge(a: WifiTestNode, b: WifiTestNode) {
        WifiTestNode.open(context, prefix + "reference", true).use { ref ->
            ref.mergeFullFrom(a)
            val expected = ref.db.orientationDao()
            val actual = b.db.orientationDao()
            assertEquals(expected.getManagedSubject(subject.id), actual.getManagedSubject(subject.id))
            assertEquals(expected.getOrientation(subject.id), actual.getOrientation(subject.id))
            assertEquals(expected.getManagedSubject(aspectSubject.id), actual.getManagedSubject(aspectSubject.id))
            assertEquals(expected.getAspect(aspect.subjectId), actual.getAspect(aspect.subjectId))
        }
    }
}
