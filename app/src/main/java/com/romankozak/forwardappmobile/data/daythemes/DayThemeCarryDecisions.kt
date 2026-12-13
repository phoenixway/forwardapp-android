package com.romankozak.forwardappmobile.data.daythemes

import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayThemeCarryDecision
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayThemeCarryRule
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.ThemeDefinitionSnapshot

/** A switch replaces defaults from its own Day onward. It never changes prior Days. */
internal fun ThemeDefinitionSnapshot?.decideCarry(decision: DayThemeCarryDecision): DayThemeCarryRule {
    val previous = this?.carryRule
    return DayThemeCarryRule(
        legacyEnabled = previous?.legacyEnabled ?: this?.carryForward ?: false,
        decisions = previous?.decisions.orEmpty().filter {
            it.afterDayStartMillis < decision.afterDayStartMillis
        } + decision,
    )
}
