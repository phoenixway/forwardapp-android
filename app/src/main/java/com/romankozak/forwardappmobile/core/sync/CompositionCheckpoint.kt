package com.romankozak.forwardappmobile.core.sync

import com.google.gson.stream.JsonWriter
import com.romankozak.forwardappmobile.core.data.models.entities.planning.PlanningCommitmentRelationEntity
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningCommitmentRelationRepository
import com.romankozak.forwardappmobile.data.planning.compositionWinner
import com.romankozak.forwardappmobile.data.planning.toDomain
import com.romankozak.forwardappmobile.data.planning.toRecord
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.shared.core.models.PlanningCommitmentRelationRecord

internal const val COMPOSITION = "planning_commitment_relations"

// Bind stable v5 participation and scope identities. A status change, a reorder
// or a different first materialization clock does not change these identities.
private suspend fun AppDatabase.endpointProof(edge: PlanningCommitmentRelationRecord): String {
    val dao = planningDao()
    suspend fun identity(id: String): List<String> {
        val member = dao.getCommitment(id) ?: throw WorkspaceFullRequired("Missing composition commitment")
        val scope = dao.getScope(member.scopeId) ?: throw WorkspaceFullRequired("Missing composition scope")
        return listOf(id, member.scopeId, member.orientationId, member.role, member.createdAt.toString(),
            scope.kind, scope.createdAt.toString())
    }
    return dayFingerprint(listOf(identity(edge.sourceCommitmentId), identity(edge.targetCommitmentId)))
}

internal suspend fun AppDatabase.writeComposition(id: String, after: Long, json: JsonWriter) {
    val image = planningCommitmentRelationDao().get(id)?.copy(syncedAt = null)?.toRecord()
        ?: throw WorkspaceFullRequired("Missing composition relation")
    json.beginObject().name("family").value(COMPOSITION).name("id").value(id)
    writeDayPredecessors(json, after, COMPOSITION, id) { old ->
        if (old.isNull(2)) null else dayFingerprint(image.copy(
            version = old.getLong(2), updatedAt = if (old.isNull(3)) null else old.getLong(3),
            isDeleted = old.getInt(15) != 0, order = old.getLong(21),
        ))
    }
    json.writeCheckpointImage(image, endpointProof(image), "endpoints")
}

/** Stage edges until all commitment winners are known. A valid reversal can
 * temporarily look cyclic if the insert arrives before the retirement. */
internal class CompositionAdmission(private val db: AppDatabase) {
    private val dao = db.planningCommitmentRelationDao()
    private val winners = mutableListOf<PlanningCommitmentRelationEntity>()
    private val proofs = mutableListOf<Pair<PlanningCommitmentRelationRecord, String>>()

    suspend fun accept(row: Map<String, Any?>, id: String) {
        val image = row.checkpointImage(PlanningCommitmentRelationRecord::class.java, "endpoints")
        require(image.id == id && image.syncedAt == null && image.relationType == "COMPONENT_OF")
        val proof = row.required<String>("endpoints")
        require(proof.length == 64)
        proofs.add(image to proof)
        val current = dao.get(id)?.copy(syncedAt = null)
        val previous = row.required<Set<*>>("previous")
        val winner = compositionWinner(current, image)
        if (current?.toRecord() == image) return
        requireWorkspaceCoverage(winner != null && current?.toRecord()?.let(::dayFingerprint) in previous) {
            "Different composition predecessor"
        }
        winners.add(requireNotNull(winner))
    }

    suspend fun finish() {
        if (proofs.isEmpty()) return
        for ((image, proof) in proofs) {
            require(db.endpointProof(image) == proof) { "Composition endpoint identity changed" }
        }
        val sql = db.openHelper.writableDatabase
        check(sql.inTransaction())
        val bytes = sql.dayTextByteExpression(COMPOSITION)
        sql.query("""SELECT count(*),coalesce(sum($bytes),0)
            FROM planning_commitment_relations WHERE isDeleted=0""").use {
            it.moveToFirst()
            requireWorkspaceCoverage(it.getLong(0) <= 2048 && it.getLong(1) <= 1048576) {
                "Large live composition graph"
            }
        }
        // Include receiver-only paths, including those in other scopes. History is
        // fetched by exact ID above and never loaded wholesale for graph validation.
        val graph = dao.liveRelations().associateBy { it.id }.toMutableMap()
        for (edge in winners) {
            if (edge.isDeleted) graph.remove(edge.id) else graph[edge.id] = edge
        }
        CanonicalPlanningCommitmentRelationRepository(db).validate(graph.values.map { it.toDomain() })
        if (winners.isNotEmpty()) dao.upsert(winners)
    }
}
