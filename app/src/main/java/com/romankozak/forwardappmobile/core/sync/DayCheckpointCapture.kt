package com.romankozak.forwardappmobile.core.sync

import androidx.sqlite.db.SupportSQLiteDatabase

// Only the explicitly negotiated prototype installs these triggers. Capture is local
// transport state, never a new owner of Day, Planning, recurrence or Realizes data.
private val dayCheckpointTables = listOf(
    "day_plans", "day_tasks", "day_focus_items", "daily_metrics",
    "theme_definitions", "day_themes", "day_theme_assignment_documents", "canonical_recurring_series",
    "planning_scopes", "planning_commitments", "planning_references", "planning_commitment_relations",
    "day_planning_scope_extensions", "tactical_planning_scope_extensions", "strategic_planning_scope_extensions",
)

// These semantic tables share the bounded journal. Only the initial assessment
// pair of a verified theme creation can be represented by a Day delta.
private const val ASSESSMENTS = "orientation_assessments"
private const val REVISIONS = "orientation_assessment_revisions"
private const val OVERRIDES = "orientation_scoring_overrides"
private val semanticCheckpointTables = listOf(
    ASSESSMENTS, REVISIONS, OVERRIDES,
    "orientation_relations", "aspect_orientation_refs", "saved_orientation_views",
    "managed_subject_tag_refs", "managed_subject_conversions",
)

// A child may change without touching the Workspace owner. Capture only
// a sequence marker and let the canonical stores handle the entire batch.
private const val ARC_QUESTS = "arc_quests"
private const val ACTIVITY_SLOTS = "tactical_activity_slots"
private const val MISSION_LINKS = "tactical_mission_attachment_cross_ref"
private val fullImageTables = listOf(
    "context_execution_logs", "workspace_connections", "workspace_backlog_entries",
    "workspace_problems", "workspace_problem_workspace_refs", "workspace_problem_attachment_refs",
    // Payloads have independent revision clocks even when no connection changes.
    "attachments", "link_items", "checklists", "checklist_items",
    "note_documents", "music_notes", "scripts", "notes", "goals",
    "tactical_missions", MISSION_LINKS, "tactical_iterations", "mission_streams", ACTIVITY_SLOTS, ARC_QUESTS,
)

internal const val DAY_TEXT_BYTES = 8192

internal fun SupportSQLiteDatabase.installDayCheckpointCapture() {
    check(inTransaction())
    if (!hasCaptureTable("workspace_changes")) return
    if (hasCaptureTable("day_checkpoint_changes")) {
        val upgraded = query("PRAGMA table_info(day_checkpoint_changes)").use { rows ->
            generateSequence { if (rows.moveToNext()) rows.getString(1) else null }.any { it == "manualThemeImage" }
        }
        if (upgraded) {
            installThemeIdentityBarriers()
            installSemanticIdentityCapture()
            installWorkspaceResolutionCapture()
            return installCheckpointTriggers(semanticCheckpointTables + fullImageTables)
        }
        // Older journals lack theme creation evidence. Coverage 28 negotiates
        // a new full image. Preserve the shared sequence and any frozen transfers.
        for (table in dayCheckpointTables) for (op in listOf("INSERT", "UPDATE", "DELETE")) {
            execSQL("DROP TRIGGER capture_day_checkpoint_${table}_$op")
        }
        execSQL("DROP TRIGGER IF EXISTS capture_theme_lifecycle")
        execSQL("DROP TRIGGER IF EXISTS capture_theme_mapping")
        execSQL("DROP TRIGGER IF EXISTS capture_theme_text")
        execSQL("DROP TRIGGER IF EXISTS capture_theme_projection")
        execSQL("DROP TRIGGER prune_day_checkpoint")
        execSQL("DROP TRIGGER reset_day_checkpoint")
        execSQL("DROP TABLE day_checkpoint_changes")
    }
    execSQL("""CREATE TABLE day_checkpoint_changes(
        sequence INTEGER PRIMARY KEY, family TEXT, rowId TEXT,
        title TEXT, notes TEXT, version INTEGER, updatedAt INTEGER, payload TEXT, intent TEXT,
        occurrence INTEGER, originVersion INTEGER, description TEXT, taskType TEXT, priority TEXT,
        estimate INTEGER, strictness TEXT, points INTEGER, budget INTEGER, priorEnd TEXT, priorDeleted INTEGER,
        priorOrder INTEGER, priorScheduled INTEGER, priorDue INTEGER, priorStatus TEXT, priorLevel TEXT,
        detachedFrom TEXT, priorRelationOrder INTEGER, carrySource TEXT, authored INTEGER,
        priorCompleted INTEGER, priorCompletedAt INTEGER, progressImpact INTEGER, priorFocusType TEXT, priorThemeBudget INTEGER,
        priorCarryForward INTEGER, themeCandidate TEXT, priorThemeStatus TEXT,
        priorThemeColor INTEGER, priorThemeIcon TEXT, themeSubjectId TEXT, manualThemeImage TEXT)""")
    installThemeTextCapture()
    installSemanticIdentityCapture()
    execSQL("""CREATE TRIGGER prune_day_checkpoint AFTER UPDATE OF floor ON capture_generation
        WHEN NEW.floor > OLD.floor BEGIN
            DELETE FROM day_checkpoint_changes WHERE sequence <= NEW.floor;
        END""")
    execSQL("""CREATE TRIGGER reset_day_checkpoint AFTER DELETE ON capture_generation BEGIN
        DELETE FROM day_checkpoint_changes;
    END""")
    installWorkspaceResolutionCapture()
    installCheckpointTriggers(dayCheckpointTables + semanticCheckpointTables + fullImageTables)
}

