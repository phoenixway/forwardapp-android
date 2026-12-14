package com.romankozak.forwardappmobile.core.sync

import com.google.gson.stream.JsonWriter
import com.romankozak.forwardappmobile.core.data.models.sync.mappers.toCanonicalEntity
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayThemeSnapshot
import com.romankozak.forwardappmobile.data.planning.day.DATED_THEME
import com.romankozak.forwardappmobile.data.planning.day.canonicalDayThemeCommitmentId
import com.romankozak.forwardappmobile.data.planning.day.captureDatedThemes
import com.romankozak.forwardappmobile.data.planning.day.initialThemeCommitment
import com.romankozak.forwardappmobile.data.planning.toPlanningCommitmentEntity
import com.romankozak.forwardappmobile.data.planning.toPlanningScopeStrict
import com.romankozak.forwardappmobile.data.planning.toTransportSnapshot
import com.romankozak.forwardappmobile.data.recurrence.verifiedRecurrenceDay
import com.romankozak.forwardappmobile.database.AppDatabase
import com.romankozak.forwardappmobile.shared.core.domain.planning.PlanningCommitmentId
import com.romankozak.forwardappmobile.shared.core.domain.planning.PlanningScopeKind
import com.romankozak.forwardappmobile.shared.core.domain.planning.PlanningScopeLifecycle
import com.romankozak.forwardappmobile.shared.core.models.day.canonicalDayThemeId

private fun ThemeState.creationProof() = dayFingerprint(listOf(theme, member.toTransportSnapshot()))

// Check the date and exact participation, never infer the origin from the
// closest preceding Day. The source's current budget need not equal the rule.
private suspend fun AppDatabase.datedPair(item: DayThemeSnapshot, source: String): ThemeState {
    require(item.id == canonicalDayThemeId(item.dayPlanId, item.themeId) && item.version == 1L &&
        item.createdAt == 0L && item.updatedAt >= 0 && item.syncedAt == null &&
        item.budgetPercent in 0..100 && !item.isDeleted && item.isActive)
    val target = verifiedRecurrenceDay(item.dayPlanId)
    val scope = planningDao().getScope(item.dayPlanId)?.toPlanningScopeStrict()
    requireWorkspaceCoverage(target != null && scope != null && !scope.isDeleted && scope.kind == PlanningScopeKind.DAY &&
        scope.lifecycle in setOf(PlanningScopeLifecycle.DRAFT, PlanningScopeLifecycle.ACTIVE) &&
        dayPlanDao().getPlanById(item.dayPlanId)?.isDeleted == false) { "Unavailable theme carry Day" }
    val origin = planningDao().getCommitment(source) ?: throw WorkspaceFullRequired("Missing theme carry origin")
    val prior = themeState(canonicalDayThemeId(origin.scopeId, item.themeId))
    val date = verifiedRecurrenceDay(origin.scopeId)
    requireWorkspaceCoverage(prior.member.id.value == source && date != null && date.start < requireNotNull(target).start) {
        "Unproven theme carry origin"
    }
    return ThemeState(item, item.initialThemeCommitment(prior.member.orientationId, prior.member.id))
}

// A switch and its newly prepared Day can arrive in either order. Check the
// original defaults after the complete packet, before publishing a receipt.
private suspend fun AppDatabase.checkDatedRule(initial: ThemeState) {
    val item = initial.theme
    val start = requireNotNull(verifiedRecurrenceDay(item.dayPlanId)).start
    val rule = checkpointDefinition(item.themeId).carryRule?.before(start)
        ?: throw WorkspaceFullRequired("Missing dated theme rule")
    val source = canonicalDayThemeCommitmentId(canonicalDayThemeId(rule.sourceDayPlanId, item.themeId))
    requireWorkspaceCoverage(rule.enabled && rule.budgetPercent == item.budgetPercent && rule.order == item.order &&
        source.value == initial.member.provenance.sourceId &&
        verifiedRecurrenceDay(rule.sourceDayPlanId)?.start == rule.afterDayStartMillis) {
        "Different dated theme rule"
    }
}

