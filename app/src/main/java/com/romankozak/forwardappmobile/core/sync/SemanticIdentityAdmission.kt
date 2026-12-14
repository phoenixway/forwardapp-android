package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.entities.orientation.AspectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationEntity
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.database.AppDatabase

// Full merge admits a subtype only when its ManagedSubject wins. A tied
// revision with different contents must not silently advance a Room receipt.
internal fun AppDatabase.requireCompatibleSemanticIdentities(snapshot: SnapshotBundle) {
    val sql = openHelper.writableDatabase
    check(sql.inTransaction())
    val orientations = snapshot.orientations.orEmpty().associateBy { it.subjectId }
    val aspects = snapshot.aspects.orEmpty().associateBy { it.subjectId }
    for (batch in snapshot.managedSubjects.orEmpty().asSequence().chunked(64)) {
        val incoming = batch.associateBy { it.id }
        sql.query("""SELECT s.id,s.version,s.updatedAt,s.subjectType,s.title,s.description,s.createdAt,s.isDeleted,
            o.kind,o.lifecycle,o.lifecycleOrigin,a.parentAspectId,a.aspectOrder,a.archived
            FROM managed_subjects s LEFT JOIN orientations o ON o.subjectId=s.id LEFT JOIN aspects a ON a.subjectId=s.id
            WHERE s.id IN (${incoming.keys.joinToString { "?" }})""", incoming.keys.toTypedArray()).use { rows ->
            while (rows.moveToNext()) {
                val id = rows.getString(0)
                val next = incoming.getValue(id)
                if (next.version != rows.getLong(1) || next.updatedAt != rows.getLong(2)) continue
                val orientation = if (rows.isNull(8)) null else
                    OrientationEntity(id, rows.getString(8), rows.getString(9), rows.getString(10))
                val aspect = if (rows.isNull(12)) null else
                    AspectEntity(id, rows.getString(11), rows.getLong(12), rows.getInt(13) != 0)
                require(next.subjectType == rows.getString(3) && next.title == rows.getString(4) &&
                    next.description == rows.getString(5) && next.createdAt == rows.getLong(6) &&
                    next.isDeleted == (rows.getInt(7) != 0) && orientations[id] == orientation && aspects[id] == aspect) {
                    "Conflicting semantic subject revision"
                }
            }
        }
    }
    for (batch in snapshot.legacySubjectMappings.orEmpty().asSequence().chunked(64)) {
        val incoming = batch.associateBy { it.id }
        sql.query("""SELECT id,version,updatedAt,sourceType,sourceId,subjectId,migrationVersion,state,createdAt,isDeleted
            FROM legacy_subject_mappings WHERE id IN (${incoming.keys.joinToString { "?" }})""",
            incoming.keys.toTypedArray()).use { rows ->
            while (rows.moveToNext()) {
                val next = incoming.getValue(rows.getString(0))
                if (next.version != rows.getLong(1) || next.updatedAt != rows.getLong(2)) continue
                require(next.sourceType == rows.getString(3) && next.sourceId == rows.getString(4) &&
                    next.subjectId == rows.getString(5) && next.migrationVersion == rows.getInt(6) &&
                    next.state == rows.getString(7) && next.createdAt == rows.getLong(8) &&
                    next.isDeleted == (rows.getInt(9) != 0)) { "Conflicting legacy mapping revision" }
            }
        }
    }
}
