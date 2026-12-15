package com.romankozak.forwardappmobile.core.sync

import androidx.room.withTransaction
import com.romankozak.forwardappmobile.database.AppDatabase
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

data class WorkspaceLifecycleConflict(
    val id: String,
    val live: String,
    val deleted: String,
    val name: String,
    val deletedName: String?,
    val localDeleted: Boolean,
    val records: Int,
    val links: Int,
    val placements: Int,
    val example: String?,
    val blocked: Boolean,
    val choice: Boolean? = null,
)

internal class WorkspaceReviewRequired(val conflicts: List<WorkspaceLifecycleConflict>) :
    IllegalStateException("Workspace lifecycle requires user review")

/** Local protocol metadata. Restore clears both tables with the rest of the application data. */
class WorkspaceLifecycleChoices @Inject constructor(private val db: AppDatabase) {
    private val sql get() = db.openHelper.writableDatabase

    private fun exists(table: String) = sql.query(
        "SELECT 1 FROM sqlite_master WHERE type='table' AND name=?", arrayOf(table),
    ).use { it.moveToFirst() }

    internal fun resolutions() = readWorkspaceResolutions(sql)

    internal fun remember(id: String, revision: Long, deleted: Boolean, proof: String) {
        check(sql.inTransaction())
        sql.ensureWorkspaceResolutions()
        // An updated proof is one change, even with recursive SQLite triggers enabled.
        val updated = sql.compileStatement(
            "UPDATE workspace_resolutions SET revision=?,deleted=?,proof=? WHERE id=?",
        ).use { statement ->
            statement.bindLong(1, revision)
            statement.bindLong(2, if (deleted) 1L else 0L)
            statement.bindString(3, proof)
            statement.bindString(4, id)
            statement.executeUpdateDelete()
        }
        if (updated == 0) sql.execSQL("INSERT INTO workspace_resolutions VALUES (?,?,?,?)",
            arrayOf<Any>(id, revision, if (deleted) 1 else 0, proof))
        if (exists("workspace_reviews")) sql.execSQL("DELETE FROM workspace_reviews WHERE id=?", arrayOf(id))
    }

    internal suspend fun queue(conflicts: List<WorkspaceLifecycleConflict>) {
        db.withTransaction {
            sql.execSQL("""CREATE TABLE IF NOT EXISTS workspace_reviews(
                id TEXT NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
                live TEXT NOT NULL, deleted TEXT NOT NULL, name TEXT NOT NULL, deletedName TEXT,
                localDeleted INTEGER NOT NULL, records INTEGER NOT NULL, links INTEGER NOT NULL,
                placements INTEGER NOT NULL, example TEXT, blocked INTEGER NOT NULL, choice INTEGER,
                PRIMARY KEY(id,live,deleted))""")
            for (row in conflicts) {
                sql.execSQL("""DELETE FROM workspace_reviews WHERE id=? AND
                    ((localDeleted=1 AND deleted!=?) OR (localDeleted=0 AND live!=?) OR
                     (live=? AND deleted=? AND (blocked!=? OR localDeleted!=?)))""",
                    arrayOf<Any>(row.id, row.deleted, row.live, row.live, row.deleted, row.blocked, row.localDeleted))
                sql.execSQL("INSERT OR IGNORE INTO workspace_reviews VALUES (?,?,?,?,?,?,?,?,?,?,?,NULL)",
                    arrayOf<Any?>(row.id, row.live, row.deleted, row.name, row.deletedName, row.localDeleted,
                        row.records, row.links, row.placements, row.example, row.blocked))
            }
        }
        changed()
    }

    internal fun pending(): List<WorkspaceLifecycleConflict> {
        if (!exists("workspace_reviews")) return emptyList()
        return sql.query("SELECT * FROM workspace_reviews ORDER BY id,live,deleted").use { rows ->
            buildList {
                while (rows.moveToNext()) add(WorkspaceLifecycleConflict(
                    rows.getString(0), rows.getString(1), rows.getString(2), rows.getString(3), rows.getString(4),
                    rows.getInt(5) != 0, rows.getInt(6), rows.getInt(7), rows.getInt(8), rows.getString(9),
                    rows.getInt(10) != 0, if (rows.isNull(11)) null else rows.getInt(11) != 0,
                ))
            }
        }
    }

    fun observe() = changes.map { db.withTransaction { pending() } }

    suspend fun choose(row: WorkspaceLifecycleConflict, delete: Boolean): Boolean {
        val saved = db.withTransaction {
            if (row !in pending() || (delete && row.blocked)) return@withTransaction false
            sql.execSQL("UPDATE workspace_reviews SET choice=? WHERE id=? AND live=? AND deleted=?",
                arrayOf<Any>(if (delete) 1 else 0, row.id, row.live, row.deleted))
            true
        }
        changed()
        return saved
    }

    internal companion object {
        private val changes = MutableStateFlow(0L)
        fun changed() = changes.update { it + 1 }
    }
}

internal fun readWorkspaceResolutions(sql: androidx.sqlite.db.SupportSQLiteDatabase): Map<String, String> {
    if (!sql.query("SELECT 1 FROM sqlite_master WHERE type='table' AND name='workspace_resolutions'")
            .use { it.moveToFirst() }) return emptyMap()
    return sql.query("""SELECT r.id, r.proof FROM workspace_resolutions r JOIN workspaces w ON w.id=r.id
        WHERE w.version=r.revision AND w.isDeleted=r.deleted AND w.provenance='STANDALONE'""").use { rows ->
        buildMap { while (rows.moveToNext()) put(rows.getString(0), rows.getString(1)) }
    }
}
