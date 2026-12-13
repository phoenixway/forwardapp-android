package com.romankozak.forwardappmobile.core.sync

import com.google.gson.stream.JsonWriter
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayTask
import com.romankozak.forwardappmobile.core.data.models.entities.planning.PlanningReferenceTarget
import com.romankozak.forwardappmobile.core.data.models.entities.planning.PlanningReferenceTargetKind
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.planning.PlanningCommitmentSnapshot
import com.romankozak.forwardappmobile.data.planning.*
import com.romankozak.forwardappmobile.data.planning.day.carriedTaskId
import com.romankozak.forwardappmobile.data.planning.day.dayTaskParticipationId
import com.romankozak.forwardappmobile.data.recurrence.isInitialKeyedRecurrenceParticipation
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.shared.core.domain.planning.*

internal const val TASK_PARTICIPATION = "planning_commitments"
private val roles = PlanningRoleRegistry.INITIAL

// Provenance points to a prior participation, never to the current task.
// Resolve chained carries against exact deterministic IDs in one bounded Day.
private fun AppDatabase.priorTaskId(scope: String, member: String): String {
    val sql = openHelper.writableDatabase
    return sql.query("""SELECT id FROM day_tasks WHERE dayPlanId=? LIMIT 513""", arrayOf(scope)).use { tasks ->
        requireWorkspaceCoverage(tasks.count <= 512) { "Large carry source Day" }
        var match: String? = null
        while (tasks.moveToNext()) {
            val task = tasks.getString(0)
            requireWorkspaceCoverage(task.toByteArray().size <= 4096) { "Large carry source ID" }
            if (dayTaskParticipationId(task).value == member) {
                require(match == null) { "Ambiguous carry source" }
                match = task
            }
        }
        match ?: throw WorkspaceFullRequired("Missing carry source task")
    }
}

private suspend fun AppDatabase.participationOwner(image: PlanningCommitmentSnapshot): DayReferenceOwner {
    val source = image.provenanceSourceId ?: throw WorkspaceFullRequired("Missing participation source")
    val role = PlanningRoleCode.DAY_TASK.value
    val task = when {
        image.provenanceKind == "MANUAL" && image.provenanceSourceType == "DAY_TASK" -> source
        image.provenanceKind == "CARRIED_FORWARD" && image.provenanceSourceType == "PLANNING_COMMITMENT" -> {
            val prior = planningDao().getCommitment(source) ?: throw WorkspaceFullRequired("Missing carry participation")
            requireWorkspaceCoverage(prior.role == role && prior.orientationId == image.orientationId &&
                prior.scopeId != image.scopeId) { "Wrong carry participation origin" }
            carriedTaskId(priorTaskId(prior.scopeId, source), image.scopeId)
        }
        else -> throw WorkspaceFullRequired("Unsupported task provenance")
    }
    requireWorkspaceCoverage(image.role == role && image.id == dayTaskParticipationId(task).value &&
        image.syncedAt == null) { "Noncanonical task participation" }
    return DayReferenceOwner("DAY_TASK", task)
}

private suspend fun AppDatabase.participationProof(image: PlanningCommitmentSnapshot, owner: DayReferenceOwner): String? {
    val task = dayTaskDao().getTaskById(owner.id) ?: throw WorkspaceFullRequired("Missing participating task")
    requireWorkspaceCoverage(task.dayPlanId == image.scopeId && (!task.isDeleted || image.isDeleted)) {
        "Wrong participation Day or lifecycle"
    }
    return taskProof(task.toCanonicalDaySnapshot())
}

internal suspend fun AppDatabase.writeParticipation(id: String, after: Long, json: JsonWriter) {
    val image = planningDao().getCommitment(id)?.toPlanningCommitmentStrict(roles)?.copy(syncedAt = null)
        ?.toTransportSnapshot() ?: throw WorkspaceFullRequired("Missing task participation")
    val owner = participationOwner(image)
    val series = participationProof(image, owner)
    requireDayReferences(owner)
    json.beginObject().name("family").value(TASK_PARTICIPATION).name("id").value(id)
    writeDayPredecessors(json, after, TASK_PARTICIPATION, id) { old ->
        if (old.isNull(2)) null else dayFingerprint(image.copy(
            version = old.getLong(2), updatedAt = if (old.isNull(3)) null else old.getLong(3),
            isDeleted = old.getInt(15) != 0, order = old.getLong(16),
            status = old.getString(19), priorityLevel = old.getString(20),
        ))
    }
    json.writeCheckpointImage(image, series)
}

internal suspend fun AppDatabase.applyParticipation(row: Map<String, Any?>, id: String): DayReferenceOwner {
    val image = row.checkpointImage(PlanningCommitmentSnapshot::class.java)
    require(image.id == id)
    val next = image.toPlanningCommitmentTransportStrict(roles)
    require(next.toTransportSnapshot() == image)
    val owner = participationOwner(image)
    requireWorkspaceCoverage(participationProof(image, owner) == row["series"]) { "Different participation series" }
    val dao = planningDao()
    val current = dao.getCommitment(id)?.toPlanningCommitmentStrict(roles)?.copy(syncedAt = null)
    if (current != next) {
        val independent = current != null && current == next.copy(updatedAt = current.updatedAt) &&
            isInitialKeyedRecurrenceParticipation(next)
        val prior = current?.toTransportSnapshot()
        requireWorkspaceCoverage(independent || (prior?.let(::dayFingerprint) in row.required<Set<*>>("previous") &&
            (current == null || (!current.isDeleted && next.version > current.version &&
                next.provenance == current.provenance)))) { "Different participation predecessor" }
        commitmentWinner(current, next)?.let { dao.upsertCommitment(it.toPlanningCommitmentEntity()) }
    }
    return owner
}

