package com.romankozak.forwardappmobile.core.sync

import com.google.gson.annotations.SerializedName
import com.google.gson.stream.JsonWriter
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.ManagedSubjectEntity
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationEntity
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.data.orientation.LegacySubjectUuid
import com.romankozak.forwardappmobile.data.orientation.requireLiveThemeSubjectId
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.shared.core.models.orientation.LegacyOrientationSourceType
import com.romankozak.forwardappmobile.shared.core.models.orientation.LegacySubjectRef

private data class ThemeTextImage(
    @SerializedName("subjectId") val subjectId: String,
    @SerializedName("title") val title: String,
    @SerializedName("description") val description: String?,
    @SerializedName("version") val version: Long,
    @SerializedName("updatedAt") val updatedAt: Long,
)

private fun ManagedSubjectEntity.textDigest() =
    dayFingerprint(listOf(id, createdAt, subjectType, title, description, version))

private suspend fun AppDatabase.themeSubject(definition: String): ManagedSubjectEntity {
    val expected = LegacySubjectUuid.resolve(LegacySubjectRef(LegacyOrientationSourceType.THEME_DEFINITION, definition))
    val sql = openHelper.writableDatabase
    val valid = sql.query("""SELECT 1 FROM managed_subjects s WHERE s.id=? AND
        length(CAST(s.title AS BLOB))+coalesce(length(CAST(s.description AS BLOB)),0)<=$DAY_TEXT_BYTES
        AND NOT EXISTS(SELECT 1 FROM managed_subject_conversions WHERE subjectId=s.id)""",
        arrayOf(expected)).use { it.moveToFirst() }
    requireWorkspaceCoverage(valid && canonicalDayThemeDao().hasLiveThemeDefinition(definition)) {
        "Unavailable Day theme text owner"
    }
    val dao = orientationDao()
    val id = try {
        dao.requireLiveThemeSubjectId(definition)
    } catch (_: IllegalArgumentException) {
        throw WorkspaceFullRequired("Missing live Day theme mapping")
    }
    requireWorkspaceCoverage(id == expected) { "Different Day theme identity" }
    return requireNotNull(dao.getManagedSubject(id)).copy(syncedAt = null)
}

internal suspend fun AppDatabase.writeThemeText(id: String, after: Long, json: JsonWriter) {
    val subject = themeSubject(id)
    requireWorkspaceCoverage(subject.title.isNotBlank()) { "Blank theme title" }
    json.beginObject().name("family").value(THEME_TEXT).name("id").value(id)
    val seen = mutableSetOf<String>()
    json.name("previous").beginArray()
    openHelper.writableDatabase.query("""SELECT themeSubjectId,title,notes,version FROM day_checkpoint_changes
        WHERE family=? AND rowId=? AND sequence>? ORDER BY sequence""", arrayOf<Any?>(THEME_TEXT, id, after)).use { rows ->
        while (rows.moveToNext()) {
            requireWorkspaceCoverage(subject.id == rows.getString(0)) { "Theme text mapping changed" }
            val prior = subject.copy(title = rows.getString(1), description = rows.getString(2), version = rows.getLong(3))
            val digest = prior.textDigest()
            if (seen.add(digest)) json.value(digest)
        }
    }
    json.endArray()
    json.writeCheckpointImage(ThemeTextImage(subject.id, subject.title, subject.description, subject.version,
        subject.updatedAt), subject.textDigest(), "result")
}

internal class ThemeTextAdmission(private val db: AppDatabase, private val links: WorkspaceLinkCheckpoint) {
    private val deferred = mutableSetOf<String>()

    // Workspace branches precede Day edits in the stream. A newer mapped
    // subject must wait for predecessor evidence before either branch writes.
    fun deferWorkspaceText(old: ManagedSubjectEntity, row: ManagedSubjectEntity,
        oldOrientation: OrientationEntity?, orientation: OrientationEntity?): Boolean {
        if (orientation?.kind != "THEME") return false
        val mapped = db.openHelper.writableDatabase.query("""SELECT 1 FROM legacy_subject_mappings
            WHERE subjectId=? AND sourceType='THEME_DEFINITION'""", arrayOf(row.id)).use { it.moveToFirst() }
        if (!mapped) return false
        requireWorkspaceCoverage(oldOrientation == orientation) { "Theme lifecycle requires full exchange" }
        if (row.version == old.version) {
            require(row.textDigest() == old.textDigest()) { "Conflicting Day theme text" }
        }
        if (row.version > old.version || row.version == old.version && row.updatedAt > old.updatedAt) {
            requireWorkspaceCoverage(deferred.size < 256) { "Large theme text closure" }
            deferred.add(row.id)
        }
        return true
    }

    suspend fun accept(row: Map<String, Any?>, id: String) {
        val image = row.checkpointImage(ThemeTextImage::class.java, "result")
        val old = db.themeSubject(id)
        require(image.subjectId == old.id && image.title.isNotBlank() &&
            image.title.toByteArray().size + image.description.orEmpty().toByteArray().size <= DAY_TEXT_BYTES)
        val incoming = old.copy(title = image.title, description = image.description,
            version = image.version, updatedAt = image.updatedAt)
        val result = incoming.textDigest()
        require(result == row.required<String>("result")) { "Incomplete Day theme text" }
        val dao = db.orientationDao()
        links.claimSubject(old.id, arrayOf(incoming, dao.getOrientation(old.id), null))
        deferred.remove(old.id)
        if (result != old.textDigest()) {
            require(incoming.version > old.version && old.textDigest() in row.required<Set<*>>("previous")) {
                "Conflicting Day theme text"
            }
        }
        if (incoming.version > old.version || incoming.updatedAt > old.updatedAt) {
            dao.upsertManagedSubjects(listOf(incoming))
        }
        db.canonicalDayThemeDao().projectThemeCommonFields(id, incoming.title, incoming.description.orEmpty(), false)
    }

    fun finish() {
        requireWorkspaceCoverage(deferred.isEmpty()) { "Missing Workspace theme text evidence" }
    }
}

// Full recovery must not settle a tied text conflict by comparing device clocks.
internal fun AppDatabase.requireCompatibleThemeText(snapshot: SnapshotBundle) {
    val sql = openHelper.writableDatabase
    for (batch in snapshot.managedSubjects.orEmpty().asSequence().filterNot { it.isDeleted }.chunked(64)) {
        val incoming = batch.associateBy { it.id }
        val keys = incoming.keys.joinToString { "?" }
        sql.query("""SELECT s.id,s.title,s.description,s.version FROM managed_subjects s
            JOIN legacy_subject_mappings m ON m.subjectId=s.id
            WHERE m.sourceType='THEME_DEFINITION' AND m.state='CUT_OVER' AND m.isDeleted=0
            AND s.isDeleted=0 AND s.id IN ($keys)""", incoming.keys.toTypedArray()).use { rows ->
            while (rows.moveToNext()) {
                val next = incoming.getValue(rows.getString(0))
                if (next.version == rows.getLong(3)) {
                    require(next.title == rows.getString(1) && next.description == rows.getString(2)) {
                        "Conflicting Day theme text"
                    }
                }
            }
        }
    }
}