internal suspend fun AppDatabase.writeDatedTheme(id: String, after: Long, json: JsonWriter) {
    val current = themeState(id, allowRetired = true)
    // Recover the first pair even when a later user edit in this same
    // suffix has already advanced the local order or budget.
    val (item, source) = openHelper.writableDatabase.query("""SELECT carrySource,priorThemeBudget,priorOrder,
        max(updatedAt),sum(themeCandidate='day_themes'),sum(themeCandidate='planning_commitments'),
        sum(themeCandidate='member_clock')
        FROM day_checkpoint_changes WHERE sequence>? AND family=? AND rowId=?
        GROUP BY carrySource,priorThemeBudget,priorOrder""", arrayOf<Any?>(after, DATED_THEME, id)).use { rows ->
        requireWorkspaceCoverage(rows.count == 1 && rows.moveToFirst() && rows.getInt(4) + rows.getInt(6) > 0 &&
            rows.getInt(4) == rows.getInt(5)) { "Incomplete dated theme capture" }
        current.theme.copy(isActive = true, isDeleted = false, budgetPercent = rows.getInt(1), order = rows.getLong(2),
            updatedAt = rows.getLong(3), version = 1L) to rows.getString(0)
    }
    val initial = datedPair(item, source)
    requireWorkspaceCoverage(current.member.provenance == initial.member.provenance &&
        (current.theme.version > 1 || current.theme == item) &&
        (current.member.version > 1 || current.member == initial.member)) { "Different carried theme creation" }
    checkDatedRule(initial)
    json.beginObject().name("family").value(DATED_THEME).name("id").value(id)
        .name("carrySource").value(source).name("previous").beginArray().nullValue().endArray()
    json.writeCheckpointImage(item, initial.creationProof(), "result")
}

internal class DatedThemeAdmission(private val db: AppDatabase) {
    private val pending = mutableListOf<ThemeState>()

    suspend fun accept(row: Map<String, Any?>, id: String): String {
        val source = row.required<String>("carrySource")
        val item = (row - "carrySource").checkpointImage(DayThemeSnapshot::class.java, "result")
        require(item.id == id && row.required<Set<*>>("previous") == setOf(null))
        val initial = db.datedPair(item, source)
        require(row.required<String>("result") == initial.creationProof()) { "Different dated theme pair" }
        val dao = db.canonicalDayThemeDao()
        val local = dao.getDayThemeById(id)
        val member = db.planningDao().getCommitment(initial.member.id.value)
        requireWorkspaceCoverage((local == null) == (member == null) &&
            local?.isDeleted != true && member?.isDeleted != true) { "Retired or incomplete local Day theme" }
        pending.add(initial)
        val memberClockOnly = local != null && local.version > 1
        if (local != null) {
            val current = db.themeState(id)
            requireWorkspaceCoverage(current.member.provenance == initial.member.provenance &&
                current.theme.createdAt == 0L && current.member.createdAt == 0L) { "Different local theme origin" }
            // Never overwrite a later local edit with initial defaults.
            if (current.member.version > 1) return item.dayPlanId
            require(current.memberDigest() == initial.memberDigest()) { "Conflicting initial theme participation" }
            if (!memberClockOnly) {
                require(current.themeDigest() == initial.themeDigest()) { "Conflicting initial Day theme" }
                requireWorkspaceCoverage(current.member.updatedAt == local.updatedAt) { "Split theme carry clocks" }
            }
            val clock = current.member.updatedAt ?: throw WorkspaceFullRequired("Missing initial theme clock")
            if (clock >= item.updatedAt) return item.dayPlanId
        }
        db.captureDatedThemes(listOf(item), mapOf(id to PlanningCommitmentId(source)), memberClockOnly) {
            db.planningDao().upsertCommitment(initial.member.toPlanningCommitmentEntity())
            if (!memberClockOnly) dao.upsertDayThemes(listOf(item.toCanonicalEntity()))
        }
        val saved = db.themeState(id)
        check(saved.member == initial.member)
        if (memberClockOnly) check(dao.getDayThemeById(id) == local) else check(saved.theme == item)
        return item.dayPlanId
    }

    suspend fun finish() {
        for (initial in pending) db.checkDatedRule(initial)
    }
}
