package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.entities.orientation.ManagedSubjectConversionEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.managedSubjectConversionId
import com.romankozak.forwardappmobile.data.hierarchy.HierarchyPlacementLifecycleCoordinator
import com.romankozak.forwardappmobile.data.orientation.CanonicalAspectConversionCoordinator
import com.romankozak.forwardappmobile.data.orientation.CanonicalAspectLinksRepository
import com.romankozak.forwardappmobile.data.orientation.CanonicalAspectRepository
import com.romankozak.forwardappmobile.data.orientation.CanonicalOrientationRepository
import com.romankozak.forwardappmobile.data.orientation.CanonicalSemanticTagRepository
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningReferenceRepository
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

    @Test fun aspectConversionAndRelayReplaceTheSubtypeWithoutLosingDeletionEvidence() = runBlocking {
        peers { a, b ->
            WifiTestNode.open(context, prefix + "C", true).use { c ->
                val cId = wifiTestIdentity(tmp.root, "c")
                val bc = bId.confirm(cId.certificate)
                val cb = cId.confirm(bId.certificate)
                suspend fun relay() = exchange(b, c, bc, cb)
                val dao = a.db.orientationDao()
                val aspects = CanonicalAspectRepository(a.db, dao, HierarchyPlacementLifecycleCoordinator(a.db))
                val service = CanonicalAspectConversionCoordinator(
                    a.db, CanonicalOrientationRepository(a.db, dao), aspects,
                    CanonicalAspectLinksRepository(a.db, dao, a.db.contextDao()),
                    CanonicalSemanticTagRepository(a.db), CanonicalPlanningReferenceRepository(a.db),
                )
                val id = aspects.create("Area", now = 1000L)
                val plan = service.preview(id)
                val baseline = delivered(a, b)
                assertTrue((relay() as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
                val original = requireNotNull(dao.getAspect(id))
                assertEquals(original, c.db.orientationDao().getAspect(id))

                a.sql.execSQL("""CREATE TRIGGER abort_conversion BEFORE INSERT ON managed_subject_conversions
                    BEGIN SELECT RAISE(ABORT,'test conversion rollback'); END""")
                val failure = runCatching { service.convert(plan, OrientationKind.PROJECT, 2000L) }.exceptionOrNull()
                assertTrue(requireNotNull(failure).stackTraceToString().contains("test conversion rollback"))
                assertEquals(original, dao.getAspect(id))
                assertEquals(WifiPreferenceRound.Idle, round(a, b))
                a.sql.execSQL("DROP TRIGGER abort_conversion")
                service.convert(plan, OrientationKind.PROJECT, 2000L)
                b.sql.execSQL("""CREATE TRIGGER abort_conversion_receipt BEFORE UPDATE ON wifi_delivery
                    WHEN NEW.role='RECEIVE' BEGIN SELECT RAISE(ABORT,'test conversion receipt'); END""")
                val rejected = runCatching { round(a, b) }.exceptionOrNull()
                assertTrue(requireNotNull(rejected).stackTraceToString().contains("test conversion receipt"))
                val frozen = requireNotNull(a.store.sender(baseline.direction).pending)
                assertTrue(frozen.isFullRoomImage)
                assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
                assertEquals(original, b.db.orientationDao().getAspect(id))
                assertEquals(WifiPreferenceRound.Idle, relay())
                b.sql.execSQL("DROP TRIGGER abort_conversion_receipt")
                assertEquals(frozen, delivered(a, b))
                assertTrue((relay() as WifiPreferenceRound.Delivered).receipt.manifest.isFullRoomImage)
                for (peer in listOf(b, c)) {
                    val target = peer.db.orientationDao()
                    assertNull(target.getAspect(id))
                    assertEquals("PROJECT", target.getOrientation(id)?.kind)
                    assertEquals(dao.getManagedSubject(id), target.getManagedSubject(id))
                    assertEquals(a.db.managedSubjectConversionDao().getAll(), peer.db.managedSubjectConversionDao().getAll())
                    assertFalse(peer.sql.query("SELECT 1 FROM capture_aspect_conversion").use { it.moveToFirst() })
                }
                assertEquals(WifiPreferenceRound.Idle, relay())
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
