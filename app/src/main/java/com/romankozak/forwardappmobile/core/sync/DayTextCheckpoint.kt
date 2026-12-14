package com.romankozak.forwardappmobile.core.sync

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import com.romankozak.forwardappmobile.data.planning.day.DATED_THEME
import com.romankozak.forwardappmobile.data.planning.day.MANUAL_THEME
import com.romankozak.forwardappmobile.data.repository.DAY_PROGRESS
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

internal fun SupportSQLiteDatabase.dayTextByteExpression(family: String) =
    query("PRAGMA table_info($family)").use { fields ->
        buildList {
            while (fields.moveToNext()) if (fields.getString(2) == "TEXT") {
                add("coalesce(length(CAST(`${fields.getString(1)}` AS BLOB)),0)")
            }
        }.joinToString("+")
    }

// Hash canonical transport fields, never device-local sync acknowledgements. The prior
// image is reconstructible only if every change stayed within the captured fields.
private suspend fun AppDatabase.textTarget(family: String, id: String): TextTarget {
    require(family == "day_tasks" || family == "day_focus_items")
    val sql = openHelper.writableDatabase
    check(sql.inTransaction())
    val bytes = sql.dayTextByteExpression(family)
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
            realizedDayFocusItemIds = requireNotNull(value.links).ids, realizesOverride = value.links.overrides)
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

// Include hashes of intermediate revisions so a peer can edit immediately after
// receiving a patch, before the reverse direction has acknowledged that revision.
internal fun AppDatabase.writeDayPredecessors(
    json: JsonWriter, after: Long, family: String, id: String, field: String = "previous", digest: (Cursor) -> String?,
) {
    json.name(field).beginArray()
    openHelper.writableDatabase.query("""SELECT title,notes,version,updatedAt,payload,intent,
        originVersion,description,taskType,priority,estimate,strictness,points,budget,priorEnd,priorDeleted,
        priorOrder,priorScheduled,priorDue,priorStatus,priorLevel,priorRelationOrder,priorCompleted,priorCompletedAt,priorFocusType,priorThemeBudget,priorThemeStatus
        FROM day_checkpoint_changes WHERE sequence>? AND family=? AND rowId=? ORDER BY sequence""",
        arrayOf<Any?>(after, family, id)).use { rows ->
        check(rows.count in 1..256)
        while (rows.moveToNext()) json.value(digest(rows))
    }
    json.endArray()
}

