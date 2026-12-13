package com.romankozak.forwardappmobile.features.daymanagement.ui.daythemes

import androidx.room.withTransaction
import com.romankozak.forwardappmobile.data.planning.day.captureDatedThemes
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalEntity
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayThemeSnapshot
import com.romankozak.forwardappmobile.data.dao.CanonicalDayThemeDao
import com.romankozak.forwardappmobile.data.orientation.ThemeOrientationBridge
import com.romankozak.forwardappmobile.data.planning.day.CanonicalDayThemePlanningAdapter
import com.romankozak.forwardappmobile.data.planning.day.canonicalDayThemeCommitmentId
import com.romankozak.forwardappmobile.data.planning.toPlanningScopeStrict
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.shared.core.domain.planning.*
import com.romankozak.forwardappmobile.shared.core.models.day.canonicalDayThemeId
import java.util.Calendar
import com.romankozak.forwardappmobile.data.planning.day.PersonalPlanningDay
import com.romankozak.forwardappmobile.data.planning.day.verifyPersonalPlanningDay

/** Materialize only into an opened current/future DAY; browsing history never backfills it. */
internal suspend fun carryForwardDayThemes(
    db: AppDatabase,
    dao: CanonicalDayThemeDao,
    bridge: ThemeOrientationBridge,
    planning: CanonicalDayThemePlanningAdapter,
    dayPlanId: String,
    now: Long = System.currentTimeMillis(),
): Int = db.withTransaction {
    val scopes = db.planningDao().getAllScopes().associate { it.id to it.toPlanningScopeStrict() }
    val target = scopes[dayPlanId] ?: return@withTransaction 0
    if (target.isDeleted || target.kind != PlanningScopeKind.DAY ||
        target.lifecycle !in setOf(PlanningScopeLifecycle.DRAFT, PlanningScopeLifecycle.ACTIVE)) return@withTransaction 0
    val extensions = db.dayPlanningScopeExtensionDao().getAll().filterNot { it.isDeleted }
    val targetDay = extensions.singleOrNull { it.scopeId == dayPlanId } ?: return@withTransaction 0
    val calendarKey = verifyPersonalPlanningDay(dayPlanId, targetDay.calendarDayStartMillis, targetDay.localDate, targetDay.timeZoneId)
    val today = calendarKey?.let { PersonalPlanningDay.at(now, it.zone).start } ?: Calendar.getInstance().apply {
        timeInMillis = now; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    if (targetDay.calendarDayStartMillis < today) return@withTransaction 0
    // Closest prior DAY, not the last day with themes: an intentionally empty day stops the chain.
    val previous = extensions.filter { extension ->
        extension.calendarDayStartMillis < targetDay.calendarDayStartMillis &&
            scopes[extension.scopeId]?.let { !it.isDeleted && it.kind == PlanningScopeKind.DAY } == true
    }.maxWithOrNull(compareBy({ it.calendarDayStartMillis }, { it.scopeId }))
    val definitions = bridge.projectCanonicalDefinitions(dao.getAllThemeDefinitionsSync()).map { it.toCanonicalSnapshot() }.associateBy { it.id }
    val origins = previous?.let { planning.getDayThemeCommitments(it.scopeId).associateBy { row -> row.id } }.orEmpty()
    val previousRows = previous?.let {
        planning.applyCanonicalProjection(
            dao.getDayThemesForDay(it.scopeId).map { row -> row.toCanonicalSnapshot() }, origins.values.toList(),
        )
    }.orEmpty()
    val existing = dao.getDayThemesForDay(dayPlanId).map { it.toCanonicalSnapshot() }
    val existingIds = existing.mapTo(hashSetOf()) { it.id }
    var order = planning.applyCanonicalProjection(existing, planning.getDayThemeCommitments(dayPlanId))
        .filterNot { it.isDeleted }.maxOfOrNull { it.order } ?: -1L
    val creationBaseline = if (calendarKey != null) 0L else now
    val lineage = linkedMapOf<String, PlanningCommitmentId>()
    val additions = previousRows.filter { row ->
        !row.isDeleted && row.isActive && definitions[row.themeId]?.let { !it.isDeleted && !it.archived && (it.carryRule?.let { rule -> rule.before(targetDay.calendarDayStartMillis) == null && rule.legacyEnabled } ?: it.carryForward) } == true
    }.sortedWith(compareBy({ it.order }, { it.id })).mapNotNull { source ->
        val id = canonicalDayThemeId(dayPlanId, source.themeId)
        if (id in existingIds) return@mapNotNull null // Including tombstones: never resurrect.
        require(db.planningDao().getCommitment(canonicalDayThemeCommitmentId(id).value) == null) {
            "Day theme participation exists without its domain row"
        }
        lineage[id] = origins.getValue(canonicalDayThemeCommitmentId(source.id)).id
        DayThemeSnapshot(id, source.themeId, dayPlanId, source.budgetPercent, ++order, true, creationBaseline, now, null, 1, false)
    }
    val ruleOrigins = linkedMapOf<String, PlanningCommitmentId>()
    val ruleAdditions = definitions.values.mapNotNull { definition ->
        val rule = definition.carryRule?.before(targetDay.calendarDayStartMillis) ?: return@mapNotNull null
        val id = canonicalDayThemeId(dayPlanId, definition.id)
        if (definition.isDeleted || definition.archived || !rule.enabled || id in existingIds) return@mapNotNull null
        val originScope = extensions.singleOrNull { it.scopeId == rule.sourceDayPlanId }
            ?: return@mapNotNull null
        require(originScope.calendarDayStartMillis == rule.afterDayStartMillis) { "Day theme carry rule has a mismatched source date" }
        val originId = canonicalDayThemeCommitmentId(canonicalDayThemeId(rule.sourceDayPlanId, definition.id))
        if (db.planningDao().getCommitment(originId.value) == null) return@mapNotNull null
        ruleOrigins[id] = originId
        DayThemeSnapshot(id, definition.id, dayPlanId, rule.budgetPercent, rule.order, true, creationBaseline, now, null, 1, false)
    }
    if (ruleAdditions.isNotEmpty()) {
        db.captureDatedThemes(ruleAdditions, ruleOrigins) {
            planning.applyProjectionChanges(ruleAdditions, carriedFrom = ruleOrigins, policyMaterialization = true)
            dao.upsertDayThemes(ruleAdditions.map { it.toCanonicalEntity() })
        }
    }
    if (additions.isNotEmpty()) {
        planning.applyProjectionChanges(additions, carriedFrom = lineage)
        dao.upsertDayThemes(additions.map { it.toCanonicalEntity() })
    }
    additions.size + ruleAdditions.size
}
