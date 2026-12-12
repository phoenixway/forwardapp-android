package com.romankozak.forwardappmobile.core.sync

import com.google.gson.Gson
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspaceDirectionEntrySnapshot
import com.romankozak.forwardappmobile.data.orientation.mergeByFreshness
import com.romankozak.forwardappmobile.data.orientation.requireLiveSemanticEndpoints
import com.romankozak.forwardappmobile.data.orientation.toBindingContract
import com.romankozak.forwardappmobile.data.workspace.CanonicalWorkspaceDirectionEntrySyncStore
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.shared.core.domain.orientation.validateWorkspaceBindings

/** A target Workspace may appear later in the packet. Keep deferred links in transaction-local SQLite. */
internal class WorkspaceLinkCheckpoint(private val db: AppDatabase) {
    private val sql = db.openHelper.writableDatabase
    private val dao = db.orientationDao()
    private val gson = Gson()
    private var checkBindings = false

    fun begin() {
        check(sql.inTransaction())
        sql.execSQL("CREATE TEMP TABLE incoming_subjects(id TEXT PRIMARY KEY NOT NULL, digest TEXT NOT NULL)")
        sql.execSQL("""CREATE TEMP TABLE incoming_directions(id TEXT PRIMARY KEY NOT NULL, body TEXT NOT NULL,
            source TEXT NOT NULL, target TEXT, outgoing INTEGER NOT NULL, inbound INTEGER NOT NULL)""")
        sql.execSQL("CREATE TEMP TABLE reviewed_directions(id TEXT PRIMARY KEY NOT NULL, body TEXT NOT NULL)")
    }

    /** All references in one frozen packet must describe the same semantic revision. */
    fun claimSubject(id: String, fields: Array<Any?>): Boolean {
        val digest = sha256Hex(gson.toJson(fields).toByteArray())
        sql.query("""SELECT EXISTS(SELECT 1 FROM managed_subject_conversions WHERE subjectId=?1),
            (SELECT digest FROM temp.incoming_subjects WHERE id=?1)""", arrayOf(id)).use { rows ->
            check(rows.moveToFirst())
            requireWorkspaceCoverage(rows.getInt(0) == 0) { "Converted semantic endpoint requires full exchange" }
            if (!rows.isNull(1)) {
                require(rows.getString(1) == digest) { "Inconsistent semantic endpoint within checkpoint" }
                return false
            }
        }
        sql.execSQL("INSERT INTO temp.incoming_subjects VALUES (?,?)", arrayOf(id, digest))
        return true
    }

    /** A target's inbound copy is review evidence. Only the source or an explicit decision can publish it. */
    fun evidence(owner: String, rows: SnapshotBundle) {
        for (entry in rows.workspaceDirectionEntries.orEmpty()) {
            val outgoing = entry.workspaceId == owner
            val inbound = entry.targetWorkspaceId == owner
            val body = gson.toJson(entry)
            sql.execSQL("INSERT OR IGNORE INTO temp.incoming_directions VALUES (?,?,?,?,?,?)",
                arrayOf<Any?>(entry.id, body, entry.workspaceId, entry.targetWorkspaceId, outgoing, inbound))
            sql.compileStatement("""UPDATE temp.incoming_directions SET outgoing=MAX(outgoing,?),
                inbound=MAX(inbound,?) WHERE id=? AND body=?""").use {
                it.bindLong(1, if (outgoing) 1 else 0)
                it.bindLong(2, if (inbound) 1 else 0)
                it.bindString(3, entry.id)
                it.bindString(4, body)
                require(it.executeUpdateDelete() == 1) { "Inconsistent direction evidence" }
            }
        }
    }

    suspend fun stage(plan: SnapshotBundle, reviewed: Boolean) {
        if (reviewed) for (entry in plan.workspaceDirectionEntries.orEmpty()) {
            val body = gson.toJson(entry)
            sql.execSQL("INSERT OR IGNORE INTO temp.reviewed_directions VALUES (?,?)", arrayOf(entry.id, body))
            require(sql.query("SELECT 1 FROM temp.reviewed_directions WHERE id=? AND body=?",
                arrayOf(entry.id, body)).use { it.moveToFirst() }) { "Overlapping Workspace decisions require full exchange" }
        }
        val incoming = plan.workspaceBindings.orEmpty()
        if (incoming.isEmpty()) return
        checkBindings = true
        val existing = incoming.map { it.id }.chunked(900).flatMap { dao.getWorkspaceBindingsByIds(it) }
        val byId = existing.associateBy { it.id }
        for (binding in incoming) {
            val local = byId[binding.id] ?: continue
            require(local.workspaceId == binding.workspaceId && local.subjectId == binding.subjectId &&
                local.bindingType == binding.bindingType && local.createdAt == binding.createdAt) {
                "Workspace binding identity changed"
            }
            if (local.version == binding.version && local.updatedAt == binding.updatedAt) {
                require(local.copy(syncedAt = null) == binding) { "Divergent Workspace binding revision" }
            }
        }
        val winners = mergeByFreshness(existing, incoming, { it.id }, { it.version }, { it.updatedAt }, { it.isDeleted })
        if (winners.isNotEmpty()) dao.upsertWorkspaceBindings(winners)
    }

    suspend fun finish() {
        if (checkBindings) {
            val bindings = dao.getAllWorkspaceBindings()
            require(validateWorkspaceBindings(bindings.map { it.toBindingContract() }).isEmpty()) {
                "Conflicting Workspace bindings"
            }
            for (batch in bindings.chunked(256)) {
                val subjects = dao.getManagedSubjectsByIds(batch.map { it.subjectId }.distinct())
                requireLiveSemanticEndpoints(subjects, emptyList(), emptyList(), batch, emptyList())
            }
        }
        val store = CanonicalWorkspaceDirectionEntrySyncStore(db, db.workspaceDirectionEntryDao(), db.workspaceDao(), dao)
        require(!sql.query("""SELECT 1 FROM temp.incoming_directions WHERE
            (outgoing=0 AND source IN (SELECT id FROM temp.incoming_workspace_owners)) OR
            (inbound=0 AND target IN (SELECT id FROM temp.incoming_workspace_owners)) LIMIT 1""")
            .use { it.moveToFirst() }) { "Missing direction evidence" }
        sql.query("""SELECT body FROM temp.reviewed_directions UNION ALL
            SELECT body FROM temp.incoming_directions WHERE outgoing=1
            AND id NOT IN (SELECT id FROM temp.reviewed_directions)""").use { rows ->
            val batch = mutableListOf<WorkspaceDirectionEntrySnapshot>()
            var chars = 0
            while (rows.moveToNext()) {
                val json = rows.getString(0)
                if (batch.size >= 256 || chars + json.length > WORKSPACE_RECORD_CHARS) {
                    store.mergeIncoming(batch)
                    batch.clear()
                    chars = 0
                }
                batch.add(gson.fromJson(json, WorkspaceDirectionEntrySnapshot::class.java))
                chars += json.length
            }
            store.mergeIncoming(batch)
        }
    }

    fun close() {
        sql.execSQL("DROP TABLE IF EXISTS temp.reviewed_directions")
        sql.execSQL("DROP TABLE IF EXISTS temp.incoming_directions")
        sql.execSQL("DROP TABLE IF EXISTS temp.incoming_subjects")
    }
}
