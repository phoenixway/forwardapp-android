package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.google.gson.JsonParser
import com.romankozak.forwardappmobile.core.data.models.entities.Context
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceEntity
import com.romankozak.forwardappmobile.core.data.models.entities.tactical.TacticalActivitySlot
import com.romankozak.forwardappmobile.shared.core.models.orientation.WorkspaceProvenance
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
class WifiActivitySlotAdmissionRoomTest : WifiDayCheckpointFixture() {
    private val target = Context(
        id = "slot-target", name = "Target", description = null, parentId = null,
        createdAt = 1000L, updatedAt = 1000L, version = 1L,
    )
    private val other = target.copy(id = "slot-other")
    private val slot = TacticalActivitySlot(
        id = "slot", contextId = target.id, slotOrder = 1L, createdAt = 1100L, updatedAt = 1100L, version = 1L,
    )
    private val workspace = WorkspaceEntity(
        id = target.id, nameOverride = "Work", descriptionOverride = null, roleCode = null,
        createdAt = 1000L, updatedAt = 1000L, syncedAt = null, isDeleted = false, version = 1L,
        provenance = WorkspaceProvenance.STANDALONE.name,
    )

    @Test fun sameIdWorkspaceCannotReplaceMissingTargetAndRetryKeepsFrozenSlot() = runBlocking {
        peers { a, b ->
            a.db.contextDao().insert(target)
            b.db.workspaceDao().upsert(listOf(workspace))
            val baseline = delivered(a, b)
            a.db.tacticalActivitySlotDao().insertSlot(slot)
            assertBlocked(a, b, baseline, "Missing activity slot Context")
            assertNull(b.db.contextDao().getContextById(target.id))
            assertEquals(workspace, b.db.workspaceDao().getById(target.id))
            val frozen = requireNotNull(a.store.sender(baseline.direction).pending)
            val later = slot.copy(slotOrder = 5L, version = 2L, updatedAt = 2000L)
            a.db.tacticalActivitySlotDao().updateSlot(later)
            b.db.contextDao().insert(target)
            assertEquals(frozen, delivered(a, b))
            assertEquals(slot, b.slots().single())
            assertEquals(frozen.throughInclusive, delivered(a, b).fromExclusive)
            assertEquals(later, b.slots().single())
        }
    }

    @Test fun reservedTargetFailsBeforeFreezingAndCannotBeSmuggledInAnImage() = runBlocking {
        peers { a, b ->
            val system = target.copy(id = "sys_inbox")
            a.db.contextDao().insert(system)
            b.db.contextDao().insert(system)
            val baseline = delivered(a, b)
            a.db.tacticalActivitySlotDao().insertSlot(slot.copy(contextId = system.id))
            val message = "Invalid or reserved activity slot target"
            assertBlocked(a, b, baseline, message, frozen = false)

            // Bypass sender validation to exercise admission of an untrusted peer image.
            val image = tmp.newFile()
            a.full().write(image)
            val bundle = JsonParser.parseString(image.readText()).asJsonObject.getAsJsonObject("snapshotBundle")
            assertEquals(0, bundle.getAsJsonArray("contexts").size())
            assertEquals(1, bundle.getAsJsonArray("tacticalActivitySlots").size())
            val failure = runCatching {
                b.full().withPreparedMerge(image, {}) { merge -> b.db.withTransaction { merge() } }
            }.exceptionOrNull()
            val trace = requireNotNull(failure).stackTraceToString()
            assertTrue(trace, trace.contains(message))
            assertTrue(b.slots().isEmpty())
        }
    }

    @Test fun linkedContextRetirementAloneIsDetectedUntilTheSlotIsRetired() = runBlocking {
        peers { a, b ->
            a.db.contextDao().insert(target)
            b.db.contextDao().insert(target)
            a.db.tacticalActivitySlotDao().insertSlot(slot)
            val baseline = delivered(a, b)
            a.sql.execSQL("DROP TRIGGER capture_activity_slot_target")
            a.sql.execSQL("DROP TRIGGER capture_day_checkpoint_tactical_activity_slots_UPDATE")
            repeat(2) { a.store.install() }
            a.db.contextDao().update(target.copy(name = "Local title"))
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
            a.db.contextDao().update(target.copy(isDeleted = true))
            assertBlocked(a, b, baseline, "Live activity slot has no live source Context", frozen = false)
            assertEquals(slot, b.slots().single())
            b.db.contextDao().update(target.copy(isDeleted = true))
            a.db.tacticalActivitySlotDao().softDeleteSlotByContextId(target.id, 2000L)
            assertTrue(delivered(a, b).isFullRoomImage)
            assertTrue(b.slots().single().isDeleted)
            assertTrue(requireNotNull(b.db.contextDao().getContextById(target.id)).isDeleted)
            assertEquals(WifiPreferenceRound.Idle, round(a, b))
        }
    }

    @Test fun deletedContextCannotReceiveALiveSlot() = runBlocking {
        peers { a, b ->
            a.db.contextDao().insert(target)
            b.db.contextDao().insert(target.copy(isDeleted = true))
            val baseline = delivered(a, b)
            a.db.tacticalActivitySlotDao().insertSlot(slot)
            assertBlocked(a, b, baseline, "Live activity slot targets a retired Context")
            assertTrue(b.slots().isEmpty())
        }
    }

