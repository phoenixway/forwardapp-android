package com.romankozak.forwardappmobile.data.planning.day

import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayThemeSnapshot
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.shared.core.domain.planning.PlanningCommitmentId

internal const val DATED_THEME = "dated_theme"

// Only the dated carry command and verified relay can annotate these two
// otherwise unsupported journal entries. Never claim an older raw insert.
internal suspend fun AppDatabase.captureDatedThemes(
    themes: List<DayThemeSnapshot>,
    origins: Map<String, PlanningCommitmentId>,
    memberClockOnly: Boolean = false,
    write: suspend () -> Unit,
) {
    val sql = openHelper.writableDatabase
    check(sql.inTransaction())
    val installed = sql.query("PRAGMA table_info(day_checkpoint_changes)").use { rows ->
        generateSequence { if (rows.moveToNext()) rows.getString(1) else null }.any { it == "themeCandidate" }
    }
    if (!installed || themes.size > 128) return write()
    val before = sql.query("SELECT head FROM capture_generation").use {
        if (it.moveToFirst()) it.getLong(0) else null
    } ?: return write()
    write()
    for (item in themes) {
        val origin = origins[item.id] ?: continue
        if (item.createdAt != 0L || item.version != 1L || item.id.toByteArray().size > 4096) continue
        // A budget edit advances the Day but not its member. The receiver
        // can then advance just the initial member clock on a proven tie.
        val kind = if (memberClockOnly) "'member_clock'" else "themeCandidate"
        sql.execSQL("""UPDATE day_checkpoint_changes SET family=?,rowId=?,carrySource=?,themeCandidate=$kind,
            priorThemeBudget=?,priorOrder=?,updatedAt=?
            WHERE sequence>? AND family IS NULL AND
            ((themeCandidate='day_themes' AND rowId=?) OR
             (themeCandidate='planning_commitments' AND rowId=?))""",
            arrayOf<Any?>(DATED_THEME, item.id, origin.value, item.budgetPercent, item.order, item.updatedAt,
                before, item.id, canonicalDayThemeCommitmentId(item.id).value))
    }
}
