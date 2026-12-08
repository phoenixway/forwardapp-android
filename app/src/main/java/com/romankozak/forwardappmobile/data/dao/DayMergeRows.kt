package com.romankozak.forwardappmobile.data.dao

/** The identity check includes tombstones and does not need task text or link payloads. */
data class DayRecurrenceMergeIdentity(
    val id: String,
    val dayPlanId: String,
    val recurrenceSeriesId: String,
    val recurrenceOccurrenceDayKey: String,
)

data class LegacyDayFocusMergeIdentity(val id: String, val dayPlanId: String, val recurringKey: String)

data class DayFocusMergeRevision(val id: String, val version: Long, val updatedAt: Long?, val isDeleted: Boolean)