internal fun JsonReader.readDayPredecessors(): Set<String?> {
    val values = mutableSetOf<String?>()
    beginArray()
    while (hasNext()) {
        require(values.size < 256)
        if (peek() == JsonToken.NULL) {
            require(values.isEmpty())
            nextNull()
            values.add(null)
        } else {
            require(peek() == JsonToken.STRING)
            val hash = nextString()
            require(hash.length == 64 && hash.all { it in '0'..'9' || it in 'a'..'f' } && values.add(hash))
        }
    }
    endArray()
    require(values.isNotEmpty())
    return values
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
    sql.requirePairedThemeProjections(after)
    checkEditedDayTotals(after)
    val themeParticipants = sql.changedThemeParticipants(after)
    val detachments = sql.detachedReplacements(after)
    val priorityChanges by lazy(LazyThreadSafetyMode.NONE) {
        val tasks = sql.query("""SELECT DISTINCT rowId FROM day_checkpoint_changes
            WHERE sequence>? AND family='day_tasks'""", args).use { rows ->
            buildList { while (rows.moveToNext()) add(rows.getString(0)) }
        }
        sql.priorityTaskChanges(tasks)
    }
    json.serializeNulls = true
    json.name("dayEdits").beginArray()
    writeInitialDays(after, json, nextRow)
    sql.query("""SELECT c.family,c.rowId,c.version,c.updatedAt,c.payload,grouped.projected,c.detachedFrom,c.carrySource,c.authored
        FROM day_checkpoint_changes c JOIN (
          SELECT MIN(sequence) AS firstSeq, MAX(occurrence) AS projected FROM day_checkpoint_changes
          WHERE sequence>? AND family NOT IN ('day_plans','planning_scopes','day_planning_scope_extensions','$DAY_THEME_PARTICIPATION','$THEME_PROJECTION')
          GROUP BY family,rowId
        ) grouped ON c.sequence=grouped.firstSeq
        ORDER BY CASE c.family WHEN '$MANUAL_THEME' THEN -2 WHEN '$DATED_THEME' THEN -1 WHEN 'canonical_recurring_series' THEN 0 WHEN 'day_focus_items' THEN 1
            WHEN 'day_tasks' THEN 2 WHEN 'planning_commitment_relations' THEN 4 WHEN '$DAY_PROGRESS' THEN 5 ELSE 3 END,c.sequence""", args).use { rows ->
        while (rows.moveToNext()) {
            val family = rows.getString(0)
            val id = rows.getString(1)
            nextRow()
            if (family == MANUAL_THEME) {
                writeManualTheme(id, after, json)
                continue
            }
            if (family == DATED_THEME) {
                writeDatedTheme(id, after, json)
                continue
            }
            if (family == THEME_TEXT) {
                writeThemeText(id, after, json)
                continue
            }
            if (family == THEME_DEFINITIONS) {
                writeThemeDefinition(id, after, json)
                continue
            }
            if (family == DAY_THEMES) {
                writeDayTheme(id, after, json, themeParticipants)
                continue
            }
            if (family == DAY_PROGRESS) {
                writeDayProgress(id, after, json)
                continue
            }
            if (family == COMPOSITION) {
                writeComposition(id, after, json)
                continue
            }
            if (family == TASK_PARTICIPATION) {
                writeParticipation(id, after, json)
                continue
            }
            if (family == DAY_REFERENCES) {
                writeDayReference(id, after, json)
                continue
            }
            if (family == SERIES) {
                writeSeriesChange(id, after, json)
                continue
            }
            if (rows.getInt(5) != 0) {
                writeOccurrence(family, id, after, json, rows.getString(6), detachments[id], rows.getString(7),
                    authored = rows.getInt(8) == 1, inserted = rows.isNull(2), completion = rows.getInt(5) == 2) { priorityChanges[id].orEmpty() }
                continue
            }
            val time = if (rows.isNull(3)) null else rows.getLong(3)
            if (family == ASSIGNMENTS) {
                writeAssignments(after, id, rows.getString(4), if (rows.isNull(2)) null else rows.getLong(2), time, json)
                continue
            }
            val target = textTarget(family, id)
            val value = target.current
            requireWorkspaceCoverage(id.isNotBlank() && value.fits() && value.version > rows.getLong(2) &&
                value.updatedAt != null) { "Unsupported Day text revision" }
            if (value.links != null) checkPriorityLinks(requireNotNull(target.taskPlan), value.links, target.series != null)
            json.beginObject().name("family").value(family).name("id").value(id)
            writeDayPredecessors(json, after, family, id) { prior ->
                val links = if (family == "day_tasks") DayTaskLinks.prior(prior.getString(4), prior.getString(5)) else null
                target.fingerprint(TextRevision(prior.getString(0), prior.getString(1), prior.getLong(2),
                    if (prior.isNull(3)) null else prior.getLong(3), links))
            }
            json.name("result").value(target.fingerprint(value))
                .name("title").value(value.title)
                .name("notes").value(value.notes).name("version").value(value.version)
                .name("updatedAt").value(value.updatedAt).name("priorities").value(value.links?.priorities)
                .name("intent").value(value.links?.intent).name("series").value(target.series).endObject()
        }
    }
    requireWorkspaceCoverage(themeParticipants.isEmpty()) { "Unpaired Day theme participation" }
    json.endArray()
}

internal val dayTextFields = setOf("family", "id", "previous", "result", "title", "notes", "version", "updatedAt", "priorities", "intent", "series")

internal suspend fun AppDatabase.applyDayTextChange(row: Map<String, Any?>): String? {
    require(row.keys == dayTextFields)
    val family = row.required<String>("family")
    val id = row.required<String>("id")
    val previous = row.required<Set<*>>("previous")
    val links = if (family == "day_tasks") {
        DayTaskLinks.read(row.required("priorities"), row["intent"] as String?)
    } else {
        require(row["priorities"] == null && row["intent"] == null)
        null
    }
    val value = TextRevision(row.required("title"), row["notes"] as String?, row.required("version"),
        row.required<Long>("updatedAt"), links)
    require(previous.none { it == null } && id.isNotBlank() && id.toByteArray().size <= 4096)
    require(value.fits() && value.version > 0)
    val target = textTarget(family, id)
    requireWorkspaceCoverage(target.fingerprint(value) == row.required<String>("result")) { "Day context differs" }
    requireWorkspaceCoverage(target.series == row["series"]) { "Task series differs" }
    if (links != null) checkPriorityLinks(requireNotNull(target.taskPlan), links, target.series != null)
    val plan = target.taskPlan.takeIf { target.series != null }
    if (target.current == value) return plan
    requireWorkspaceCoverage(target.current.version < value.version && target.fingerprint(target.current) in previous) {
        "Day text predecessor differs"
    }
    target.replace(value)
    check(textTarget(family, id).current == value) { "Day text write failed" }
    return plan
}
