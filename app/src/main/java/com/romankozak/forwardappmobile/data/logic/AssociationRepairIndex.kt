package com.romankozak.forwardappmobile.data.logic

import com.romankozak.forwardappmobile.data.workspace.SystemWorkspaceTagAuthority.TagOwner
import com.romankozak.forwardappmobile.shared.core.domain.inbox.extractInboxAssociationHashtags
import com.romankozak.forwardappmobile.shared.core.domain.inbox.normalizeInboxAssociationTag

/** Effective owners at the point of repair, shared by both caches in the merge transaction. */
internal class AssociationRepairIndex(owners: List<TagOwner>) {
    private data class InboxMatch(val owner: String, val tag: String, val priority: Int)

    private val liveOwnerIds = owners.mapTo(hashSetOf()) { it.id }
    private val goalOwnersByTag = mutableMapOf<String, MutableList<String>>()
    private val inboxOwnersByTag = mutableMapOf<String, MutableList<InboxMatch>>()

    init {
        for (owner in owners) {
            owner.tags.forEachIndexed { priority, tag ->
                goalOwnersByTag.getOrPut(tag) { mutableListOf() }.add(owner.id)
                val normalized = normalizeInboxAssociationTag(tag)
                if (normalized.isNotBlank()) {
                    inboxOwnersByTag.getOrPut(normalized) { mutableListOf() }
                        .add(InboxMatch(owner.id, normalized, priority))
                }
            }
        }
    }

    fun isLiveOwner(id: String): Boolean = id in liveOwnerIds

    fun forGoal(tags: List<String>, directOwners: Set<String>): Map<String, String> = buildMap {
        // The ordinary Goal resolver orders matching tags lexically per owner.
        for (tag in tags.sorted()) {
            for (owner in goalOwnersByTag[tag].orEmpty()) {
                if (owner !in directOwners && owner !in this) put(owner, tag)
            }
        }
    }

    fun forInbox(text: String, sourceOwner: String): Map<String, String> {
        val matches = mutableMapOf<String, InboxMatch>()
        for (tag in extractInboxAssociationHashtags(text)) {
            for (candidate in inboxOwnersByTag[tag].orEmpty()) {
                if (candidate.owner == sourceOwner) continue
                val current = matches[candidate.owner]
                if (current == null || candidate.priority < current.priority) {
                    matches[candidate.owner] = candidate
                }
            }
        }
        return matches.mapValues { it.value.tag }
    }
}
