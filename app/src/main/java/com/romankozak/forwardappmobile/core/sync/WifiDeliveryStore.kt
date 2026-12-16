package com.romankozak.forwardappmobile.core.sync

import android.database.Cursor
import androidx.room.withTransaction
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.sync.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/** Negotiated delivery prototype. Tables and test pairings are installed explicitly. */
internal class WifiDeliveryStore(
    private val db: AppDatabase,
    /** Read the database's current generation inside the caller's Room transaction. */
    private val localGeneration: () -> String,
) {
    enum class Role { SEND, RECEIVE }

    private val sql get() = db.openHelper.writableDatabase

    suspend fun install() = db.withTransaction {
        WorkspaceRejectionStore(sql).install()
        sql.installWorkspaceDependencyCapture()
        sql.installDayCheckpointCapture()
        sql.execSQL(
            """CREATE TABLE IF NOT EXISTS wifi_delivery (
                binding TEXT NOT NULL, role TEXT NOT NULL, senderGen TEXT NOT NULL, receiverGen TEXT NOT NULL,
                coverage INTEGER NOT NULL, epoch TEXT NOT NULL, acknowledged INTEGER,
                transferId TEXT, fromSeq INTEGER, throughSeq INTEGER, digest TEXT,
                PRIMARY KEY(binding, role))""",
        )
        sql.execSQL(
            """CREATE TABLE IF NOT EXISTS wifi_delivery_body (
                binding TEXT NOT NULL, ordinal INTEGER NOT NULL, bytes BLOB NOT NULL,
                PRIMARY KEY(binding, ordinal))""",
        )
    }

    /** Called after negotiation. Compare-and-replace makes a delayed handshake harmless. */
    suspend fun register(direction: WifiDeliveryDirection, role: Role, previous: WifiDeliveryDirection? = null) = db.withTransaction {
        require(isLocalGeneration(direction, role)) { "Obsolete local database generation" }
        val current = stored(direction.bindingId, role)?.direction
        if (current == direction) return@withTransaction
        require(current == previous) { "Delivery direction changed during negotiation" }
        if (previous != null) {
            require(previous.epoch != direction.epoch) { "Rebaseline requires a fresh epoch" }
            if (role == Role.SEND) {
                if (previous.coverageVersion >= WorkspaceOwnerJournal.COVERAGE) {
                    require(readSender(previous).pending == null) { "Reconcile pending owner transfer before rebaseline" }
                }
                clearBody(direction.bindingId)
            } else WorkspaceRejectionStore(sql).clear(direction.bindingId)
        }
        sql.execSQL(
            """INSERT OR REPLACE INTO wifi_delivery(binding,role,senderGen,receiverGen,coverage,epoch)
               VALUES (?,?,?,?,?,?)""",
            arrayOf<Any?>(direction.bindingId, role.name, direction.senderGeneration, direction.receiverGeneration,
                direction.coverageVersion, direction.epoch),
        )
    }

    suspend fun negotiationState(binding: String, role: Role, workspaceOwners: Boolean = false) = db.withTransaction {
        if (workspaceOwners) WorkspaceOwnerJournal(sql).window()
        WifiEpochState(localGeneration(), stored(binding, role)?.direction)
    }

    /** Start a fresh full cut for an offline peer. A frozen transfer always reconciles first. */
    suspend fun expiredRoomEpoch(direction: WifiDeliveryDirection?): String? = db.withTransaction {
        if (direction?.coverageVersion != RECOVERABLE_WORKSPACE_COVERAGE) return@withTransaction null
        val sender = readSender(direction)
        val cursor = sender.acknowledgedThrough ?: return@withTransaction null
        val window = windowFor(direction)
        direction.epoch.takeIf {
            sender.pending == null && window.lastUnprovenRemoval == 0L && cursor < window.floor
        }
    }

    private fun clearBody(binding: String) =
        sql.execSQL("DELETE FROM wifi_delivery_body WHERE binding=?", arrayOf(binding))

    private fun isLocalGeneration(direction: WifiDeliveryDirection, role: Role): Boolean {
        val expected = if (role == Role.SEND) direction.senderGeneration else direction.receiverGeneration
        return localGeneration() == expected
    }

    private data class Stored(val direction: WifiDeliveryDirection, val acknowledged: Long?, val manifest: WifiDeliveryManifest?)

    private fun stored(binding: String, role: Role): Stored? =
        sql.query(
            """SELECT senderGen,receiverGen,coverage,epoch,acknowledged,transferId,fromSeq,throughSeq,digest
               FROM wifi_delivery WHERE binding=? AND role=?""",
            arrayOf(binding, role.name),
        ).use { row ->
            if (!row.moveToFirst()) return@use null
            val direction = WifiDeliveryDirection(binding, row.getString(0), row.getString(1), row.getInt(2), row.getString(3))
            val manifest = if (row.isNull(5)) null else WifiDeliveryManifest(
                direction, row.getString(5), row.nullableLong(6), row.getLong(7), row.getString(8),
            )
            Stored(direction, row.nullableLong(4), manifest)
        }

    private fun active(direction: WifiDeliveryDirection, role: Role): Stored? =
        if (isLocalGeneration(direction, role)) stored(direction.bindingId, role)?.takeIf { it.direction == direction }
        else null

    private fun state(direction: WifiDeliveryDirection, role: Role) =
        requireNotNull(active(direction, role)) { "Unknown or obsolete delivery direction" }

    private fun Cursor.nullableLong(index: Int): Long? = if (isNull(index)) null else getLong(index)

    private fun readSender(direction: WifiDeliveryDirection): WifiDeliverySender {
        val stored = state(direction, Role.SEND)
        return WifiDeliverySender(direction, stored.acknowledged, stored.manifest)
    }

    private fun readReceiver(direction: WifiDeliveryDirection): WifiDeliveryReceiver =
        WifiDeliveryReceiver(direction, state(direction, Role.RECEIVE).manifest?.let(::WifiDeliveryReceipt))

    suspend fun sender(direction: WifiDeliveryDirection) = db.withTransaction { readSender(direction) }
    suspend fun receiver(direction: WifiDeliveryDirection) = db.withTransaction { readReceiver(direction) }

    private fun saveManifest(m: WifiDeliveryManifest, role: Role) {
        sql.execSQL(
            """UPDATE wifi_delivery SET transferId=?, fromSeq=?, throughSeq=?, digest=? WHERE binding=? AND role=?""",
            arrayOf<Any?>(m.transferId, m.fromExclusive, m.throughInclusive, m.sha256, m.direction.bindingId, role.name),
        )
    }

    /** The input is a local spool produced at the manifest's consistent snapshot cut. */
    suspend fun freeze(manifest: WifiDeliveryManifest, history: WifiJournalWindow, file: File) = db.withTransaction {
        val sender = readSender(manifest.direction)
        sender.freeze(manifest, history)
        if (sender.pending == manifest) return@withTransaction
        require(persistBody(manifest.direction, file) == manifest.sha256) { "Frozen body digest mismatch" }
        saveManifest(manifest, Role.SEND)
    }

    /** For the opt-in preference prototype. The writer owns the cut, row images and pending bytes together. */
    suspend fun preparePreferences(
        direction: WifiDeliveryDirection, directory: File, remote: WifiDeliveryReceiver? = null,
    ): WifiPreferencePreparation {
        require(direction.coverageVersion == PREFERENCE_COVERAGE)
        return prepare(direction, directory, remote)
    }

    suspend fun prepareWorkspaceOwners(
        direction: WifiDeliveryDirection, directory: File, remote: WifiDeliveryReceiver? = null,
    ): WifiPreferencePreparation {
        require(direction.coverageVersion == WorkspaceOwnerJournal.COVERAGE)
        return prepare(direction, directory, remote)
    }

    suspend fun prepareRecoverable(
        direction: WifiDeliveryDirection, directory: File, remote: WifiDeliveryReceiver, full: WifiRoomCheckpointSnapshot,
    ): WifiPreferencePreparation {
        require(direction.coverageVersion == RECOVERABLE_WORKSPACE_COVERAGE)
        return prepare(direction, directory, remote, full)
    }

    private suspend fun prepare(
        direction: WifiDeliveryDirection, directory: File, remote: WifiDeliveryReceiver?,
        full: WifiRoomCheckpointSnapshot? = null,
    ): WifiPreferencePreparation =
        db.withTransaction {
            val sender = readSender(direction)
            val ownerCoverage = direction.coverageVersion == WorkspaceOwnerJournal.COVERAGE || full != null
            val history = windowFor(direction)
            require(history.generation == direction.senderGeneration) { "Obsolete capture generation" }
            val pending = sender.pending
            val action = if (remote == null) {
                if (pending != null) return@withTransaction WifiPreferencePreparation.Ready(pending)
                sender.nextFreezeAction(history)
            } else {
                require(remote.direction == direction)
                val needsBody = pending != null && pending.transferId != remote.lastReceipt?.manifest?.transferId
                val available = needsBody && sql.query(
                    "SELECT 1 FROM wifi_delivery_body WHERE binding=? LIMIT 1", arrayOf(direction.bindingId),
                ).use { it.moveToFirst() }
                sender.nextAction(history, remote, available)
            }
            when (action) {
                WifiDeliveryAction.CONFIRM_PENDING -> WifiPreferencePreparation.Committed(requireNotNull(remote?.lastReceipt))
                WifiDeliveryAction.RESEND_FROZEN -> WifiPreferencePreparation.Ready(requireNotNull(pending))
                WifiDeliveryAction.RECEIPT_CONFLICT -> error("Conflicting committed delivery receipt")
                WifiDeliveryAction.CAUGHT_UP -> WifiPreferencePreparation.NoChanges
                WifiDeliveryAction.REQUIRE_DELETION_EVIDENCE -> WifiPreferencePreparation.DeletionEvidenceRequired
                WifiDeliveryAction.NEGOTIATE_NEW_EPOCH -> WifiPreferencePreparation.RebaselineRequired
                WifiDeliveryAction.FREEZE_BASELINE, WifiDeliveryAction.FREEZE_DELTA -> withWifiSnapshotSpool(directory) { file ->
                    val from = sender.acknowledgedThrough
                    if (full != null && from == null) return@withWifiSnapshotSpool freezeFull(sender, full, file)
                    try {
                        file.wifiSnapshotWriter().use { writer ->
                            if (ownerCoverage) {
                                WorkspaceOwnerJournal(sql).writeImages(history, from, writer, if (full != null) db else null)
                            } else WorkspacePreferenceJournal(sql).writeImages(history, from, writer)
                        }
                    } catch (limit: WorkspaceFullRequired) {
                        if (full == null) throw limit
                        return@withWifiSnapshotSpool freezeFull(sender, full, file)
                    }
                    val manifest = WifiDeliveryManifest(direction, UUID.randomUUID().toString(), from,
                        history.head, persistBody(direction, file))
                    sender.freeze(manifest, history)
                    saveManifest(manifest, Role.SEND)
                    WifiPreferencePreparation.Ready(manifest)
                }
            }
        }

    private fun windowFor(direction: WifiDeliveryDirection) = when (direction.coverageVersion) {
        PREFERENCE_COVERAGE -> WorkspacePreferenceJournal(sql).preferenceOnlyWindow()
        WorkspaceOwnerJournal.COVERAGE -> WorkspaceOwnerJournal(sql).window()
        RECOVERABLE_WORKSPACE_COVERAGE -> {
            check(sql.hasCaptureTable("day_checkpoint_changes")) { "Day capture is missing" }
            WorkspaceOwnerJournal(sql).window()
        }
        else -> error("Unsupported delivery coverage")
    }

    /** Called only after an authenticated rejection of the exact pending delta. */
    suspend fun replaceRejected(
        rejected: WifiDeliveryManifest, directory: File, full: WifiRoomCheckpointSnapshot,
    ): WifiDeliveryManifest = db.withTransaction {
        require(!rejected.isFullRoomImage && rejected.direction.coverageVersion == RECOVERABLE_WORKSPACE_COVERAGE)
        val sender = readSender(rejected.direction)
        require(sender.pending == rejected) { "Pending transfer changed before full recovery" }
        withWifiSnapshotSpool(directory) { freezeFull(sender, full, it).manifest }
    }

    private suspend fun freezeFull(
        sender: WifiDeliverySender, full: WifiRoomCheckpointSnapshot, file: File,
    ): WifiPreferencePreparation.Ready {
        val direction = sender.direction
        check(sql.inTransaction() && direction.coverageVersion == RECOVERABLE_WORKSPACE_COVERAGE)
        full.write(file) { it.requireExportableActivitySlots() }
        val cut = windowFor(direction)
        check(readSender(direction) == sender && cut.generation == direction.senderGeneration)
        val from = sender.acknowledgedThrough
        require((from ?: 0L) >= cut.lastUnprovenRemoval) { "Missing deletion evidence" }
        // Full images do not need retained after-images. They always cover the entire current cut.
        require(cut.head >= (sender.pending?.throughInclusive ?: 0L))
        clearBody(direction.bindingId)
        val manifest = WifiDeliveryManifest(direction, FULL_ROOM_PREFIX + UUID.randomUUID(), from, cut.head,
            persistBody(direction, file))
        saveManifest(manifest, Role.SEND)
        return WifiPreferencePreparation.Ready(manifest)
    }

    suspend fun rejectForFull(manifest: WifiDeliveryManifest) = db.withTransaction {
        require(readReceiver(manifest.direction).admit(manifest) is WifiDeliveryAdmission.Apply) {
            "Receiver changed before rejecting delta"
        }
        WorkspaceRejectionStore(sql).reject(manifest)
    }

    suspend fun confirmIdle(remote: WifiDeliveryReceiver) = db.withTransaction {
        val history = windowFor(remote.direction)
        check(history.generation == remote.direction.senderGeneration &&
            readSender(remote.direction).isCaughtUp(remote.direction, remote.appliedThrough, history.head)) {
            "Local preference checkpoint changed during round"
        }
    }

    private suspend fun persistBody(direction: WifiDeliveryDirection, file: File): String {
        var ordinal = 0
        return streamFile(file) { bytes, size ->
            sql.execSQL(
                "INSERT INTO wifi_delivery_body(binding,ordinal,bytes) VALUES (?,?,?)",
                arrayOf<Any?>(direction.bindingId, ordinal++, if (size == bytes.size) bytes else bytes.copyOf(size)),
            )
        }
    }

    /** Reconstruct into an owned spool before network I/O. A concurrent ACK cannot remove half the body. */
    suspend fun <T> withFrozenBody(manifest: WifiDeliveryManifest, directory: File, send: suspend (File) -> T): T =
        withWifiSnapshotSpool(directory) { spool ->
            check(!sql.inTransaction()) { "Frozen transfer must be sent outside the Room transaction" }
            db.withTransaction {
                require(readSender(manifest.direction).pending == manifest) { "No matching frozen transfer" }
                val hash = MessageDigest.getInstance("SHA-256")
                var total = 0L
                spool.outputStream().buffered().use { output ->
                    sql.query(
                        "SELECT bytes FROM wifi_delivery_body WHERE binding=? ORDER BY ordinal",
                        arrayOf(manifest.direction.bindingId),
                    ).use { rows ->
                        while (rows.moveToNext()) {
                            currentCoroutineContext().ensureActive()
                            val bytes = rows.getBlob(0)
                            total += bytes.size
                            requireWifiSnapshotSize(total)
                            hash.update(bytes)
                            output.write(bytes)
                        }
                    }
                }
                requireWifiSnapshotSize(total)
                check(hash.hex() == manifest.sha256) { "Stored body digest mismatch" }
            }
            send(spool)
        }

    internal suspend fun applyRoomDelta(file: File) = db.applyWorkspaceOwnerBody(file, includeDay = true)

    internal suspend fun applyWorkspaceOwners(file: File) = db.applyWorkspaceOwnerBody(file)

    suspend fun receiveWorkspaceOwners(
        manifest: WifiDeliveryManifest, incoming: File, directory: File,
    ): WifiDeliveryReceipt {
        require(manifest.direction.coverageVersion == WorkspaceOwnerJournal.COVERAGE)
        return receive(manifest, incoming, directory, ::applyWorkspaceOwners)
    }

    /** The exchange coordinator calls this outside a transaction. Only Room work belongs in apply. */
    suspend fun receive(
        manifest: WifiDeliveryManifest,
        incoming: File,
        directory: File,
        apply: suspend (File) -> Unit,
    ): WifiDeliveryReceipt = withWifiSnapshotSpool(directory) { verified ->
        check(!sql.inTransaction()) { "Receipt publication requires an outermost Room transaction" }
        val digest = withContext(Dispatchers.IO) {
            verified.outputStream().buffered().use { output ->
                streamFile(incoming) { bytes, size -> output.write(bytes, 0, size) }
            }
        }
        commitVerified(manifest, verified, digest, apply)
    }

    /** Own the network spool until commit so verification and promotion read the same file. */
    suspend fun receiveStream(
        manifest: WifiDeliveryManifest,
        directory: File,
        stage: suspend (File) -> Unit,
        apply: (suspend (File) -> Unit)?,
        full: WifiRoomCheckpointSnapshot? = null,
    ): WifiDeliveryReceipt = withWifiSnapshotSpool(directory) { spool ->
        check(!sql.inTransaction()) { "Receipt publication requires an outermost Room transaction" }
        stage(spool)
        val digest = withContext(Dispatchers.IO) { streamFile(spool) { _, _ -> } }
        commitVerified(manifest, spool, digest, apply, full)
    }

    private suspend fun commitVerified(
        manifest: WifiDeliveryManifest,
        verified: File,
        digest: String,
        apply: (suspend (File) -> Unit)?,
        full: WifiRoomCheckpointSnapshot? = null,
    ): WifiDeliveryReceipt {
        require(digest == manifest.sha256) { "Received body digest mismatch" }
        require(manifest.isFullRoomImage == (full != null))
        suspend fun commit(promote: suspend () -> Unit): WifiDeliveryReceipt =
            db.withTransaction {
                when (val admission = readReceiver(manifest.direction).admit(manifest)) {
                    is WifiDeliveryAdmission.Apply -> {
                        if (manifest.direction.coverageVersion == RECOVERABLE_WORKSPACE_COVERAGE) {
                            val rejected = WorkspaceRejectionStore(sql)
                            requireWorkspaceCoverage(!rejected.rejected(manifest)) { "Full recovery already requested" }
                            if (manifest.isFullRoomImage) rejected.clear(manifest.direction.bindingId)
                        }
                        promote()
                        if (manifest.isFullRoomImage) {
                            db.requireClosedSeries()
                            db.requireRetiredTaskMetadata()
                            db.requireRetiredThemeMetadata()
                        }
                        saveManifest(manifest, Role.RECEIVE)
                        requireNotNull(admission.next.lastReceipt)
                    }
                    is WifiDeliveryAdmission.Replay -> admission.receipt
                    is WifiDeliveryAdmission.Reject -> throw IllegalArgumentException("Rejected transfer: ${admission.reason}")
                }
            }
        val receipt = try {
            if (full != null) full.withPreparedMerge(verified, {
                db.requireCompatibleDayText(it)
                db.requireCompatibleSemanticIdentities(it)
            }, ::commit)
            else commit { requireNotNull(apply).invoke(verified) }
        } catch (review: WorkspaceReviewRequired) {
            WorkspaceLifecycleChoices(db).queue(review.conflicts)
            throw review
        }
        if (manifest.direction.coverageVersion >= WorkspaceOwnerJournal.COVERAGE) WorkspaceLifecycleChoices.changed()
        return receipt
    }

    suspend fun acknowledge(receipt: WifiDeliveryReceipt): Boolean = db.withTransaction {
        val direction = receipt.manifest.direction
        val current = active(direction, Role.SEND) ?: return@withTransaction false
        val sender = WifiDeliverySender(direction, current.acknowledged, current.manifest)
        val next = sender.acknowledge(receipt) ?: return@withTransaction false
        sql.execSQL(
            """UPDATE wifi_delivery SET acknowledged=?, transferId=NULL, fromSeq=NULL, throughSeq=NULL, digest=NULL
               WHERE binding=? AND role=?""",
            arrayOf<Any?>(next.acknowledgedThrough, direction.bindingId, Role.SEND.name),
        )
        clearBody(direction.bindingId)
        true
    }

    private suspend fun streamFile(file: File, consume: (ByteArray, Int) -> Unit): String {
        requireWifiSnapshotSize(file.length())
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                total += n
                requireWifiSnapshotSize(total)
                hash.update(buffer, 0, n)
                consume(buffer, n)
            }
            requireWifiSnapshotSize(total)
        }
        return hash.hex()
    }

    private fun MessageDigest.hex() = digest().joinToString("") { "%02x".format(it) }
}


/** NoChanges describes this sender's local preference cut, not the remote database. */
internal sealed interface WifiPreferencePreparation {
    data class Committed(val receipt: WifiDeliveryReceipt) : WifiPreferencePreparation
    data class Ready(val manifest: WifiDeliveryManifest) : WifiPreferencePreparation
    object NoChanges : WifiPreferencePreparation
    object RebaselineRequired : WifiPreferencePreparation
    object DeletionEvidenceRequired : WifiPreferencePreparation
}
