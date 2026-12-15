package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toEntity
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.toEntity
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.toSnapshot
import com.romankozak.forwardappmobile.database.AppDatabase

/** A full recovery can cross an unacknowledged edit in the opposite direction.
 * Compare each payload independently, in the transaction that publishes the receipt. */
internal suspend fun AppDatabase.applyAttachmentCheckpoint(image: SnapshotBundle) {
    check(inTransaction())
    // Bound how many full local text bodies are read at once. A small incoming edit can
    // replace a large local value, so the incoming byte count cannot size the read.
    val documents = noteDocumentDao()
    val music = musicNoteDao()
    val scripts = scriptDao()
    mergeRows(image.documents, { it.id }, { it.version }, { it.updatedAt },
        documents::getByIds, { it.toSnapshot() }, { row, local ->
            row.toEntity().copy(lastCursorPosition = local?.lastCursorPosition ?: 0)
        }, documents::insertAllDocuments, batchSize = TEXT_BATCH)
    mergeRows(image.musicNotes, { it.id }, { it.version }, { it.updatedAt },
        music::getByIds, { it.toSnapshot() }, { row, _ -> row.toEntity() },
        music::insertAll, batchSize = TEXT_BATCH)
    mergeRows(image.scripts, { it.id }, { it.version }, { it.updatedAt },
        scripts::getByIds, { it.toSnapshot() }, { row, local ->
            // Only the local compatibility projection knows this legacy association.
            row.toEntity().copy(contextId = local?.contextId)
        }, scripts::insertAll, batchSize = TEXT_BATCH)

    val lists = checklistDao()
    val links = linkItemDao()
    val attachments = attachmentDao()
    mergeRows(image.checklists, { it.id }, { it.version }, { it.updatedAt },
        lists::getChecklistsByIds, { it.toSnapshot() }, { row, _ -> row.toEntity() }, lists::insertChecklists)
    mergeRows(image.checklistItems, { it.id }, { it.version }, { it.updatedAt },
        lists::getItemsByIds, { it.toSnapshot() }, { row, _ -> row.toEntity() }, lists::insertItems)
    mergeRows(image.linkItemEntities, { it.id }, { it.version }, { it.updatedAt },
        links::getLinksByIds, { it.toSnapshot() }, { row, _ -> row.toEntity() }, links::insertAll)
    mergeRows(image.attachments, { it.id }, { it.version }, { it.updatedAt },
        attachments::getAttachmentsByIds, { it.toSnapshot() }, { row, local ->
            // The attachment wire record carries no system-role authority.
            row.toEntity().copy(roleCode = local?.roleCode, isSystem = local?.isSystem ?: false)
        }, attachments::insertAttachments)
}

private const val TEXT_BATCH = 8

private suspend fun <S : Any, E : Any> mergeRows(
    incoming: List<S>,
    id: (S) -> String,
    version: (S) -> Long,
    updatedAt: (S) -> Long,
    read: suspend (List<String>) -> List<E>,
    project: (E) -> S,
    materialize: (S, E?) -> E,
    write: suspend (List<E>) -> Unit,
    batchSize: Int = 64,
) {
    val seen = hashSetOf<String>()
    for (batch in incoming.asSequence().chunked(batchSize)) {
        val ids = batch.map(id)
        require(ids.all { it.isNotBlank() && seen.add(it) }) { "Invalid or repeated attachment payload identity" }
        val local = read(ids).associateBy { id(project(it)) }
        val changes = batch.mapNotNull { row ->
            val current = local[id(row)]
            if (current != null) {
                val previous = project(current)
                val order = compareValuesBy(row, previous, version, updatedAt)
                require(order != 0 || row == previous) { "Conflicting attachment payload revision" }
                if (order <= 0) return@mapNotNull null
            }
            materialize(row, current)
        }
        if (changes.isNotEmpty()) write(changes)
    }
}
