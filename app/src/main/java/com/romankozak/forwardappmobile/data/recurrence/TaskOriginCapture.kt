package com.romankozak.forwardappmobile.data.recurrence

import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayFocusItem
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayTask
import com.romankozak.forwardappmobile.database.AppDatabase

// Only the optional checkpoint journal needs the replacement pair. Neither
// installation nor Restore creates a persistent relationship between tasks.
internal fun AppDatabase.recordTaskDetachment(oldId: String, newId: String) =
    recordTaskOrigin("detachedFrom", oldId, newId)

internal fun AppDatabase.recordTaskCarry(oldId: String, newId: String) =
    recordTaskOrigin("carrySource", oldId, newId)

private fun AppDatabase.recordTaskOrigin(column: String, oldId: String, newId: String) {
    val sql = openHelper.writableDatabase
    check(sql.inTransaction())
    val installed = sql.query("PRAGMA table_info(day_checkpoint_changes)").use { rows ->
        generateSequence { if (rows.moveToNext()) rows.getString(1) else null }.any { it == column }
    }
    if (!installed || oldId.toByteArray().size > 4096) return
    // If the insert has already aged out, the generation fence requires full recovery.
    sql.execSQL("""UPDATE day_checkpoint_changes SET $column=?
        WHERE family='day_tasks' AND rowId=? AND version IS NULL AND $column IS NULL
        AND sequence=(SELECT MAX(sequence) FROM day_checkpoint_changes WHERE family='day_tasks' AND rowId=?)""",
        arrayOf(oldId, newId, newId))
}

// The Day command reorders tasks before returning. Mark only an INSERT
// inside this callback, never a previous insert followed by an upsert.
internal suspend fun AppDatabase.captureTaskCreation(write: suspend () -> DayTask): DayTask =
    captureDayCreation("day_tasks", write) { row -> row.id.takeIf { row.recurrenceSeriesId == null } }

internal suspend fun AppDatabase.capturePriorityCreation(write: suspend () -> DayFocusItem): DayFocusItem =
    captureDayCreation("day_focus_items", write) { row -> row.id.takeIf { row.recurrenceSeriesId == null } }

private suspend fun <T> AppDatabase.captureDayCreation(
    family: String, write: suspend () -> T, standaloneId: (T) -> String?,
): T {
    val sql = openHelper.writableDatabase
    check(sql.inTransaction())
    val installed = sql.query("PRAGMA table_info(day_checkpoint_changes)").use { rows ->
        generateSequence { if (rows.moveToNext()) rows.getString(1) else null }.any { it == "authored" }
    }
    if (!installed) return write()
    val before = sql.query("SELECT head FROM capture_generation").use {
        if (it.moveToFirst()) it.getLong(0) else null
    } ?: return write()
    val item = write()
    standaloneId(item)?.let { id ->
        sql.execSQL("""UPDATE day_checkpoint_changes SET authored=1
            WHERE sequence>? AND family=? AND rowId=? AND version IS NULL
            AND detachedFrom IS NULL AND carrySource IS NULL""", arrayOf<Any?>(before, family, id))
    }
    return item
}
