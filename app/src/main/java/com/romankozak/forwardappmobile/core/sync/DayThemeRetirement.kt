package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalSnapshot
import com.romankozak.forwardappmobile.data.planning.day.canonicalDayThemeCommitmentId
import com.romankozak.forwardappmobile.database.AppDatabase

// Check the merged result, including receiver-only links. Never synthesize a
// document replacement or a relation revision while acknowledging a removal.
internal suspend fun AppDatabase.requireRetiredThemeLinks(plan: String, retired: Set<String>) {
    val document = canonicalDayThemeDao().getAssignmentDocumentByDayPlanId(plan)
    if (document != null && !document.isDeleted) {
        require(document.toCanonicalSnapshot().assignments.none { assignment ->
            assignment.dayThemeIds.any { it in retired }
        }) { "Retired Day theme still has assignments" }
    }
    val ids = retired.map { canonicalDayThemeCommitmentId(it).value }
    val keys = ids.joinToString { "?" }
    val linked = openHelper.writableDatabase.query("""SELECT 1 FROM planning_commitment_relations
        WHERE isDeleted=0 AND (sourceCommitmentId IN ($keys) OR targetCommitmentId IN ($keys)) LIMIT 1""",
        (ids + ids).toTypedArray()).use { it.moveToFirst() }
    require(!linked) { "Retired Day theme still has composition links" }
}

// Full merge chooses daily, Planning and document revisions independently.
// Check both directions of the deletion flag for matched pairs. Historical
// daily tombstones without a commitment can predate the Planning cutover.
internal suspend fun AppDatabase.requireRetiredThemeMetadata() {
    val sql = openHelper.writableDatabase
    check(sql.inTransaction())
    sql.query("""SELECT id,dayPlanId,isDeleted FROM day_themes WHERE isDeleted=1
        OR dayPlanId IN (SELECT scopeId FROM planning_commitments WHERE role='DAY.THEME' AND isDeleted=1)
        ORDER BY dayPlanId,id""").use { rows ->
        while (rows.moveToNext()) {
            val expected = mutableMapOf<String, Boolean>()
            val retired = mutableMapOf<String, MutableSet<String>>()
            do {
                val id = rows.getString(0)
                val deleted = rows.getInt(2) != 0
                expected[canonicalDayThemeCommitmentId(id).value] = deleted
                if (deleted) retired.getOrPut(rows.getString(1)) { mutableSetOf() }.add(id)
            } while (expected.size < 64 && rows.moveToNext())
            val keys = expected.keys.joinToString { "?" }
            sql.query("SELECT id,isDeleted,status FROM planning_commitments WHERE id IN ($keys)",
                expected.keys.toTypedArray()).use { members ->
                while (members.moveToNext()) {
                    val deleted = members.getInt(1) != 0
                    require(deleted == expected.getValue(members.getString(0)) &&
                        (!deleted || members.getString(2) == "DROPPED")) {
                        "Inconsistent Day theme retirement"
                    }
                }
            }
            for ((plan, ids) in retired) requireRetiredThemeLinks(plan, ids)
        }
    }
}
