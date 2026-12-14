package com.romankozak.forwardappmobile.core.sync

import androidx.sqlite.db.SupportSQLiteDatabase
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.AspectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.ManagedSubjectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationEntity
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.shared.core.models.orientation.OrientationKind
import com.romankozak.forwardappmobile.shared.core.models.orientation.OrientationLifecycle
import com.romankozak.forwardappmobile.shared.core.models.orientation.ValueOrigin

/** Distinct subjects referenced by this owner's bindings and direction entries, including retired edges. */
internal const val WORKSPACE_SUBJECT_SOURCE = """(
    SELECT ?1 AS workspaceId, s.id, s.subjectType, s.title, s.description, s.createdAt, s.updatedAt, s.version,
           s.isDeleted, o.kind, o.lifecycle, o.lifecycleOrigin, a.parentAspectId, a.aspectOrder, a.archived
    FROM managed_subjects s LEFT JOIN orientations o ON o.subjectId=s.id LEFT JOIN aspects a ON a.subjectId=s.id
    WHERE s.id IN (SELECT subjectId FROM workspace_bindings WHERE workspaceId=?1
                   UNION SELECT orientationId FROM workspace_direction_entries WHERE workspaceId=?1)
      AND NOT EXISTS (SELECT 1 FROM managed_subject_conversions c WHERE c.subjectId=s.id)
)"""

/** Store one key per write even when a subject is referenced by many different Workspaces. */
internal fun SupportSQLiteDatabase.installWorkspaceSubjectCapture() {
    execSQL("CREATE TABLE workspace_subject_changes(sequence INTEGER PRIMARY KEY, subjectId TEXT NOT NULL)")
    execSQL("""CREATE TRIGGER prune_workspace_subject_capture AFTER UPDATE OF floor ON capture_generation
        WHEN NEW.floor > OLD.floor BEGIN
            DELETE FROM workspace_subject_changes WHERE sequence <= NEW.floor;
        END""")
    val tables = mapOf(
        "managed_subjects" to listOf("id", "subjectType", "title", "description", "createdAt", "updatedAt", "version", "isDeleted"),
        "orientations" to listOf("subjectId", "kind", "lifecycle", "lifecycleOrigin"),
        "aspects" to listOf("subjectId", "parentAspectId", "aspectOrder", "archived"),
    )
    for ((table, fields) in tables) {
        val id = fields.first()
        val changed = fields.joinToString(" OR ") { "NEW.$it IS NOT OLD.$it" }
        for (operation in listOf("INSERT", "UPDATE", "DELETE")) {
            val key = if (operation == "DELETE") "OLD.$id" else "NEW.$id"
            val guard = if (operation == "UPDATE") " AND ($changed)" else ""
            val referenced = if (operation == "UPDATE") "IN (OLD.$id, NEW.$id)" else "= $key"
            val removal = when (operation) {
                "DELETE" -> ", lastRemoval=head+1"
                "UPDATE" -> ", lastRemoval=CASE WHEN OLD.$id IS NOT NEW.$id THEN head+1 ELSE lastRemoval END"
                else -> ""
            }
            execSQL("""CREATE TRIGGER capture_endpoint_${table}_$operation AFTER $operation ON $table
                WHEN EXISTS (SELECT 1 FROM capture_generation)$guard AND
                     (EXISTS(SELECT 1 FROM workspace_bindings WHERE subjectId $referenced)
                      OR EXISTS(SELECT 1 FROM workspace_direction_entries WHERE orientationId $referenced)) BEGIN
                    UPDATE capture_generation SET head=head+1,
                        floor=CASE WHEN length(CAST($key AS BLOB))>4096 THEN head+1 ELSE MAX(floor,head+1-256) END $removal;
                    INSERT INTO workspace_subject_changes(sequence,subjectId)
                        SELECT head,$key FROM capture_generation WHERE head>floor;
                END""")
        }
    }
}

