package com.romankozak.forwardappmobile.data.recurrence

import com.romankozak.forwardappmobile.database.AppDatabase

// Only the optional checkpoint journal needs the replacement pair. Neither
// installation nor Restore creates a persistent relationship between tasks.
internal fun AppDatabase.recordTaskDetachment(oldId: String, newId: String) {
    val sql = openHelper.writableDatabase
    check(sql.inTransaction())
    val installed = sql.query("PRAGMA table_info(day_checkpoint_changes)").use { rows ->
        generateSequence { if (rows.moveToNext()) rows.getString(1) else null }.any { it == "detachedFrom" }
    }
    if (!installed || oldId.toByteArray().size > 4096) return
    // If the insert has already aged out, the generation fence requires full recovery.
    sql.execSQL("""UPDATE day_checkpoint_changes SET detachedFrom=?
        WHERE family='day_tasks' AND rowId=? AND version IS NULL AND detachedFrom IS NULL""",
        arrayOf(oldId, newId))
}
