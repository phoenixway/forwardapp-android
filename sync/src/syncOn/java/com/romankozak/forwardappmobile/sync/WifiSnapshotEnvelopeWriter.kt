package com.romankozak.forwardappmobile.sync

import com.google.gson.ExclusionStrategy
import com.google.gson.FieldAttributes
import com.google.gson.Gson
import com.google.gson.TypeAdapter
import com.google.gson.annotations.SerializedName
import com.google.gson.stream.JsonWriter
import com.romankozak.forwardappmobile.core.data.models.sync.ForwardingJsonWriter
import com.romankozak.forwardappmobile.core.data.models.sync.FullAppBackup
import com.romankozak.forwardappmobile.core.data.models.sync.SettingsContent
import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayFocusItemSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayPlanSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayTaskSnapshot
import com.romankozak.forwardappmobile.sync.datasource.WifiDaySnapshotRows
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import java.io.Writer

private const val DAY_PLANS = "dayPlans"
private const val DAY_FOCUS_ITEMS = "dayFocusItems"
private const val DAY_TASKS = "dayTasks"
private val pagedDayFields = setOf(DAY_PLANS, DAY_FOCUS_ITEMS, DAY_TASKS)

internal class WifiSnapshotEnvelopeWriter(gson: Gson) {
    private val wireGson = gson.newBuilder().addSerializationExclusionStrategy(object : ExclusionStrategy {
        override fun shouldSkipClass(clazz: Class<*>): Boolean = false

        override fun shouldSkipField(field: FieldAttributes): Boolean =
            field.declaringClass == SnapshotBundle::class.java &&
                field.getAnnotation(SerializedName::class.java)?.value in pagedDayFields
    }).create()
    private val settingsAdapter = wireGson.getAdapter(SettingsContent::class.java)
    private val snapshotAdapter = wireGson.getAdapter(SnapshotBundle::class.java)
    private val planAdapter = wireGson.getAdapter(DayPlanSnapshot::class.java)
    private val focusAdapter = wireGson.getAdapter(DayFocusItemSnapshot::class.java)
    private val taskAdapter = wireGson.getAdapter(DayTaskSnapshot::class.java)

    suspend fun write(
        output: Writer,
        settings: SettingsContent,
        readSnapshot: suspend (suspend (SnapshotBundle, WifiDaySnapshotRows) -> Unit) -> Unit,
    ) {
        val metadata = FullAppBackup()
        wireGson.newJsonWriter(output).use { writer ->
            writer.beginObject()
            writer.name("backupSchemaVersion").value(metadata.backupSchemaVersion)
            writer.name("exportedAt").value(metadata.exportedAt)
            writer.name("settings")
            settingsAdapter.write(writer, settings)
            writer.name("snapshotBundle")
            readSnapshot { base, day ->
                val openSnapshot = OpenSnapshotObjectWriter(writer)
                snapshotAdapter.write(openSnapshot, base.copy(contexts = emptyList()))
                check(openSnapshot.rootEnded) { "Wi-Fi snapshot adapter did not write a complete object" }
                writer.writeRows(DAY_PLANS, day.plans, planAdapter)
                writer.writeRows(DAY_FOCUS_ITEMS, day.focusItems, focusAdapter)
                writer.writeRows(DAY_TASKS, day.tasks, taskAdapter)
                writer.endObject()
            }
            writer.endObject()
        }
    }

    private suspend fun <T> JsonWriter.writeRows(name: String, rows: Flow<T>, adapter: TypeAdapter<T>) {
        name(name).beginArray()
        rows.collect { adapter.write(this, it) }
        endArray()
    }
}

/** The existing adapter emits the base object and conversion markers. Leave its root open for paged rows. */
private class OpenSnapshotObjectWriter(target: JsonWriter) : ForwardingJsonWriter(target) {
    private var objectDepth = 0
    var rootEnded = false
        private set

    override fun beginObject(): JsonWriter {
        check(!rootEnded)
        objectDepth++
        return super.beginObject()
    }

    override fun name(name: String): JsonWriter {
        check(objectDepth != 1 || name !in pagedDayFields) { "Paged Day field included in base snapshot" }
        return super.name(name)
    }

    override fun endObject(): JsonWriter {
        check(objectDepth > 0)
        objectDepth--
        if (objectDepth > 0) return super.endObject()
        rootEnded = true
        return this
    }
}
