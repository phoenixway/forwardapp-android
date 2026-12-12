package com.romankozak.forwardappmobile.core.sync

import androidx.sqlite.db.SupportSQLiteDatabase
import com.romankozak.forwardappmobile.sync.WifiDeliveryManifest

internal const val RECOVERABLE_WORKSPACE_COVERAGE = 8
internal const val FULL_ROOM_PREFIX = "room-v1-"

internal val WifiDeliveryManifest.isFullRoomImage: Boolean
    get() = direction.coverageVersion == RECOVERABLE_WORKSPACE_COVERAGE && transferId.startsWith(FULL_ROOM_PREFIX)

/** A known scope limit. Bad wire data, failed authentication and unresolved user choices stay errors. */
internal class WorkspaceFullRequired(message: String) : IllegalArgumentException(message)

internal inline fun requireWorkspaceCoverage(covered: Boolean, message: () -> String) {
    if (!covered) throw WorkspaceFullRequired(message())
}

/** Local-only checks. A missing endpoint in a received packet is still malformed. */
internal fun SupportSQLiteDatabase.requireRepresentableSubjects(id: String) {
    val external = query("""SELECT 1 FROM (
        SELECT subjectId FROM workspace_bindings WHERE workspaceId=?1 UNION
        SELECT orientationId FROM workspace_direction_entries WHERE workspaceId=?1
    ) AS endpoints WHERE EXISTS (SELECT 1 FROM managed_subject_conversions c WHERE c.subjectId=endpoints.subjectId)
        OR EXISTS (SELECT 1 FROM aspects a WHERE a.subjectId=endpoints.subjectId AND a.parentAspectId IS NOT NULL)
        LIMIT 1""", arrayOf(id)).use { it.moveToFirst() }
    requireWorkspaceCoverage(!external) { "Converted or nested semantic endpoint requires full exchange" }
}

/** A durable negative response prevents an already-sent copy from winning after a full retry was authorized. */
internal class WorkspaceRejectionStore(private val sql: SupportSQLiteDatabase) {
    fun install() = sql.execSQL("""CREATE TABLE IF NOT EXISTS wifi_workspace_rejection(
        binding TEXT PRIMARY KEY NOT NULL, epoch TEXT NOT NULL, transferId TEXT NOT NULL,
        fromSeq INTEGER, throughSeq INTEGER NOT NULL, digest TEXT NOT NULL)""")

    fun rejected(m: WifiDeliveryManifest): Boolean {
        check(sql.inTransaction())
        return sql.query("""SELECT transferId,fromSeq,throughSeq,digest FROM wifi_workspace_rejection
            WHERE binding=? AND epoch=?""", arrayOf(m.direction.bindingId, m.direction.epoch)).use { row ->
            if (!row.moveToFirst()) return@use false
            if (m.isFullRoomImage) {
                require(m.throughInclusive >= row.getLong(2)) { "Full image predates the rejected transfer" }
                return@use false
            }
            val from = if (row.isNull(1)) null else row.getLong(1)
            require(m.transferId == row.getString(0) && m.fromExclusive == from &&
                m.throughInclusive == row.getLong(2) && m.sha256 == row.getString(3)) {
                "A different Workspace transfer is awaiting full recovery"
            }
            true
        }
    }

    fun reject(m: WifiDeliveryManifest) {
        require(!m.isFullRoomImage && m.direction.coverageVersion == RECOVERABLE_WORKSPACE_COVERAGE)
        if (rejected(m)) return
        sql.execSQL("INSERT OR REPLACE INTO wifi_workspace_rejection VALUES (?,?,?,?,?,?)",
            arrayOf<Any?>(m.direction.bindingId, m.direction.epoch, m.transferId, m.fromExclusive, m.throughInclusive, m.sha256))
    }

    fun clear(binding: String) = sql.execSQL("DELETE FROM wifi_workspace_rejection WHERE binding=?", arrayOf(binding))
}