internal fun SnapshotBundle.withWorkspaceSubjects(rows: List<DependencyRow>): SnapshotBundle {
    val expected = workspaceBindings.orEmpty().mapTo(hashSetOf()) { it.subjectId }
    workspaceDirectionEntries.orEmpty().mapNotNullTo(expected) { it.orientationId }
    require(rows.map { it.required<String>("id") }.toSet() == expected) {
        "Missing, converted or unrelated semantic endpoint requires full exchange"
    }
    val orientationRows = mutableListOf<OrientationEntity>()
    val aspectRows = mutableListOf<AspectEntity>()
    val subjects = rows.map { row ->
        val id = row.required<String>("id")
        val type = row.required<String>("subjectType")
        require(row["parentAspectId"] == null) { "Aspect ancestry requires full exchange" }
        when (type) {
            "ORIENTATION" -> {
                require(row["aspectOrder"] == null && row["archived"] == null)
                val kind = OrientationKind.valueOf(row.required("kind"))
                val origin = ValueOrigin.valueOf(row.required("lifecycleOrigin"))
                val lifecycle = (row["lifecycle"] as String?)?.let { OrientationLifecycle.valueOf(it).name }
                orientationRows.add(OrientationEntity(id, kind.name, lifecycle, origin.name))
            }
            "ASPECT" -> {
                require(row["kind"] == null && row["lifecycle"] == null && row["lifecycleOrigin"] == null)
                aspectRows.add(AspectEntity(id, null, row.required("aspectOrder"), row.required("archived")))
            }
            else -> error("Unknown semantic endpoint type")
        }
        ManagedSubjectEntity(id, type, row.required("title"), row["description"] as String?, row.required("createdAt"),
            row.required("updatedAt"), null, row.required("isDeleted"), row.required("version"))
    }
    val deleted = subjects.filter { it.isDeleted }.mapTo(hashSetOf()) { it.id }
    require(workspaceBindings.orEmpty().none { !it.isDeleted && it.subjectId in deleted })
    require(workspaceDirectionEntries.orEmpty().none { !it.isDeleted && it.orientationId in deleted })
    return copy(managedSubjects = subjects, orientations = orientationRows, aspects = aspectRows)
}

/** Subtype conversions, taxonomy changes and semantic deletion require the complete semantic graph. */
internal suspend fun AppDatabase.mergeWorkspaceSubjects(
    bundle: SnapshotBundle, links: WorkspaceLinkCheckpoint, themeText: ThemeTextAdmission?,
) {
    val dao = orientationDao()
    val orientations = bundle.orientations.orEmpty().associateBy { it.subjectId }
    val aspects = bundle.aspects.orEmpty().associateBy { it.subjectId }
    for (row in bundle.managedSubjects.orEmpty()) {
        val orientation = orientations[row.id]
        val aspect = aspects[row.id]
        if (!links.claimSubject(row.id, arrayOf(row, orientation, aspect))) continue
        val old = dao.getManagedSubject(row.id)
        if (old != null) {
            require(old.createdAt == row.createdAt) { "Semantic endpoint identity changed" }
            requireWorkspaceCoverage(old.subjectType == row.subjectType && old.isDeleted == row.isDeleted) {
                "Semantic lifecycle requires full exchange"
            }
            val oldOrientation = dao.getOrientation(row.id)
            val oldAspect = dao.getAspect(row.id)
            requireWorkspaceCoverage(oldAspect?.parentAspectId == null) { "Aspect ancestry requires full exchange" }
            require(oldOrientation?.kind == orientation?.kind &&
                (oldAspect == null) == (aspect == null))
            if (themeText?.deferWorkspaceText(old, row, oldOrientation, orientation) == true) continue
            if (old.version == row.version && old.updatedAt == row.updatedAt) {
                require(old.copy(syncedAt = null) == row && oldOrientation == orientation && oldAspect == aspect) {
                    "Divergent semantic endpoint revision"
                }
            }
            if (row.version < old.version || row.version == old.version && row.updatedAt <= old.updatedAt) continue
        }
        dao.upsertManagedSubjects(listOf(row))
        if (orientation != null) dao.upsertOrientations(listOf(orientation))
        if (aspect != null) dao.upsertAspects(listOf(aspect))
    }
}
