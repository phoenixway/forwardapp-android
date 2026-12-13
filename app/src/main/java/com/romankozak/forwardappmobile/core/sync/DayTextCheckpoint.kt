package com.romankozak.forwardappmobile.core.sync

import com.google.gson.stream.JsonWriter
import com.romankozak.forwardappmobile.database.AppDatabase

private data class TextRevision(val title: String, val notes: String?, val version: Long, val updatedAt: Long?, val links: DayTaskLinks? = null) {
    fun fits() = title.toByteArray().size + notes.orEmpty().toByteArray().size <= DAY_TEXT_BYTES
}

private class TextTarget(
    val current: TextRevision,
    val taskPlan: String?,
    val series: String?,
    val fingerprint: (TextRevision) -> String,
    val replace: suspend (TextRevision) -> Unit,
)

// Hash canonical transport fields, never device-local sync acknowledgements. The prior
// image is reconstructible only if every change stayed within the captured fields.

private suspend fun AppDatabase.textTarget(family: String, id: String): TextTarget {
    require(family == "day_tasks" || family == "day_focus_items")
    val sql = openHelper.writableDatabase
    check(sql.inTransaction())
    val bytes = sql.query("PRAGMA table_info($family)").use { fields ->
        buildList {
            while (fields.moveToNext()) if (fields.getString(2) == "TEXT") {
                add("coalesce(length(CAST(`${fields.getString(1)}` AS BLOB)),0)")
            }
        }.joinToString("+")
    }
    val occurrence = if (family == "day_tasks") "" else
        "AND r.recurrenceSeriesId IS NULL AND r.recurrenceOccurrenceDayKey IS NULL AND r.recurrenceSourceSeriesVersion IS NULL"
    val eligible = sql.query("""SELECT 1 FROM $family r WHERE r.id=? AND r.isDeleted=0
        $occurrence AND ($bytes)<=131072
        AND EXISTS(SELECT 1 FROM day_plans p WHERE p.id=r.dayPlanId AND p.isDeleted=0)""",
        arrayOf(id)).use { it.moveToFirst() }
    requireWorkspaceCoverage(eligible) { "Day edit requires a live bounded row and plan" }
    if (family == "day_tasks") {
        val task = requireNotNull(dayTaskDao().getTaskById(id))
        val links = DayTaskLinks(task.realizedDayFocusItemIds, task.realizesOverride)
        fun edit(value: TextRevision) = task.copy(title = value.title, notes = value.notes,
            version = value.version, updatedAt = value.updatedAt, syncedAt = null,
            realizedDayFocusItemIds = requireNotNull(value.links).ids, realizesOverride = requireNotNull(value.links).overrides)
        return TextTarget(TextRevision(task.title, task.notes, task.version, task.updatedAt, links),
            task.dayPlanId, seriesProof(task),
            { dayFingerprint(edit(it).toCanonicalDaySnapshot()) }, { dayTaskDao().updateRaw(edit(it)) })
    }
    val focus = requireNotNull(dayFocusItemDao().getByIdForCanonicalRecurrenceSync(id))
    requireWorkspaceCoverage(!focus.isEveryday && focus.recurringKey == null) { "Legacy priority series" }
    fun edit(value: TextRevision) = focus.copy(title = value.title, notes = value.notes,
        version = value.version, updatedAt = value.updatedAt, syncedAt = null)
    return TextTarget(TextRevision(focus.title, focus.notes, focus.version, focus.updatedAt), null, null,
        { dayFingerprint(edit(it).toCanonicalDaySnapshot()) }, { dayFocusItemDao().update(edit(it)) })
}

internal suspend fun AppDatabase.writeDayTextChanges(
    after: Long, json: JsonWriter, nextRow: () -> Unit,
) {
    val sql = openHelper.writableDatabase
    check(sql.inTransaction())
    val args = arrayOf<Any?>(after)
    requireWorkspaceCoverage(!sql.query(
        "SELECT 1 FROM day_checkpoint_changes WHERE sequence>? AND family IS NULL LIMIT 1", args,
    ).use { it.moveToFirst() }) { "Day or Planning change requires a full Room image" }
    json.serializeNulls = true
    json.name("dayEdits").beginArray()
    sql.query("""SELECT family,rowId,title,notes,version,updatedAt,payload,intent FROM day_checkpoint_changes
        WHERE sequence IN (SELECT MIN(sequence) FROM day_checkpoint_changes WHERE sequence>?
            GROUP BY family,rowId) ORDER BY sequence""", args).use { rows ->
        while (rows.moveToNext()) {
            val family = rows.getString(0)
            val id = rows.getString(1)
            nextRow()
            val time = if (rows.isNull(5)) null else rows.getLong(5)
            if (family == ASSIGNMENTS) {
                writeAssignments(id, rows.getString(6), if (rows.isNull(4)) null else rows.getLong(4), time, json)
                continue
            }
            val links = if (family == "day_tasks") DayTaskLinks.prior(rows.getString(6), rows.getString(7)) else null
            val prior = TextRevision(rows.getString(2), rows.getString(3), rows.getLong(4), time, links)
            val target = textTarget(family, id)
            val value = target.current
            requireWorkspaceCoverage(id.isNotBlank() && value.fits() && value.version > prior.version &&
                value.updatedAt != null) { "Unsupported Day text revision" }
            if (value.links != null) checkPriorityLinks(requireNotNull(target.taskPlan), value.links, target.series != null)
            json.beginObject().name("family").value(family).name("id").value(id)
                .name("previous").value(target.fingerprint(prior)).name("result").value(target.fingerprint(value))
                .name("title").value(value.title)
                .name("notes").value(value.notes).name("version").value(value.version)
                .name("updatedAt").value(value.updatedAt).name("priorities").value(value.links?.priorities)
                .name("intent").value(value.links?.intent).name("series").value(target.series).endObject()
        }
    }
    json.endArray()
}

internal val dayTextFields = setOf("family", "id", "previous", "result", "title", "notes", "version", "updatedAt", "priorities", "intent", "series")

internal suspend fun AppDatabase.applyDayTextChange(row: Map<String, Any?>): String? {
    require(row.keys == dayTextFields)
    val family = row.required<String>("family")
    val id = row.required<String>("id")
    val previous = row.required<String>("previous")
    val links = if (family == "day_tasks") DayTaskLinks.read(row.required("priorities"), row["intent"] as String?)
        else null.also { require(row["priorities"] == null && row["intent"] == null) }
    val value = TextRevision(row.required("title"), row["notes"] as String?, row.required("version"),
        row.required<Long>("updatedAt"), links)
    require(previous.matches(Regex("[0-9a-f]{64}")) && id.isNotBlank() && id.toByteArray().size <= 4096)
    require(value.fits() && value.version > 0)
    val target = textTarget(family, id)
    requireWorkspaceCoverage(target.fingerprint(value) == row.required<String>("result")) { "Day context differs" }
    requireWorkspaceCoverage(target.series == row["series"]) { "Task series differs" }
    if (links != null) checkPriorityLinks(requireNotNull(target.taskPlan), links, target.series != null)
    val plan = target.taskPlan.takeIf { target.series != null }
    if (target.current == value) return plan
    requireWorkspaceCoverage(target.current.version < value.version && target.fingerprint(target.current) == previous) {
        "Day text predecessor differs"
    }
    target.replace(value)
    check(textTarget(family, id).current == value) { "Day text write failed" }
    return plan
}
