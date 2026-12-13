package com.romankozak.forwardappmobile.core.sync

import androidx.sqlite.db.SupportSQLiteDatabase
import com.romankozak.forwardappmobile.core.data.models.entities.Converters
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayFocusItemSnapshot
import com.romankozak.forwardappmobile.database.AppDatabase

internal fun DayFocusItemSnapshot.requireStandalonePriorityEdit(next: DayFocusItemSnapshot) {
    requireWorkspaceCoverage(!isDeleted && next.version > version && copy(
        title = next.title, notes = next.notes, type = next.type, budgetPercent = next.budgetPercent,
        order = next.order, version = next.version, updatedAt = next.updatedAt, isDeleted = next.isDeleted,
    ) == next) { "Unsupported standalone priority revision" }
}

// Bind only live task memberships in this packet. A receiver may also
// have independent task edits. Never scan all tasks for a Day or treat
// the inverse lookup as a second owner of priority membership.
internal fun SupportSQLiteDatabase.priorityTaskChanges(taskIds: List<String>): Map<String, List<String>> {
    if (taskIds.isEmpty()) return emptyMap()
    requireWorkspaceCoverage(taskIds.size <= 256) { "Large task change set" }
    val converters = Converters()
    val changes = mutableMapOf<String, MutableList<String>>()
    val keys = taskIds.joinToString { "?" }
    query("""SELECT id, CASE WHEN length(CAST(realizedDayFocusItemIds AS BLOB)) <= $DAY_TEXT_BYTES
        THEN realizedDayFocusItemIds END FROM day_tasks WHERE isDeleted=0 AND id IN ($keys) ORDER BY id""",
        taskIds.toTypedArray()).use { rows ->
        while (rows.moveToNext()) {
            requireWorkspaceCoverage(!rows.isNull(1)) { "Large priority membership" }
            val ids = requireNotNull(converters.fromString(rows.getString(1)))
            requireWorkspaceCoverage(ids.size <= 128) { "Large priority membership" }
            val taskDigest = dayFingerprint(rows.getString(0))
            for (id in ids) changes.getOrPut(id) { mutableListOf() }.add(taskDigest)
        }
    }
    return changes
}

// The quick command has no source. Bind the exact reference history so an
// incomplete sourced creation cannot be accepted as a quick creation.
// requireDayReferences bounds and validates the owner before this read.
internal suspend fun AppDatabase.priorityCreationResult(item: DayFocusItemSnapshot, tasks: List<String>): String {
    requireWorkspaceCoverage(item.recurrence == null && item.version > 0 && (!item.isDeleted || item.version > 1)) {
        "Invalid priority creation"
    }
    val sources = planningReferenceDao().getForOwner("DAY_FOCUS", item.id)
        .map { dayFingerprint(it.copy(syncedAt = null)) }.sorted()
    val themes = dayCreationThemes(item.dayPlanId, item.id)
    requireWorkspaceCoverage(!item.isDeleted || themes.isEmpty()) { "Retired priority retains themes" }
    return dayFingerprint(listOf(dayFingerprint(item), sources, themes, tasks))
}

internal class StandalonePriorityAdmission {
    private val expected = mutableMapOf<String, String>()

    fun expect(item: DayFocusItemSnapshot, result: String) {
        require(result.length == 64 && expected.put(item.id, result) == null)
    }

    suspend fun finish(db: AppDatabase, seen: Set<Pair<String, String>>) {
        if (expected.isEmpty()) return
        val changes = db.openHelper.writableDatabase.priorityTaskChanges(
            seen.filter { it.first == "day_tasks" }.map { it.second })
        for ((id, result) in expected) {
            val item = requireNotNull(db.dayFocusItemDao().getByIdForCanonicalRecurrenceSync(id))
                .copy(syncedAt = null).toCanonicalDaySnapshot()
            require(result == db.priorityCreationResult(item, changes[id].orEmpty())) { "Incomplete priority creation" }
        }
    }
}
