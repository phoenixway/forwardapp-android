package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.entities.orientation.AspectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.AspectOrientationRefEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.ManagedSubjectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationRelationEntity
import com.romankozak.forwardappmobile.data.orientation.requireLiveThemeSubjectId
import com.romankozak.forwardappmobile.shared.core.models.orientation.AspectOrientationRelationType
import com.romankozak.forwardappmobile.shared.core.models.orientation.OrientationRelationType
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
class WifiSemanticGraphRecoveryRoomTest : WifiDayThemeFixture() {
    @Test fun orientationRelationAloneRequiresFullRecoveryOnInsertAndReorder() = runBlocking {
        peers { a, b ->
            val theme = a.setupGraph()
            val baseline = delivered(a, b)
            assertTrue(baseline.isFullRoomImage)
            assertTrue(b.relations().isEmpty())

            val inserted = relation(theme)
            a.db.orientationDao().upsertOrientationRelations(listOf(inserted))
            val first = assertFullAfter(a, b, baseline)
            assertEquals(listOf(inserted), b.relations())

            val reordered = inserted.copy(relationOrder = 4L, updatedAt = 3000L, version = 2L)
            a.db.orientationDao().upsertOrientationRelations(listOf(reordered))
            assertFullAfter(a, b, first)
            assertEquals(listOf(reordered), b.relations())
            compareGraphWithFullMerge(a, b)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun aspectMembershipAloneRequiresFullRecoveryOnInsertAndTombstone() = runBlocking {
        peers { a, b ->
            val theme = a.setupGraph()
            val baseline = delivered(a, b)
            assertTrue(baseline.isFullRoomImage)
            assertTrue(b.aspectRefs().isEmpty())

            val inserted = aspectRef(theme)
            a.db.orientationDao().upsertAspectOrientationRefs(listOf(inserted))
            val first = assertFullAfter(a, b, baseline)
            assertEquals(listOf(inserted), b.aspectRefs())

            val tombstone = inserted.copy(isDeleted = true, updatedAt = 3000L, version = 2L)
            a.db.orientationDao().upsertAspectOrientationRefs(listOf(tombstone))
            assertFullAfter(a, b, first)
            assertEquals(listOf(tombstone), b.aspectRefs())
            compareGraphWithFullMerge(a, b)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun physicalOrientationRelationRemovalCannotBeAcknowledged() = runBlocking {
        peers { a, b ->
            val row = relation(a.setupGraph())
            a.db.orientationDao().upsertOrientationRelations(listOf(row))
            val baseline = delivered(a, b)
            assertEquals(listOf(row), b.relations())

            a.sql.execSQL("DELETE FROM orientation_relations WHERE id=?", arrayOf(row.id))

            assertTrue(a.relations().isEmpty())
            assertDeletionBlocked(a, b, baseline)
            assertEquals(listOf(row), b.relations())
        }
    }

    @Test fun physicalAspectMembershipRemovalCannotBeAcknowledged() = runBlocking {
        peers { a, b ->
            val row = aspectRef(a.setupGraph())
            a.db.orientationDao().upsertAspectOrientationRefs(listOf(row))
            val baseline = delivered(a, b)
            assertEquals(listOf(row), b.aspectRefs())

            a.sql.execSQL("DELETE FROM aspect_orientation_refs WHERE id=?", arrayOf(row.id))

            assertTrue(a.aspectRefs().isEmpty())
            assertDeletionBlocked(a, b, baseline)
            assertEquals(listOf(row), b.aspectRefs())
        }
    }

    private suspend fun WifiTestNode.setupGraph(): String {
        setup()
        orientation()
        val dao = db.orientationDao()
        dao.upsertManagedSubjects(listOf(ManagedSubjectEntity("aspect", "ASPECT", "Area", null, 1L, 1L, null, false, 1L)))
        dao.upsertAspects(listOf(AspectEntity("aspect", null, 0L, false)))
        return dao.requireLiveThemeSubjectId("theme")
    }

    private fun relation(theme: String) = OrientationRelationEntity(
        id = "relation",
        fromOrientationId = theme,
        toOrientationId = "o",
        relationType = OrientationRelationType.PART_OF.name,
        relationOrder = 0L,
        createdAt = 2000L,
        updatedAt = 2000L,
        syncedAt = null,
        isDeleted = false,
        version = 1L,
    )

    private fun aspectRef(theme: String) = AspectOrientationRefEntity(
        id = "aspect-ref",
        aspectId = "aspect",
        orientationId = theme,
        relationType = AspectOrientationRelationType.BELONGS_TO.name,
        isPrimary = true,
        refOrder = 0L,
        createdAt = 2000L,
        updatedAt = 2000L,
        syncedAt = null,
        isDeleted = false,
        version = 1L,
    )

    private suspend fun WifiTestNode.relations() = db.orientationDao().getAllOrientationRelations()

    private suspend fun WifiTestNode.aspectRefs() = db.orientationDao().getAllAspectOrientationRefs()

    private suspend fun assertFullAfter(a: WifiTestNode, b: WifiTestNode, baseline: WifiDeliveryManifest) =
        delivered(a, b).also {
            assertTrue(it.isFullRoomImage)
            assertEquals(baseline.direction, it.direction)
            assertEquals(baseline.throughInclusive, it.fromExclusive)
            assertTrue(it.throughInclusive > baseline.throughInclusive)
        }

    private suspend fun assertDeletionBlocked(a: WifiTestNode, b: WifiTestNode, baseline: WifiDeliveryManifest) {
        assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
        val sender = a.store.sender(baseline.direction)
        assertNull(sender.pending)
        assertEquals(baseline.throughInclusive, sender.acknowledgedThrough)
        assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
    }

    private suspend fun compareGraphWithFullMerge(a: WifiTestNode, b: WifiTestNode) {
        WifiTestNode.open(context, prefix + "reference", true).use { reference ->
            reference.mergeFullFrom(a)
            assertEquals(reference.relations(), b.relations())
            assertEquals(reference.aspectRefs(), b.aspectRefs())
        }
    }
}
