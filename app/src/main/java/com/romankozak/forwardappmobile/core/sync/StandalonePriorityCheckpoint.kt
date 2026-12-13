package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayFocusItemSnapshot
import com.romankozak.forwardappmobile.database.AppDatabase

internal fun DayFocusItemSnapshot.requireStandalonePriorityEdit(next: DayFocusItemSnapshot) {
    requireWorkspaceCoverage(!isDeleted && next.version > version && copy(
        title = next.title, notes = next.notes, type = next.type, budgetPercent = next.budgetPercent,
        order = next.order, version = next.version, updatedAt = next.updatedAt, isDeleted = next.isDeleted,
    ) == next) { "Unsupported standalone priority revision" }
}

// The quick command has no source. Bind the exact reference history so an
// incomplete sourced creation cannot be accepted as a quick creation.
// requireDayReferences bounds and validates the owner before this read.
internal suspend fun AppDatabase.priorityCreationResult(item: DayFocusItemSnapshot): String {
    requireWorkspaceCoverage(item.recurrence == null && item.version > 0 && (!item.isDeleted || item.version > 1)) {
        "Invalid priority creation"
    }
    val sources = planningReferenceDao().getForOwner("DAY_FOCUS", item.id)
        .map { dayFingerprint(it.copy(syncedAt = null)) }.sorted()
    val themes = dayCreationThemes(item.dayPlanId, item.id)
    requireWorkspaceCoverage(!item.isDeleted || themes.isEmpty()) { "Retired priority retains themes" }
    return dayFingerprint(listOf(dayFingerprint(item), sources, themes))
}

internal class StandalonePriorityAdmission {
    private val expected = mutableMapOf<String, String>()

    fun expect(item: DayFocusItemSnapshot, result: String) {
        require(result.length == 64 && expected.put(item.id, result) == null)
    }

    suspend fun finish(db: AppDatabase) {
        for ((id, result) in expected) {
            val item = requireNotNull(db.dayFocusItemDao().getByIdForCanonicalRecurrenceSync(id))
                .copy(syncedAt = null).toCanonicalDaySnapshot()
            require(result == db.priorityCreationResult(item)) { "Incomplete priority creation" }
        }
    }
}