private fun SupportSQLiteDatabase.installCheckpointTriggers(tables: List<String>) {
    // A soft-retired Context still satisfies the physical FK. Force a
    // fresh target check even when nobody wrote the linked live slot.
    execSQL("""CREATE TRIGGER IF NOT EXISTS capture_activity_slot_target AFTER UPDATE OF is_deleted ON contexts
        WHEN NEW.is_deleted IS NOT OLD.is_deleted AND EXISTS(SELECT 1 FROM capture_generation)
            AND EXISTS(SELECT 1 FROM tactical_activity_slots WHERE context_id=NEW.id AND is_deleted=0)
        BEGIN
            UPDATE capture_generation SET head=head+1,floor=MAX(floor,head+1-256);
            INSERT INTO day_checkpoint_changes(sequence) SELECT head FROM capture_generation;
        END""")
    for (table in tables) {
        val fields = query("PRAGMA table_info($table)").use { rows ->
            buildList { while (rows.moveToNext()) add(rows.getString(1)) }
        } - setOf("syncedAt", "synced_at")
        val keys = when (table) {
            ARC_QUESTS -> listOf("id", "arc_key", "source_type", "source_id")
            ACTIVITY_SLOTS -> listOf("id", "context_id")
            MISSION_LINKS -> listOf("missionId", "attachmentId")
            ASSESSMENTS, OVERRIDES -> listOf("orientationId")
            "day_theme_assignment_documents" -> listOf("dayPlanId")
            "day_planning_scope_extensions", "tactical_planning_scope_extensions",
            "strategic_planning_scope_extensions" -> listOf("scopeId")
            else -> listOf("id")
        }
        check(fields.containsAll(keys))
        fun changed(columns: List<String>) = columns.joinToString(" OR ") {
            // The document wire format represents null and empty content identically.
            if (table == "note_documents" && it == "content") {
                "COALESCE(NEW.content,'') IS NOT COALESCE(OLD.content,'')"
            } else "NEW.`$it` IS NOT OLD.`$it`"
        }
        for (op in listOf("INSERT", "UPDATE", "DELETE")) {
            val owned = when (table) {
                THEME_DEFINITIONS -> fields - setOf("title", "description")
                "note_documents" -> fields - "lastCursorPosition"
                // A Note locator is only historical evidence. Note ownership is independent.
                "scripts", "notes" -> fields - "contextId"
                else -> fields
            }
            val guard = if (op == "UPDATE") " AND (${changed(owned)})" else ""
            val removal = when (op) {
                "DELETE" -> ",lastRemoval=head+1"
                "UPDATE" -> ",lastRemoval=CASE WHEN ${changed(keys)} THEN head+1 ELSE lastRemoval END"
                else -> ""
            }
            val entry = captureEntry(table, op, keys, owned)
            // Only a verified Day preparation or manual creation may claim these writes.
            val candidate = if ((op == "INSERT" && table == THEME_DEFINITIONS) ||
                (table in setOf(DAY_THEMES, TASK_PARTICIPATION) && op != "DELETE")) {
                val eligible = if (op == "INSERT") "1" else
                    "NEW.createdAt=0 AND NEW.updatedAt>OLD.updatedAt AND NOT (${changed(fields - "updatedAt")})"
                """INSERT INTO day_checkpoint_changes(sequence,themeCandidate,rowId)
                    SELECT head,'$table',NEW.id FROM capture_generation
                    WHERE NEW.version=1 AND NEW.isDeleted=0 AND ($eligible)
                    AND length(CAST(NEW.id AS BLOB))<=4096
                    AND NOT EXISTS(SELECT 1 FROM day_checkpoint_changes WHERE sequence=head);"""
            } else ""
            execSQL("""CREATE TRIGGER IF NOT EXISTS capture_day_checkpoint_${table}_$op AFTER $op ON $table
                WHEN EXISTS(SELECT 1 FROM capture_generation)$guard BEGIN
                    UPDATE capture_generation SET head=head+1,floor=MAX(floor,head+1-256)$removal;
                    $entry
                    $candidate
                    INSERT INTO day_checkpoint_changes(sequence) SELECT head FROM capture_generation
                    WHERE NOT EXISTS(SELECT 1 FROM day_checkpoint_changes WHERE sequence=head);
                END""")
        }
    }
}

