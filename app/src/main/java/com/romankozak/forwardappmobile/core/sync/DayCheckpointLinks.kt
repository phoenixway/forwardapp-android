package com.romankozak.forwardappmobile.core.sync

import androidx.sqlite.db.SupportSQLiteDatabase
import com.google.gson.Gson
import com.romankozak.forwardappmobile.core.data.models.entities.Converters
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayTask
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.TaskRealizesOverride
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toSnapshot
import com.romankozak.forwardappmobile.data.recurrence.reconcileRecurringTaskLinks
import com.romankozak.forwardappmobile.data.planning.day.DATED_THEME
import com.romankozak.forwardappmobile.data.planning.day.MANUAL_THEME
import com.romankozak.forwardappmobile.data.repository.DAY_PROGRESS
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

/** Bind compact occurrence edits to the exact series revision. */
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

// Check aggregate bytes in SQLite before the domain resolver materializes its input.
internal fun SupportSQLiteDatabase.requireBoundedRealization(plan: String) {
    var remaining = 1024L * 1024
    fun account(table: String, filter: String, limit: Int) {
        val bytes = dayTextByteExpression(table)
        query("SELECT count(*),coalesce(sum($bytes),0) FROM $table WHERE $filter", arrayOf(plan)).use {
            it.moveToFirst()
            remaining -= it.getLong(1)
            requireWorkspaceCoverage(it.getInt(0) <= limit && remaining >= 0) { "Large Day dependency closure" }
        }
    }
    val tasks = "dayPlanId=? AND recurrenceSeriesId IS NOT NULL AND isDeleted=0"
    account("day_tasks", tasks, 64)
    account("canonical_recurring_series", "id IN (SELECT recurrenceSeriesId FROM day_tasks WHERE $tasks)", 64)
    account("day_focus_items", "dayPlanId=?", 128)
    account("day_themes", "dayPlanId=?", 64)
    account("theme_definitions", "id IN (SELECT themeId FROM day_themes WHERE dayPlanId=?)", 64)
    account("day_theme_assignment_documents", "dayPlanId=?", 1)
    account("planning_commitments", "scopeId=?", 512)
}

internal class DayEditAdmission(private val db: AppDatabase, links: WorkspaceLinkCheckpoint) {
    val themeText = ThemeTextAdmission(db, links)
    private val seen = mutableSetOf<Pair<String, String>>()
    private var remainingEdits = 256
    private val plans = mutableSetOf<String>()
    private val owners = mutableSetOf<DayReferenceOwner>()
    private val detachments = DetachmentAdmission()
    private val inserts = StandaloneTaskAdmission()
    private val priorities = StandalonePriorityAdmission()
    private val themes = DatedThemeAdmission(db)
    private val retiredThemes = mutableMapOf<String, MutableSet<String>>()
    private val progress = ProgressAdmission(db)
    private val composition = CompositionAdmission(db)

    suspend fun accept(row: Map<String, Any?>) {
        val family = row.required<String>("family")
        val id = row.required<String>("id")
        require(id.isNotBlank() && id.toByteArray().size <= 4096 && remainingEdits > 0 && seen.add(family to id))
        if (family == THEME_DEFINITIONS) {
            // Each command in a batch consumes a slot. Definition edits alone never write a Day.
            remainingEdits -= db.applyThemeDefinition(row, id, remainingEdits)
            return
        }
        remainingEdits--
        when {
            family == "day_plans" -> db.applyInitialDay(row, id)
            family == THEME_TEXT -> themeText.accept(row, id)
            family == MANUAL_THEME -> plans.add(db.applyManualTheme(row, id))
            family == DATED_THEME -> plans.add(themes.accept(row, id))
            family == DAY_THEMES -> {
                val theme = db.applyDayTheme(row, id)
                plans.add(theme.dayPlanId)
                if (theme.isDeleted) retiredThemes.getOrPut(theme.dayPlanId) { mutableSetOf() }.add(id)
            }
            family == DAY_PROGRESS -> { progress.accept(row, id); plans.add(id) }
            family == SERIES -> db.applySeriesChange(row, id, plans)
            family == DAY_REFERENCES -> owners.add(db.applyDayReference(row, id))
            family == COMPOSITION -> composition.accept(row, id)
            family == TASK_PARTICIPATION -> owners.add(db.applyParticipation(row, id))
            family == ASSIGNMENTS -> {
                db.applyAssignments(row, id)
                plans.add(id)
            }
            "image" in row -> {
                plans.add(db.applyOccurrence(row, family, id, detachments, inserts, priorities, progress))
                owners.add(DayReferenceOwner(if (family == "day_focus_items") "DAY_FOCUS" else "DAY_TASK", id))
            }
            else -> db.applyDayTextChange(row)?.let { plans.add(it) }
        }
        requireWorkspaceCoverage(plans.size <= 64) { "Large multi-day closure" }
    }

    // Reuse the canonical resolver after the complete packet. Any inferred write
    // means the packet lacked closure. Roll it all back before requesting full merge.
    suspend fun finish() {
        val sql = db.openHelper.writableDatabase
        val series = seen.filter { it.first == SERIES }.map { it.second }
        if (series.isNotEmpty()) db.requireClosedSeries(series)
        composition.finish()
        for (owner in owners) db.requireDayReferences(owner)
        detachments.finish(db)
        inserts.finish(db)
        priorities.finish(db, seen)
        themes.finish()
        themeText.finish()
        progress.finish()
        val journal = WorkspaceOwnerJournal(sql)
        for (plan in plans) {
            sql.requireBoundedRealization(plan)
            retiredThemes[plan]?.let { db.requireRetiredThemeLinks(plan, it) }
            val before = journal.window()
            db.reconcileRecurringTaskLinks(plan, System.currentTimeMillis())
            requireWorkspaceCoverage(before == journal.window()) { "Incomplete recurring task realization" }
        }
    }
}