// Splits may insert a successor before retiring its predecessor. Check the final
// participation tuple after all writes, while the receipt can still roll back.
internal suspend fun AppDatabase.requireTaskParticipation(
    task: DayTask, target: PlanningReferenceTarget?, liveSource: Boolean,
) {
    val sql = openHelper.writableDatabase
    val dao = planningDao()
    val id = dayTaskParticipationId(task.id).value
    val role = PlanningRoleCode.DAY_TASK.value
    val orientation = target?.takeIf { it.kind == PlanningReferenceTargetKind.ORIENTATION }?.id
    val alias = sql.query("""SELECT 1 FROM planning_commitments WHERE scopeId=? AND role=? AND isDeleted=0
        AND provenanceSourceType='DAY_TASK' AND provenanceSourceId=? AND id<>? LIMIT 1""",
        arrayOf(task.dayPlanId, role, task.id, id)).use { it.moveToFirst() }
    requireWorkspaceCoverage(!alias) { "Ambiguous task participation" }
    val record = dao.getCommitment(id)
    if (record == null) {
        requireWorkspaceCoverage(!liveSource || orientation == null) { "Missing Orientation participation" }
        return
    }
    val member = record.toPlanningCommitmentStrict(roles)
    val image = member.copy(syncedAt = null).toTransportSnapshot()
    requireWorkspaceCoverage(participationOwner(image).id == task.id && record.scopeId == task.dayPlanId &&
        (record.orientationId == orientation || (task.isDeleted && task.recurrenceSeriesId == null) ||
            (target == null && image.provenanceKind == "CARRIED_FORWARD" && task.recurrenceSeriesId == null)) &&
        (!task.isDeleted || record.isDeleted) && (!liveSource || !record.isDeleted)) {
        "Task participation and source disagree"
    }
    if (record.isDeleted) {
        val linked = sql.query("""SELECT 1 FROM planning_commitment_relations WHERE isDeleted=0
            AND (sourceCommitmentId=? OR targetCommitmentId=?) LIMIT 1""", arrayOf(id, id)).use { it.moveToFirst() }
        requireWorkspaceCoverage(!linked) { "Retired task participation still has composition links" }
        return
    }
    val bytes = sql.dayTextByteExpression(TASK_PARTICIPATION)
    sql.query("""SELECT count(*),coalesce(sum($bytes),0) FROM planning_commitments
        WHERE scopeId=? AND orientationId=? AND role=?""", arrayOf(task.dayPlanId, record.orientationId, role)).use {
        it.moveToFirst()
        requireWorkspaceCoverage(it.getInt(0) <= 512 && it.getLong(1) <= 1048576) { "Large participation history" }
    }
    val scope = dao.getScope(task.dayPlanId)?.toPlanningScopeStrict()
    val peers = dao.getParticipationRecords(task.dayPlanId, record.orientationId, role)
        .map { it.toPlanningCommitmentStrict(roles) }
    val live = dao.isOrientationLive(record.orientationId)
    requireWorkspaceCoverage(scope?.kind == PlanningScopeKind.DAY &&
        validateProspectivePlanningState(listOfNotNull(scope), peers, { live }, roles).isEmpty()) {
        "Invalid Day participation"
    }
}

// A higher receiver-side participation revision can outlive an incoming task
// tombstone in full merge. Do not acknowledge that partial retirement.
internal fun AppDatabase.requireRetiredTaskMetadata() {
    val sql = openHelper.writableDatabase
    check(sql.inTransaction())
    val live = sql.query("""SELECT 1 FROM planning_commitments c JOIN day_tasks t ON t.id=c.provenanceSourceId
        WHERE c.provenanceSourceType='DAY_TASK' AND c.role='DAY.TASK' AND c.isDeleted=0 AND t.isDeleted=1
        UNION ALL
        SELECT 1 FROM planning_references r JOIN day_tasks t ON t.id=r.ownerId
        WHERE r.ownerKind='DAY_TASK' AND r.role IN ('SOURCE','RELATED') AND r.isDeleted=0 AND t.isDeleted=1
        LIMIT 1""").use { it.moveToFirst() }
    require(!live) { "Retired task still has live planning metadata" }
    // Carried provenance cannot be joined to the current task ID. Stream
    // candidates by scope and use the primary key to verify each owner.
    sql.query("""SELECT id FROM day_tasks WHERE isDeleted=1 AND dayPlanId IN
        (SELECT scopeId FROM planning_commitments WHERE role='DAY.TASK' AND isDeleted=0
         AND provenanceKind='CARRIED_FORWARD')""").use { rows ->
        while (rows.moveToNext()) {
            val key = dayTaskParticipationId(rows.getString(0)).value
            val stranded = sql.query("SELECT 1 FROM planning_commitments WHERE id=? AND isDeleted=0",
                arrayOf(key)).use { it.moveToFirst() }
            require(!stranded) { "Retired task still has live carried participation" }
        }
    }
}
