package com.romankozak.forwardappmobile.core.sync

import com.google.gson.GsonBuilder
import com.google.gson.Strictness
import com.google.gson.stream.JsonWriter

private val imageFields = setOf("family", "id", "previous", "image")
internal val checkpointFields = imageFields + setOf("series", "endpoints")
private val gson = GsonBuilder().setStrictness(Strictness.STRICT).create()
private const val MAX_IMAGE_BYTES = 32768

internal fun JsonWriter.writeCheckpointImage(image: Any, proof: String?, key: String = "series") {
    val wire = gson.toJson(image)
    requireWorkspaceCoverage(wire.toByteArray().size <= MAX_IMAGE_BYTES) { "Large checkpoint image" }
    name("image").value(wire).name(key).value(proof).endObject()
}

internal fun <T> Map<String, Any?>.checkpointImage(type: Class<T>, key: String = "series"): T {
    require(keys == imageFields + key)
    val wire = required<String>("image")
    require(wire.toByteArray().size <= MAX_IMAGE_BYTES)
    val decoded = gson.fromJson(wire, type)
    require(gson.toJson(decoded) == wire) { "Non-canonical checkpoint image" }
    return decoded
}
