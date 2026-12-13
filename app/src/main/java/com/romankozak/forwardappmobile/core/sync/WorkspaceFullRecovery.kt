package com.romankozak.forwardappmobile.core.sync

import androidx.sqlite.db.SupportSQLiteDatabase
import com.romankozak.forwardappmobile.sync.WifiDeliveryManifest

internal const val RECOVERABLE_WORKSPACE_COVERAGE = 21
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

/** H1 parents that are not standalone Workspace occurrences travel in the complete graph. */
internal fun SupportSQLiteDatabase.requireRepresentableAnchors(ownerFilter: String, args: Array<Any?>) {
    check(args.size == 2)
    val external = query("""WITH anchors AS (
        SELECT anchorPlacementId AS placementId FROM big_picture_containers
          WHERE id IN (SELECT containerId FROM workspace_container_changes WHERE sequence > ?1 AND sequence <= ?2)
        UNION SELECT parentPlacementId FROM hierarchy_placements
          WHERE targetType='WORKSPACE' AND targetId IN (SELECT id FROM workspaces WHERE 1=1 $ownerFilter)
    )
    SELECT 1 FROM anchors a LEFT JOIN hierarchy_placements p ON p.id=a.placementId
        LEFT JOIN workspaces w ON w.id=p.targetId
        WHERE a.placementId IS NOT NULL AND
          (p.targetType IS NOT 'WORKSPACE' OR w.provenance IS NOT 'STANDALONE') LIMIT 1""", args)
        .use { it.moveToFirst() }
    requireWorkspaceCoverage(!external) { "External H1 anchor requires full exchange" }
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
