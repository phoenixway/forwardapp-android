package com.romankozak.forwardappmobile.core.sync

import com.google.gson.Gson
import com.romankozak.forwardappmobile.core.data.models.entities.Converters
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayTask
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.TaskRealizesOverride
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toSnapshot
import com.romankozak.forwardappmobile.data.recurrence.reconcileRecurringTaskLinks
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.shared.core.models.recurrence.RecurringSeriesKind

private val gson = Gson()
private val converters = Converters()

internal fun dayFingerprint(snapshot: Any) = sha256Hex(gson.toJson(snapshot).toByteArray())

internal data class DayTaskLinks(val ids: List<String>, val overrides: TaskRealizesOverride?) {
    val priorities: String get() = gson.toJson(ids)
    val intent: String? get() = overrides?.let { gson.toJson(it) }
    fun fits() = priorities.toByteArray().size + intent.orEmpty().toByteArray().size <= DAY_TEXT_BYTES

    companion object {
        fun prior(ids: String, intent: String?) =
            DayTaskLinks(requireNotNull(converters.fromString(ids)), intent?.let { gson.fromJson(it, TaskRealizesOverride::class.java) })

        fun read(ids: String, intent: String?): DayTaskLinks {
            require(ids.toByteArray().size + intent.orEmpty().toByteArray().size <= DAY_TEXT_BYTES)
            val decoded = DayTaskLinks(gson.fromJson(ids, Array<String>::class.java).toList(),
                intent?.let { gson.fromJson(it, TaskRealizesOverride::class.java) })
            require(decoded.priorities == ids && decoded.intent == intent)
            require(converters.fromString(converters.fromList(decoded.ids)) == decoded.ids)
            return decoded
        }
    }
}

/** The series itself is transported only by full merge. Bind occurrence edits to its actual revision. */
internal suspend fun AppDatabase.seriesProof(task: DayTask): String? {
    val seriesId = task.recurrenceSeriesId
    if (seriesId == null) {
        requireWorkspaceCoverage(task.recurrenceOccurrenceDayKey == null && task.recurrenceSourceSeriesVersion == null &&
            task.realizesOverride == null) { "Incomplete task occurrence" }
        return null
    }
    val series = canonicalRecurringSeriesDao().getById(seriesId)
    val day = task.recurrenceOccurrenceDayKey
    requireWorkspaceCoverage(series != null && !series.isDeleted && series.kind == RecurringSeriesKind.TASK.name &&
        series.templateJson.length <= 65536 && day != null && task.recurrenceSourceSeriesVersion != null &&
        dayPlanningScopeExtensionDao().get(task.dayPlanId)?.localDate == day) { "Task series needs full merge" }
    return dayFingerprint(requireNotNull(series).copy(syncedAt = null).toSnapshot())
}

internal fun AppDatabase.checkPriorityLinks(plan: String, links: DayTaskLinks, recurring: Boolean) {
    requireWorkspaceCoverage(links.fits() && links.ids.size <= 128) { "Large priority membership" }
    require(links.ids.distinct().size == links.ids.size && links.ids.all { it.isNotBlank() })
    require(recurring || links.overrides == null)
    if (links.ids.isEmpty()) return
    val placeholders = links.ids.joinToString { "?" }
    val count = openHelper.writableDatabase.query("""SELECT count(*) FROM day_focus_items
        WHERE dayPlanId=? AND isDeleted=0 AND id IN ($placeholders)""", (listOf(plan) + links.ids).toTypedArray())
        .use { it.moveToFirst(); it.getInt(0) }
    requireWorkspaceCoverage(count == links.ids.size) { "Unresolved same-day priority" }
}

internal class DayEditAdmission(private val db: AppDatabase) {
    private val seen = mutableSetOf<Pair<String, String>>()
    private val plans = mutableSetOf<String>()

    suspend fun accept(row: Map<String, Any?>) {
        val family = row.required<String>("family")
        val id = row.required<String>("id")
        require(id.isNotBlank() && id.toByteArray().size <= 4096 && seen.size < 256 && seen.add(family to id))
        if (family == ASSIGNMENTS) {
            db.applyAssignments(row, id)
            plans.add(id)
        } else db.applyDayTextChange(row)?.let { plans.add(it) }
    }

    // Reuse the canonical resolver after the complete packet. Any inferred write
    // means the packet lacked closure. Roll it all back before requesting full merge.
    suspend fun finish() {
        val sql = db.openHelper.writableDatabase
        val journal = WorkspaceOwnerJournal(sql)
        for (plan in plans) {
            val bounded = sql.query("""SELECT
                (SELECT count(*) FROM day_tasks WHERE dayPlanId=?1 AND recurrenceSeriesId IS NOT NULL AND isDeleted=0),
                (SELECT count(*) FROM day_themes WHERE dayPlanId=?1),
                (SELECT count(*) FROM day_focus_items WHERE dayPlanId=?1)""", arrayOf(plan)).use {
                it.moveToFirst()
                it.getInt(0) <= 64 && it.getInt(1) <= 64 && it.getInt(2) <= 128
            }
            requireWorkspaceCoverage(bounded) { "Large Day dependency closure" }
            val before = journal.window()
            db.reconcileRecurringTaskLinks(plan, System.currentTimeMillis())
            requireWorkspaceCoverage(before == journal.window()) { "Incomplete recurring task realization" }
        }
    }
}
