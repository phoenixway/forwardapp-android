package com.romankozak.forwardappmobile.shared.core.domain.recurrence

import com.romankozak.forwardappmobile.shared.core.models.recurrence.LocalDayKey
import com.romankozak.forwardappmobile.shared.core.models.recurrence.RecurringTaskRealizesDefaults
import com.romankozak.forwardappmobile.shared.core.models.recurrence.RecurringTaskTemplate

fun RecurringTaskTemplate.realizesOn(dayKey: LocalDayKey): RecurringTaskRealizesDefaults? =
    realizesChanges.keys.asSequence().filter { it <= dayKey }.maxOrNull()?.let(realizesChanges::get) ?: realizesDefaults

/** Apply a single edit across later full replacements without losing unrelated selections. */
fun RecurringTaskTemplate.changeRealizesFrom(
    day: LocalDayKey,
    change: (RecurringTaskRealizesDefaults) -> RecurringTaskRealizesDefaults,
): RecurringTaskTemplate {
    val atDay = realizesOn(day) ?: RecurringTaskRealizesDefaults()
    val changes = realizesChanges.mapValues { (key, value) -> if (key > day) change(value) else value }
    return copy(realizesChanges = changes + (day to change(atDay)))
}
