package com.romankozak.forwardappmobile.data.planning

import androidx.room.withTransaction
import com.romankozak.forwardappmobile.core.data.models.entities.planning.*
import com.romankozak.forwardappmobile.data.recurrence.editTaskRelated
import com.romankozak.forwardappmobile.database.AppDatabase
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Owns references only. Does not create subjects, commitments, bindings or appearances. */
@Singleton
class CanonicalPlanningReferenceRepository @Inject constructor(private val db: AppDatabase) {
    fun observeAll() = db.planningReferenceDao().observeAll()
    fun observeWorkspaceRelations(workspaceId: String) = db.planningReferenceDao().observeWorkspaceRelations(workspaceId)
    fun observeAspectRelations(aspectId: String) = db.planningReferenceDao().observeAspectRelations(aspectId)

    suspend fun attachTaskRelated(owner: PlanningReferenceOwner, target: PlanningReferenceTarget, forward: Boolean) =
        db.withTransaction {
            require(owner.kind == PlanningReferenceOwnerKind.DAY_TASK)
            requireTarget(target, live = true)
            db.editTaskRelated(this@CanonicalPlanningReferenceRepository, owner.id, target, forward, selected = true)
        }

    suspend fun removeTaskRelated(row: PlanningReferenceEntity, forward: Boolean) = db.withTransaction {
        require(row.ownerKind == PlanningReferenceOwnerKind.DAY_TASK.name && row.role == PlanningReferenceRole.RELATED.name)
        val stored = requireNotNull(db.planningReferenceDao().get(row.id))
        require(stored.copy(syncedAt = row.syncedAt) == row && !stored.isDeleted) { "Stale Planning reference" }
        val target = PlanningReferenceTarget(PlanningReferenceTargetKind.valueOf(stored.targetKind), stored.targetId)
        db.editTaskRelated(this@CanonicalPlanningReferenceRepository, stored.ownerId, target, forward, selected = false)
    }

    suspend fun attach(
        owner: PlanningReferenceOwner,
        target: PlanningReferenceTarget,
        role: PlanningReferenceRole = PlanningReferenceRole.RELATED,
        now: Long = System.currentTimeMillis(),
        initialCreatedAt: Long = now,
    ): String = db.withTransaction {
        requireOwner(owner, live = true)
        requireTarget(target, live = true)
        val rows = db.planningReferenceDao().getForOwner(owner.kind.name, owner.id)
        val previous = rows.singleOrNull {
            it.targetKind == target.kind.name && it.targetId == target.id && it.role == role.name
        }
        if (previous != null && !previous.isDeleted) return@withTransaction previous.id
        if (role == PlanningReferenceRole.SOURCE) {
            require(rows.none { it.role == role.name && !it.isDeleted }) { "Planning item already has a source" }
        }
        val id = previous?.id ?: planningReferenceId(owner.kind.name, owner.id, target.kind.name, target.id, role.name)
        db.planningReferenceDao().upsert(
            PlanningReferenceEntity(id, owner.kind.name, owner.id, target.kind.name, target.id, role.name,
                previous?.createdAt ?: initialCreatedAt, now, null, (previous?.version ?: 0) + 1, false),
        )
        id
    }

    suspend fun remove(id: String, expectedVersion: Long, now: Long = System.currentTimeMillis()) = db.withTransaction {
        val row = requireNotNull(db.planningReferenceDao().get(id)) { "Missing Planning reference" }
        require(row.version == expectedVersion) { "Stale Planning reference" }
        if (!row.isDeleted) db.planningReferenceDao().upsert(
            row.copy(isDeleted = true, version = row.version + 1, updatedAt = now, syncedAt = null),
        )
    }

    suspend fun retireOwner(owner: PlanningReferenceOwner, now: Long) = db.withTransaction {
        db.planningReferenceDao().getForOwner(owner.kind.name, owner.id).filterNot { it.isDeleted }.forEach {
            remove(it.id, it.version, now)
        }
    }

    internal fun requireOwner(owner: PlanningReferenceOwner, live: Boolean) {
        val (table, deleted) = when (owner.kind) {
            PlanningReferenceOwnerKind.SCOPE -> "planning_scopes" to "isDeleted"
            PlanningReferenceOwnerKind.TACTICAL_MISSION -> "tactical_missions" to "is_deleted"
            PlanningReferenceOwnerKind.ARC_QUEST -> "arc_quests" to "is_deleted"
            PlanningReferenceOwnerKind.DAY_TASK -> "day_tasks" to "isDeleted"
            PlanningReferenceOwnerKind.DAY_FOCUS -> "day_focus_items" to "isDeleted"
        }
        require(exists(table, "id", owner.id, if (live) "$deleted=0" else "1")) {
            "Unavailable typed Planning endpoint: $table/${owner.id}"
        }
    }

    internal fun requireTarget(target: PlanningReferenceTarget, live: Boolean) {
        require(targetExists(target, live)) { "Unavailable typed Planning endpoint: ${target.kind}/${target.id}" }
    }

    internal fun targetExists(target: PlanningReferenceTarget, live: Boolean): Boolean {
        if (target.kind == PlanningReferenceTargetKind.WORKSPACE) {
            return exists("workspaces", "id", target.id, if (live) "isDeleted=0" else "1")
        }
        val subtype = if (target.kind == PlanningReferenceTargetKind.ORIENTATION) "orientations" else "aspects"
        return exists("managed_subjects", "id", target.id,
            "subjectType='${target.kind.name}'" + if (live) " AND isDeleted=0" else "") &&
            exists(subtype, "subjectId", target.id, "1")
    }

    private fun exists(table: String, column: String, id: String, predicate: String): Boolean {
        // Identifiers/predicates are closed constants; IDs are always query parameters.
        db.openHelper.readableDatabase.query("SELECT 1 FROM $table WHERE $column=? AND $predicate", arrayOf(id)).use {
            return it.moveToFirst()
        }
    }
}

internal fun planningReferenceId(
    ownerKind: String,
    ownerId: String,
    targetKind: String,
    targetId: String,
    role: String,
): String {
    val key = listOf(ownerKind, ownerId, targetKind, targetId, role).joinToString("") { "${it.length}:$it" }
    return UUID.nameUUIDFromBytes("planning-reference:v1:$key".toByteArray(Charsets.UTF_8)).toString()
}