private fun captureEntry(table: String, op: String, keys: List<String>, fields: List<String>): String {
    if (op == "DELETE" || table in fullImageTables) return ""
    val key = keys.single()
    if (table in semanticCheckpointTables) {
        if (op != "INSERT") return ""
        val revision = when (table) {
            ASSESSMENTS -> "revisionId"
            REVISIONS -> "id"
            else -> return "" // No delta family. The trigger records only the sequence.
        }
        return """INSERT INTO day_checkpoint_changes(sequence,themeCandidate,themeSubjectId,rowId)
            SELECT head,'$table',NEW.orientationId,NEW.$revision FROM capture_generation
            WHERE NEW.version=1 AND NEW.isDeleted=0
            AND length(CAST(NEW.orientationId AS BLOB))<=4096
            AND length(CAST(NEW.$revision AS BLOB))<=4096;"""
    }
    val task = table == "day_tasks"
    val focus = table == "day_focus_items"
    val document = table == ASSIGNMENTS
    val series = table == SERIES
    val insert = op == "INSERT"
    fun unchanged(vararg mutable: String) = (fields - mutable.toSet()).joinToString(" AND ") {
        "OLD.`$it` IS NEW.`$it`"
    }
    if (!insert && table == THEME_DEFINITIONS) {
        // A full revision, or a later clock for identical independently authored intent.
        return """INSERT INTO day_checkpoint_changes(sequence,family,rowId,version,updatedAt,payload,
            priorCarryForward,priorThemeColor,priorThemeIcon)
            SELECT head,'$THEME_DEFINITIONS',NEW.id,OLD.version,OLD.updatedAt,OLD.carryRuleJson,OLD.carryForward,
                OLD.colorArgb,OLD.iconKey
            FROM capture_generation WHERE OLD.isDeleted=0 AND OLD.archived=0
            AND length(CAST(NEW.id AS BLOB))<=4096
            AND coalesce(length(CAST(OLD.carryRuleJson AS BLOB)),0)<=$DAY_TEXT_BYTES
            AND coalesce(length(CAST(NEW.carryRuleJson AS BLOB)),0)<=$DAY_TEXT_BYTES
            AND length(CAST(OLD.iconKey AS BLOB))<=$DAY_TEXT_BYTES AND length(CAST(NEW.iconKey AS BLOB))<=$DAY_TEXT_BYTES
            AND ${unchanged("carryForward", "carryRuleJson", "colorArgb", "iconKey", "version", "updatedAt")}
            AND ((NEW.version=OLD.version+1 AND (NEW.carryRuleJson IS NOT OLD.carryRuleJson
                    OR NEW.colorArgb<>OLD.colorArgb OR NEW.iconKey<>OLD.iconKey))
                OR (NEW.version=OLD.version AND NEW.updatedAt>OLD.updatedAt
                    AND NEW.carryForward=OLD.carryForward AND NEW.carryRuleJson IS OLD.carryRuleJson
                    AND NEW.colorArgb=OLD.colorArgb AND NEW.iconKey=OLD.iconKey));"""
    }
    if (!insert && table == DAY_THEMES) {
        return """INSERT INTO day_checkpoint_changes(sequence,family,rowId,version,updatedAt,priorOrder,priorThemeBudget,priorThemeStatus)
            SELECT head,'$DAY_THEMES',NEW.id,OLD.version,OLD.updatedAt,OLD.`order`,OLD.budgetPercent,
                CASE OLD.isActive WHEN 1 THEN 'ACTIVE' ELSE 'PAUSED' END FROM capture_generation
            WHERE length(CAST(NEW.id AS BLOB))<=4096 AND OLD.isDeleted=0 AND NEW.version>OLD.version
            AND NEW.budgetPercent BETWEEN 0 AND 100 AND ${unchanged("budgetPercent", "order", "isActive", "isDeleted", "version", "updatedAt")};"""
    }
    val eligible = when {
        insert && table in initialDayTables -> if (table == "planning_scopes") "NEW.kind='DAY'" else "1"
        // Standalone inserts remain full-image barriers unless explicitly marked by their author.
        insert && (task || focus) -> "1"
        table == COMPOSITION -> {
            if (insert) "NEW.relationType='COMPONENT_OF'" else """NEW.relationType='COMPONENT_OF'
                AND ${unchanged("relationOrder", "version", "updatedAt", "isDeleted")}
                AND NEW.version>OLD.version"""
        }
        table == TASK_PARTICIPATION -> {
            val participation = """NEW.role='DAY.TASK' AND NEW.provenanceSourceId IS NOT NULL AND (
                (NEW.provenanceKind='MANUAL' AND NEW.provenanceSourceType='DAY_TASK') OR
                (NEW.provenanceKind='CARRIED_FORWARD' AND NEW.provenanceSourceType='PLANNING_COMMITMENT'))"""
            if (insert) participation else """$participation AND OLD.isDeleted=0
                AND ${unchanged("version", "updatedAt", "isDeleted", "commitmentOrder", "status", "priorityLevel")}
                AND (NEW.version>OLD.version OR (NEW.version=1 AND OLD.version=1 AND NEW.updatedAt>OLD.updatedAt))
                AND length(CAST(OLD.status AS BLOB))+coalesce(length(CAST(OLD.priorityLevel AS BLOB)),0)<=128"""
        }
        table == DAY_REFERENCES -> {
            val source = """((NEW.ownerKind='DAY_FOCUS' AND NEW.targetKind='ORIENTATION' AND NEW.role='SOURCE')
                OR (NEW.ownerKind='DAY_TASK' AND NEW.role IN ('SOURCE','RELATED')
                AND NEW.targetKind IN ('ORIENTATION','ASPECT','WORKSPACE')))"""
            if (insert) source else """$source AND ${unchanged("version", "updatedAt", "isDeleted")}
                AND (NEW.version>OLD.version OR (NEW.version=1 AND OLD.version=1
                AND NEW.updatedAt>OLD.updatedAt AND OLD.isDeleted=0 AND NEW.isDeleted=0))"""
        }
        insert && series -> "1"
        insert && document -> "NEW.isDeleted=0"
        insert -> return ""
        document -> """NEW.dayPlanId=OLD.dayPlanId AND NEW.createdAt=OLD.createdAt
            AND OLD.isDeleted=0 AND NEW.isDeleted=0 AND NEW.version>OLD.version
            AND length(CAST(OLD.assignmentsJson AS BLOB))<=$DAY_TEXT_BYTES"""
        series -> """${unchanged("templateJson", "version", "updatedAt", "endDayKey", "isDeleted")}
            AND OLD.isDeleted=0 AND (OLD.endDayKey IS NULL OR NEW.endDayKey<=OLD.endDayKey)
            AND NEW.version>OLD.version AND length(CAST(OLD.templateJson AS BLOB))<=$DAY_TEXT_BYTES"""
        task || focus -> {
            val text = arrayOf("title", "notes", "version", "updatedAt", "realizedDayFocusItemIds", "realizesOverride")
            val projected = unchanged(*text, "recurrenceSourceSeriesVersion", "description", "taskType",
                "priority", "estimatedDurationMinutes", "executionStrictness", "points", "budgetPercent")
            val links = if (task) """AND length(CAST(OLD.realizedDayFocusItemIds AS BLOB)) +
                coalesce(length(CAST(OLD.realizesOverride AS BLOB)),0)<=$DAY_TEXT_BYTES
                AND coalesce(length(CAST(OLD.description AS BLOB)),0)+coalesce(length(CAST(OLD.taskType AS BLOB)),0)<=$DAY_TEXT_BYTES"""
                else ""
            val retire = unchanged("isDeleted", "updatedAt", "version")
            val authored = if (task) {
                val properties = arrayOf("description", "priority", "estimatedDurationMinutes",
                    "scheduledTime", "dueTime", "executionStrictness", "points")
                val standalone = unchanged(*text, *properties, "order", "completed", "completedAt", "status", "isDeleted")
                val execution = unchanged(*text, "order", "completed", "completedAt", "status")
                val validStatus = """((NEW.completed=OLD.completed AND NEW.status=OLD.status AND NEW.completedAt IS OLD.completedAt)
                    OR (NEW.completed=1 AND NEW.status='COMPLETED' AND NEW.completedAt IS NOT NULL)
                    OR (NEW.completed=0 AND NEW.status='NOT_STARTED' AND NEW.completedAt IS NULL))"""
                """OR ((($execution) OR (NEW.recurrenceSeriesId IS NULL AND $standalone)) AND $validStatus)
                   OR (NEW.recurrenceSeriesId IS NOT NULL AND
                       ${unchanged(*text, "order", "scheduledTime", "dueTime")})"""
            } else {
                val standalone = unchanged(*text, "type", "budgetPercent", "order")
                """OR (NEW.recurrenceSeriesId IS NULL AND $standalone)
                   OR (NEW.recurrenceSeriesId IS NOT NULL AND ${unchanged(*text, "order")})"""
            }
            """((${unchanged(*text)}) OR (NEW.isDeleted=1 AND $retire) $authored
                OR (NEW.recurrenceSeriesId IS NOT NULL AND
                NEW.recurrenceSourceSeriesVersion>OLD.recurrenceSourceSeriesVersion AND $projected))
                AND OLD.isDeleted=0 AND OLD.version>=0 AND NEW.version>OLD.version
                AND NEW.updatedAt IS NOT NULL AND length(CAST(OLD.title AS BLOB))+
                coalesce(length(CAST(OLD.notes AS BLOB)),0)<=$DAY_TEXT_BYTES $links"""
        }
        else -> return ""
    }
    val prior = when {
        insert -> "NULL,NULL,NULL,NULL,NULL,NULL"
        table == DAY_REFERENCES || table == TASK_PARTICIPATION || table == COMPOSITION -> "NULL,NULL,OLD.version,OLD.updatedAt,NULL,NULL"
        series -> "NULL,NULL,OLD.version,OLD.updatedAt,OLD.templateJson,NULL"
        document -> "NULL,NULL,OLD.version,OLD.updatedAt,OLD.assignmentsJson,NULL"
        task -> "OLD.title,OLD.notes,OLD.version,OLD.updatedAt,OLD.realizedDayFocusItemIds,OLD.realizesOverride"
        else -> "OLD.title,OLD.notes,OLD.version,OLD.updatedAt,NULL,NULL"
    }
    val projection = when {
        insert && (task || focus) -> "1,NULL,NULL,NULL,NULL,NULL,NULL,NULL,NULL"
        insert || !(task || focus) -> "0,NULL,NULL,NULL,NULL,NULL,NULL,NULL,NULL"
        task -> """CASE WHEN NEW.completed IS NOT OLD.completed OR NEW.completedAt IS NOT OLD.completedAt
            OR NEW.status IS NOT OLD.status THEN 2 ELSE NEW.isDeleted IS NOT OLD.isDeleted OR NEW.`order` IS NOT OLD.`order`
            OR NEW.scheduledTime IS NOT OLD.scheduledTime OR NEW.dueTime IS NOT OLD.dueTime
            OR NEW.description IS NOT OLD.description OR NEW.priority IS NOT OLD.priority
            OR NEW.estimatedDurationMinutes IS NOT OLD.estimatedDurationMinutes
            OR NEW.executionStrictness IS NOT OLD.executionStrictness OR NEW.points IS NOT OLD.points
            OR NEW.recurrenceSourceSeriesVersion IS NOT OLD.recurrenceSourceSeriesVersion END,
            OLD.recurrenceSourceSeriesVersion,OLD.description,OLD.taskType,OLD.priority,
            OLD.estimatedDurationMinutes,OLD.executionStrictness,OLD.points,NULL"""
        else -> """NEW.isDeleted=1 OR NEW.recurrenceSeriesId IS NOT NULL OR NEW.type IS NOT OLD.type
            OR NEW.budgetPercent IS NOT OLD.budgetPercent OR NEW.`order` IS NOT OLD.`order`,
            OLD.recurrenceSourceSeriesVersion,NULL,NULL,NULL,NULL,NULL,NULL,OLD.budgetPercent"""
    }
    val lifecycle = when {
        insert -> "NULL,NULL"
        series -> "OLD.endDayKey,OLD.isDeleted"
        else -> "NULL,OLD.isDeleted"
    }
    val details = when {
        insert -> "NULL,NULL,NULL,NULL,NULL"
        task -> "OLD.`order`,OLD.scheduledTime,OLD.dueTime,OLD.status,NULL"
        focus -> "OLD.`order`,NULL,NULL,NULL,NULL"
        table == TASK_PARTICIPATION -> "OLD.commitmentOrder,NULL,NULL,OLD.status,OLD.priorityLevel"
        else -> "NULL,NULL,NULL,NULL,NULL"
    }
    val priorFocusType = if (!insert && focus) "OLD.type" else "NULL"
    val completion = if (!insert && task) "OLD.completed,OLD.completedAt" else "NULL,NULL"
    val impact = if (!insert && task) """NEW.recurrenceSeriesId IS NULL AND
        (coalesce(OLD.estimatedDurationMinutes,0)<>coalesce(NEW.estimatedDurationMinutes,0)
         OR (NEW.completed=1 AND max(OLD.points,0)<>max(NEW.points,0)))""" else "NULL"
    val relationOrder = if (!insert && table == COMPOSITION) "OLD.relationOrder" else "NULL"
    val themeParticipation = if (table == TASK_PARTICIPATION && !insert) {
        """INSERT INTO day_checkpoint_changes(sequence,family,rowId,version,updatedAt,priorOrder,priorStatus)
            SELECT head,'$DAY_THEME_PARTICIPATION',NEW.id,OLD.version,OLD.updatedAt,OLD.commitmentOrder,OLD.status FROM capture_generation
            WHERE NEW.role='DAY.THEME' AND length(CAST(NEW.id AS BLOB))<=4096 AND OLD.isDeleted=0
            AND NEW.version>OLD.version AND NEW.updatedAt IS NOT NULL
            AND OLD.status IN ('ACTIVE','PAUSED')
            AND ((NEW.isDeleted=0 AND NEW.status IN ('ACTIVE','PAUSED')) OR (NEW.isDeleted=1 AND NEW.status='DROPPED'))
            AND ${unchanged("commitmentOrder", "status", "isDeleted", "version", "updatedAt")};"""
    } else ""
    return """INSERT INTO day_checkpoint_changes(sequence,family,rowId,title,notes,version,updatedAt,payload,intent,
            occurrence,originVersion,description,taskType,priority,estimate,strictness,points,budget,priorEnd,priorDeleted,
            priorOrder,priorScheduled,priorDue,priorStatus,priorLevel,priorRelationOrder,priorCompleted,priorCompletedAt,
            progressImpact,priorFocusType)
        SELECT head,'$table',NEW.$key,$prior,$projection,$lifecycle,$details,$relationOrder,$completion,$impact,$priorFocusType FROM capture_generation
        WHERE length(CAST(NEW.$key AS BLOB))<=4096 AND ($eligible);
        $themeParticipation"""
}