    @Test fun canonicalOnlyWorkspaceRetiresEvenAnApparentlyLiveContext() = runBlocking {
        peers { a, b ->
            a.db.contextDao().insert(target)
            b.db.contextDao().insert(target)
            b.db.workspaceDao().upsert(listOf(workspace.copy(provenance = WorkspaceProvenance.CANONICAL_ONLY.name)))
            val baseline = delivered(a, b)
            a.db.tacticalActivitySlotDao().insertSlot(slot)
            assertBlocked(a, b, baseline, "Live activity slot targets a retired Context")
        }
    }

    @Test fun tombstoneAlsoRequiresThePhysicalContext() = runBlocking {
        peers { a, b ->
            val baseline = delivered(a, b)
            a.db.contextDao().insert(target.copy(isDeleted = true))
            a.db.tacticalActivitySlotDao().insertSlot(slot.copy(isDeleted = true))
            assertBlocked(a, b, baseline, "Missing activity slot Context")
            assertNull(b.db.contextDao().getContextById(target.id))
        }
    }

    @Test fun competingIdCannotEvictEvenARetiredSlotByItsUniqueTarget() = runBlocking {
        assertConflict(slot.copy(id = "other-id", isDeleted = true), "Conflicting activity slot identity")
    }

    @Test fun sameIdCannotBeReboundToADifferentTarget() = runBlocking {
        assertConflict(slot.copy(contextId = other.id), "Conflicting activity slot identity")
    }

    @Test fun tiedOrderConflictCannotAdvanceReceipt() = runBlocking {
        assertConflict(slot.copy(slotOrder = 7L), "Conflicting activity slot revision")
    }

    @Test fun equalVersionRetirementCannotBeResolvedByTime() = runBlocking {
        assertConflict(slot.copy(isDeleted = true, updatedAt = 3000L), "Conflicting activity slot lifecycle")
    }

    @Test fun rawTargetRekeyIsRemovalEvenIfTheSlotIdIsUnchanged() = runBlocking {
        peers { a, b ->
            a.db.contextDao().insertContexts(listOf(target, other))
            b.db.contextDao().insertContexts(listOf(target, other))
            a.db.tacticalActivitySlotDao().insertSlot(slot)
            val baseline = delivered(a, b)
            a.sql.execSQL("UPDATE tactical_activity_slots SET context_id = ?", arrayOf<Any>(other.id))
            assertEquals(WifiPreferenceRound.DeletionEvidenceRequired, round(a, b))
            assertEquals(baseline.throughInclusive, a.store.sender(baseline.direction).acknowledgedThrough)
            assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
            assertEquals(slot, b.slots().single())
        }
    }

    @Test fun duplicateTargetAcrossBatchesRollsBackPriorWrites() = runBlocking {
        peers { _, b ->
            val targets = List(65) { target.copy(id = "target-$it") }
            val rows = targets.mapIndexed { i, context -> slot.copy(id = "slot-$i", contextId = context.id) }
            b.db.contextDao().insertContexts(targets)
            val before = WorkspaceOwnerJournal(b.sql).window()
            val failure = runCatching {
                b.db.withTransaction {
                    b.db.applyActivitySlotCheckpoint(rows + rows.first().copy(id = "duplicate"))
                }
            }.exceptionOrNull()
            assertEquals("Repeated activity slot identity", failure?.message)
            assertTrue(b.slots().isEmpty())
            assertEquals(before, WorkspaceOwnerJournal(b.sql).window())
        }
    }

    private suspend fun assertConflict(local: TacticalActivitySlot, reason: String) {
        peers { a, b ->
            a.db.contextDao().insertContexts(listOf(target, other))
            b.db.contextDao().insertContexts(listOf(target, other))
            b.db.tacticalActivitySlotDao().insertSlot(local)
            val baseline = delivered(a, b)
            a.db.tacticalActivitySlotDao().insertSlot(slot)
            assertBlocked(a, b, baseline, reason)
            if (local.id != slot.id || local.contextId != slot.contextId) {
                val failure = runCatching { b.mergeFullFrom(a) }.exceptionOrNull()
                assertTrue(requireNotNull(failure).stackTraceToString().contains(reason))
                assertEquals(local, b.slots().single())
            }
        }
    }

    private suspend fun WifiTestNode.slots() = db.tacticalActivitySlotDao().getAllSync().toSet()

    private suspend fun assertBlocked(
        a: WifiTestNode, b: WifiTestNode, baseline: WifiDeliveryManifest, reason: String, frozen: Boolean = true,
    ) {
        val before = WorkspaceOwnerJournal(b.sql).window()
        val old = b.slots()
        val failure = requireNotNull(runCatching { round(a, b) }.exceptionOrNull()).stackTraceToString()
        assertTrue(failure, failure.contains(reason))
        val state = a.store.sender(baseline.direction)
        assertEquals(frozen, state.pending != null)
        assertEquals(baseline.throughInclusive, state.acknowledgedThrough)
        assertEquals(baseline, b.store.receiver(baseline.direction).lastReceipt?.manifest)
        assertEquals(before, WorkspaceOwnerJournal(b.sql).window())
        assertEquals(old, b.slots())
    }
}
