package com.romankozak.forwardappmobile.data.repository

import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DailyMetric
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayPlan
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toSnapshot
import com.romankozak.forwardappmobile.core.sync.dayFingerprint
import com.romankozak.forwardappmobile.database.AppDatabase

internal const val DAY_PROGRESS = "day_progress"

internal fun progressDigest(plan: DayPlan, metric: DailyMetric?) =
    dayFingerprint(listOf(plan.toSnapshot(), metric?.toSnapshot()))

internal fun AppDatabase.beginProgressCapture(): Long? {
    val sql = openHelper.writableDatabase
    val active = sql.query("PRAGMA table_info(day_checkpoint_changes)").use { rows ->
        generateSequence { if (rows.moveToNext()) rows.getString(1) else null }.any { it == "priorCompleted" }
    }
    if (!active) return null
    return sql.query("SELECT head FROM capture_generation").use { if (it.moveToFirst()) it.getLong(0) else null }
}

// A standalone write to either table remains a full-image barrier. Only
// this atomic pair can substitute a single verified progress revision.
internal fun AppDatabase.finishProgressCapture(before: Long, plan: DayPlan, prior: DailyMetric?) {
    val sql = openHelper.writableDatabase
    if (plan.id.toByteArray().size > 4096) return
    sql.execSQL("""UPDATE day_checkpoint_changes SET family=?, rowId=?, payload=?
        WHERE sequence>? AND family IS NULL AND (SELECT head FROM capture_generation)=?
        AND (SELECT count(*) FROM day_checkpoint_changes WHERE sequence>? AND family IS NULL)=2""",
        arrayOf<Any?>(DAY_PROGRESS, plan.id, progressDigest(plan, prior), before, before + 2, before))
}
