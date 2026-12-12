package com.romankozak.forwardappmobile.core.sync

import com.google.gson.Gson
import com.google.gson.stream.JsonWriter
import com.romankozak.forwardappmobile.database.AppDatabase

private val gson = Gson()

private data class TextRevision(val title: String, val notes: String?, val version: Long, val updatedAt: Long?) {
    fun fits() = title.toByteArray().size + notes.orEmpty().toByteArray().size <= DAY_TEXT_BYTES
}

private class TextTarget(
    val current: TextRevision,
    val fingerprint: (TextRevision) -> String,
    val replace: suspend (TextRevision) -> Unit,
)

// Hash canonical transport fields, never device-local sync acknowledgements. The prior
// image can be reconstructed only when *every* change since the cursor was text-only.
private fun fingerprint(snapshot: Any) = sha256Hex(gson.toJson(snapshot).toByteArray())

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
    val eligible = sql.query("""SELECT 1 FROM $family r WHERE r.id=? AND r.isDeleted=0
        AND r.recurrenceSeriesId IS NULL AND r.recurrenceOccurrenceDayKey IS NULL
        AND r.recurrenceSourceSeriesVersion IS NULL AND ($bytes)<=131072
        AND EXISTS(SELECT 1 FROM day_plans p WHERE p.id=r.dayPlanId AND p.isDeleted=0)""",
        arrayOf(id)).use { it.moveToFirst() }
    requireWorkspaceCoverage(eligible) { "Day text requires a live bounded one-off row and plan" }
    if (family == "day_tasks") {
        val task = requireNotNull(dayTaskDao().getTaskById(id))
        fun edit(value: TextRevision) = task.copy(title = value.title, notes = value.notes,
            version = value.version, updatedAt = value.updatedAt, syncedAt = null)
        return TextTarget(TextRevision(task.title, task.notes, task.version, task.updatedAt),
            { fingerprint(edit(it).toCanonicalDaySnapshot()) }, { dayTaskDao().updateRaw(edit(it)) })
    }
    val focus = requireNotNull(dayFocusItemDao().getByIdForCanonicalRecurrenceSync(id))
    requireWorkspaceCoverage(!focus.isEveryday && focus.recurringKey == null) { "Legacy priority series" }
    fun edit(value: TextRevision) = focus.copy(title = value.title, notes = value.notes,
        version = value.version, updatedAt = value.updatedAt, syncedAt = null)
    return TextTarget(TextRevision(focus.title, focus.notes, focus.version, focus.updatedAt),
        { fingerprint(edit(it).toCanonicalDaySnapshot()) }, { dayFocusItemDao().update(edit(it)) })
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
    json.name("dayText").beginArray()
    sql.query("""SELECT family,rowId,title,notes,version,updatedAt FROM day_checkpoint_changes
        WHERE sequence IN (SELECT MIN(sequence) FROM day_checkpoint_changes WHERE sequence>?
            GROUP BY family,rowId) ORDER BY sequence""", args).use { rows ->
        while (rows.moveToNext()) {
            val family = rows.getString(0)
            val id = rows.getString(1)
            val prior = TextRevision(rows.getString(2), rows.getString(3), rows.getLong(4),
                if (rows.isNull(5)) null else rows.getLong(5))
            val target = textTarget(family, id)
            val value = target.current
            requireWorkspaceCoverage(id.isNotBlank() && value.fits() && value.version > prior.version &&
                value.updatedAt != null) { "Unsupported Day text revision" }
            nextRow()
            json.beginObject().name("family").value(family).name("id").value(id)
                .name("previous").value(target.fingerprint(prior)).name("result").value(target.fingerprint(value))
                .name("title").value(value.title)
                .name("notes").value(value.notes).name("version").value(value.version)
                .name("updatedAt").value(value.updatedAt).endObject()
        }
    }
    json.endArray()
}

internal val dayTextFields = setOf("family", "id", "previous", "result", "title", "notes", "version", "updatedAt")

internal suspend fun AppDatabase.applyDayTextChange(row: Map<String, Any?>, seen: MutableSet<Pair<String, String>>) {
    require(row.keys == dayTextFields)
    val family = row.required<String>("family")
    val id = row.required<String>("id")
    val previous = row.required<String>("previous")
    val value = TextRevision(row.required("title"), row["notes"] as String?, row.required("version"), row.required<Long>("updatedAt"))
    require(previous.matches(Regex("[0-9a-f]{64}")) && id.isNotBlank() && id.toByteArray().size <= 4096)
    require(value.fits() && value.version > 0 && seen.size < 256 && seen.add(family to id))
    val target = textTarget(family, id)
    requireWorkspaceCoverage(target.fingerprint(value) == row.required<String>("result")) { "Day context differs" }
    if (target.current == value) return
    requireWorkspaceCoverage(target.current.version < value.version && target.fingerprint(target.current) == previous) {
        "Day text predecessor differs"
    }
    target.replace(value)
    check(textTarget(family, id).current == value) { "Day text write failed" }
}
