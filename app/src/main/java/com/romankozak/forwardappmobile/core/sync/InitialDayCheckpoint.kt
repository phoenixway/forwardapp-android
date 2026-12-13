package com.romankozak.forwardappmobile.core.sync

import com.google.gson.stream.JsonWriter
import com.romankozak.forwardappmobile.data.planning.day.*
import com.romankozak.forwardappmobile.data.planning.toPlanningScopeEntity
import com.romankozak.forwardappmobile.data.recurrence.verifiedRecurrenceDay
import com.romankozak.forwardappmobile.database.AppDatabase
import java.time.LocalDate
import java.time.ZoneId

internal val initialDayTables = setOf("day_plans", "planning_scopes", "day_planning_scope_extensions")
internal val initialDayFields = setOf("family", "id", "date", "zone", "createdAt", "title")

private suspend fun AppDatabase.requireInitialDay(id: String): InitialDayRows {
    val key = verifiedRecurrenceDay(id) ?: throw WorkspaceFullRequired("Day has no calendar identity")
    val plan = dayPlanDao().getPlanById(id) ?: throw WorkspaceFullRequired("Missing Day plan")
    val rows = key.initialRows(plan.name, plan.createdAt)
    requireWorkspaceCoverage(plan.copy(syncedAt = null) == rows.plan &&
        planningDao().getScope(id)?.copy(syncedAt = null) == rows.scope.toPlanningScopeEntity() &&
        dayPlanningScopeExtensionDao().get(id)?.copy(syncedAt = null) == rows.extension.toEntity() &&
        plan.name.orEmpty().toByteArray().size <= DAY_TEXT_BYTES) { "Day is no longer initial" }
    return rows
}

internal suspend fun AppDatabase.writeInitialDays(after: Long, json: JsonWriter, nextRow: () -> Unit) {
    val sql = openHelper.writableDatabase
    sql.query("""SELECT rowId,count(DISTINCT family) FROM day_checkpoint_changes WHERE sequence>?
        AND family IN ('day_plans','planning_scopes','day_planning_scope_extensions')
        GROUP BY rowId ORDER BY rowId""", arrayOf(after)).use { days ->
        while (days.moveToNext()) {
            requireWorkspaceCoverage(days.getInt(1) == initialDayTables.size) { "Partial Day creation" }
            val id = days.getString(0)
            val rows = requireInitialDay(id)
            nextRow()
            json.beginObject().name("family").value("day_plans").name("id").value(id)
                .name("date").value(rows.extension.localDate).name("zone").value(rows.extension.timeZoneId)
                .name("createdAt").value(rows.plan.createdAt).name("title").value(rows.plan.name).endObject()
        }
    }
}

internal suspend fun AppDatabase.applyInitialDay(row: Map<String, Any?>, id: String) {
    require(row.keys == initialDayFields)
    val key = PersonalPlanningDay(LocalDate.parse(row.required<String>("date")), ZoneId.of(row.required<String>("zone")))
    val name = row["title"] as String?
    require(key.scopeId == id && name.orEmpty().toByteArray().size <= DAY_TEXT_BYTES)
    if (dayPlanDao().getPlanById(id) != null) {
        requireWorkspaceCoverage(requireInitialDay(id).plan.name == name) { "Different initial Day title" }
        return
    }
    requireWorkspaceCoverage(planningDao().getScope(id) == null && dayPlanningScopeExtensionDao().get(id) == null &&
        dayPlanDao().getActivePersonalDayPlans(key.start, id).isEmpty()) { "Ambiguous Day identity" }
    val (plan, scope, extension) = key.initialRows(name, row.required("createdAt"))
    insertInitialDay(plan, scope, extension)
}
