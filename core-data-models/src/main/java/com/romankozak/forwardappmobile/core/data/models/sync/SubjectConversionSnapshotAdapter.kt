package com.romankozak.forwardappmobile.core.data.models.sync

import com.google.gson.*
import com.google.gson.reflect.TypeToken
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonWriter

/**
 * Conversion-aware wire generation, independent of H1/Planning versions.
 * Older SnapshotBundle decoders require an integer snapshotVersion and therefore
 * reject this token before they can discard history or selectively import rows.
 */
class SubjectConversionSnapshotAdapter : TypeAdapterFactory {
    override fun <T> create(gson: Gson, type: TypeToken<T>): TypeAdapter<T>? {
        if (type.rawType != SnapshotBundle::class.java) return null
        val delegate = gson.getDelegateAdapter(this, type)
        val trees = gson.getAdapter(JsonElement::class.java)
        return object : TypeAdapter<T>() {
            override fun write(out: JsonWriter, value: T?) {
                if (value == null) { out.nullValue(); return }
                val conversions = (value as SnapshotBundle).managedSubjectConversions.orEmpty()
                if (conversions.isEmpty()) {
                    delegate.write(out, value)
                    return
                }
                val generation = when {
                    conversions.any { it.formatVersion == 4 } -> MAPPED_QUEST_GENERATION
                    conversions.any { it.formatVersion == 2 } -> KIND_GENERATION
                    else -> GENERATION
                }
                val writer = SubjectConversionGenerationWriter(out, generation)
                delegate.write(writer, value)
                check(writer.emittedVersion) { "Snapshot export did not include the base version" }
            }

            override fun read(input: JsonReader): T? {
                val tree = trees.read(input)
                if (tree == null || tree.isJsonNull) return null
                val root = tree.asJsonObject
                val version = root.get("snapshotVersion") ?: root.get("version")
                val marker = version?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
                val facts = root.get("managedSubjectConversions")
                val history = facts?.takeIf { it.isJsonArray }?.asJsonArray
                val formats = history?.let { rows ->
                    if (marker == GENERATION || marker == KIND_GENERATION) {
                        rows.mapNotNullTo(hashSetOf()) { it.asJsonObject.get("formatVersion")?.asInt }
                    } else emptySet()
                }.orEmpty()
                require(facts == null || facts.isJsonNull || history != null) {
                    "Conversion history must be an array"
                }
                val base = validateSubjectConversionGeneration(
                    marker, root.get("canonicalSnapshotBaseVersion"), history != null,
                    (history?.size() ?: 0) > 0, formats,
                )
                if (base != null) {
                    root.addProperty("snapshotVersion", base)
                    root.remove("version")
                    root.remove("canonicalSnapshotBaseVersion")
                }
                return delegate.fromJsonTree(root)
            }
        }
    }

    companion object {
        const val GENERATION = "semantic-subject-conversion/1"
        const val KIND_GENERATION = "semantic-subject-conversion/2"
        const val MAPPED_QUEST_GENERATION = "semantic-subject-conversion/3"
    }
}

/** Shared by the DOM adapter and repeatable file input's streaming wire check. */
fun validateSubjectConversionGeneration(
    marker: String?,
    baseVersion: JsonElement?,
    historyPresent: Boolean,
    historyNonEmpty: Boolean,
    conversionFormats: Set<Int>,
): Int? {
    if (marker in setOf(
            SubjectConversionSnapshotAdapter.GENERATION,
            SubjectConversionSnapshotAdapter.KIND_GENERATION,
            SubjectConversionSnapshotAdapter.MAPPED_QUEST_GENERATION,
        )) {
        require(historyPresent) { "Conversion generation requires explicit history" }
        if (marker == SubjectConversionSnapshotAdapter.GENERATION) {
            require(conversionFormats.none { it == 2 || it == 4 }) { "Kind changes require newer conversion generation" }
        }
        if (marker == SubjectConversionSnapshotAdapter.KIND_GENERATION) {
            require(4 !in conversionFormats) { "Mapped Quest changes require conversion generation 3" }
        }
        val base = requireNotNull(baseVersion) { "Missing base snapshot version" }
        require(base.isJsonPrimitive && base.asJsonPrimitive.isNumber && base.asString in setOf("1", "2")) {
            "Unsupported base snapshot version"
        }
        return base.asInt
    }
    require(marker == null || !marker.startsWith("semantic-subject-conversion/")) { "Unsupported semantic conversion generation" }
    require(!historyNonEmpty) { "Conversion history requires conversion-aware wire generation" }
    return null
}

/** Do not let a desktop subset adapter silently discard this Android canonical generation. */
fun Gson.decodeCanonicalSnapshotRoot(root: JsonObject): SnapshotBundle? {
    val version = root.get("snapshotVersion") ?: root.get("version")
    val marked = version?.let { it.isJsonPrimitive && it.asJsonPrimitive.isString && it.asString.startsWith("semantic-subject-conversion/") } == true
    return if (marked || root.has("snapshotVersion") || root.has("managedSubjectConversions")) fromJson(root, SnapshotBundle::class.java) else null
}
