package com.romankozak.forwardappmobile.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.CanonicalDayThemeEntity
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayThemeAssignmentDocumentEntity
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.ThemeDefinitionEntity
import com.romankozak.forwardappmobile.data.database.DayThemeCanonicalBootstrapStateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CanonicalDayThemeDao {
    @Query("SELECT version FROM day_theme_canonical_bootstrap_state WHERE id = 1 LIMIT 1")
    suspend fun getBootstrapVersion(): Int?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBootstrapState(state: DayThemeCanonicalBootstrapStateEntity)

    @Query("SELECT * FROM theme_definitions")
    suspend fun getAllThemeDefinitionsSync(): List<ThemeDefinitionEntity>

    @Query(
        """
        SELECT * FROM theme_definitions
        WHERE syncedAt IS NULL
        ORDER BY updatedAt ASC, id ASC
        """,
    )
    suspend fun getUnsyncedThemeDefinitionsForSync(): List<ThemeDefinitionEntity>

    @Query(
        """
        SELECT * FROM theme_definitions
        WHERE updatedAt > :timestamp
        ORDER BY updatedAt ASC, id ASC
        """,
    )
    suspend fun getThemeDefinitionsChangedSinceForSync(timestamp: Long): List<ThemeDefinitionEntity>

    @Query("SELECT * FROM theme_definitions")
    fun observeAllThemeDefinitions(): Flow<List<ThemeDefinitionEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM theme_definitions WHERE id = :id AND isDeleted=0 AND archived=0)")
    suspend fun hasLiveThemeDefinition(id: String): Boolean

    @Query("SELECT * FROM theme_definitions WHERE id = :id LIMIT 1")
    suspend fun getThemeDefinitionById(id: String): ThemeDefinitionEntity?

    @Upsert
    suspend fun upsertThemeDefinitions(items: List<ThemeDefinitionEntity>)

    /** Canonical Theme common fields are projected without creating extension sync authority. */
    @Query(
        """
        UPDATE theme_definitions
        SET title = :title,
            description = :description,
            isDeleted = :isDeleted
        WHERE id = :id
        """,
    )
    suspend fun projectThemeCommonFields(
        id: String,
        title: String,
        description: String,
        isDeleted: Boolean,
    )

    @Query("SELECT * FROM day_themes")
    suspend fun getAllDayThemesSync(): List<CanonicalDayThemeEntity>

    @Query("SELECT * FROM day_themes WHERE isDeleted = 0 AND isActive = 1 ORDER BY dayPlanId ASC, `order` ASC")
    fun observeAllActiveDayThemes(): Flow<List<CanonicalDayThemeEntity>>

    @Query(
        """
        SELECT * FROM day_themes
        WHERE syncedAt IS NULL
        ORDER BY updatedAt ASC, id ASC
        """,
    )
    suspend fun getUnsyncedDayThemesForSync(): List<CanonicalDayThemeEntity>

    @Query(
        """
        SELECT * FROM day_themes
        WHERE updatedAt > :timestamp
        ORDER BY updatedAt ASC, id ASC
        """,
    )
    suspend fun getDayThemesChangedSinceForSync(timestamp: Long): List<CanonicalDayThemeEntity>

    @Query("SELECT * FROM day_themes WHERE id IN (:ids)")
    suspend fun themesForCheckpoint(ids: List<String>): List<CanonicalDayThemeEntity>

    @Query("SELECT * FROM day_themes WHERE id = :id LIMIT 1")
    suspend fun getDayThemeById(id: String): CanonicalDayThemeEntity?

    @Query("SELECT * FROM day_themes WHERE dayPlanId = :dayPlanId")
    suspend fun getDayThemesForDay(dayPlanId: String): List<CanonicalDayThemeEntity>

    @Query("SELECT * FROM day_themes WHERE dayPlanId = :dayPlanId")
    fun observeDayThemesForDay(dayPlanId: String): Flow<List<CanonicalDayThemeEntity>>

    // A secondary unique key also protects (dayPlanId, themeId). A collision with
    // a different id must fail instead of replacing that identity or dropping a write.
    @Update
    suspend fun updateDayTheme(item: CanonicalDayThemeEntity): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertDayTheme(item: CanonicalDayThemeEntity)

    @Transaction
    suspend fun upsertDayThemes(items: List<CanonicalDayThemeEntity>) {
        for (item in items) if (updateDayTheme(item) == 0) insertDayTheme(item)
    }

    /** Derived compatibility projection; DAY.THEME commitment owns order and planning status. */
    @Query(
        "UPDATE day_themes SET `order` = :order, isActive = :isActive WHERE id = :id",
    )
    suspend fun projectPlanningFields(
        id: String,
        order: Long,
        isActive: Boolean,
    )

    @Query("SELECT * FROM day_theme_assignment_documents WHERE dayPlanId IN (:planIds)")
    suspend fun getAssignmentsForCheckpoint(planIds: List<String>): List<DayThemeAssignmentDocumentEntity>

    @Query("SELECT * FROM day_theme_assignment_documents")
    suspend fun getAllAssignmentDocumentsSync(): List<DayThemeAssignmentDocumentEntity>

    @Query(
        """
        SELECT * FROM day_theme_assignment_documents
        WHERE syncedAt IS NULL
        ORDER BY updatedAt ASC, dayPlanId ASC
        """,
    )
    suspend fun getUnsyncedAssignmentDocumentsForSync(): List<DayThemeAssignmentDocumentEntity>

    @Query(
        """
        SELECT * FROM day_theme_assignment_documents
        WHERE updatedAt > :timestamp
        ORDER BY updatedAt ASC, dayPlanId ASC
        """,
    )
    suspend fun getAssignmentDocumentsChangedSinceForSync(timestamp: Long): List<DayThemeAssignmentDocumentEntity>

    @Query("SELECT * FROM day_theme_assignment_documents WHERE dayPlanId = :dayPlanId LIMIT 1")
    suspend fun getAssignmentDocumentByDayPlanId(dayPlanId: String): DayThemeAssignmentDocumentEntity?

    @Query("SELECT * FROM day_theme_assignment_documents WHERE dayPlanId = :dayPlanId LIMIT 1")
    fun observeAssignmentDocumentByDayPlanId(dayPlanId: String): Flow<DayThemeAssignmentDocumentEntity?>

    @Upsert
    suspend fun upsertAssignmentDocuments(items: List<DayThemeAssignmentDocumentEntity>)

    @Query(
        """
        UPDATE theme_definitions
        SET syncedAt = :syncedAt
        WHERE id = :id
          AND version = :expectedVersion
          AND syncedAt IS NULL
        """,
    )
    suspend fun markThemeDefinitionSyncedIfVersionMatches(
        id: String,
        expectedVersion: Long,
        syncedAt: Long,
    ): Int

    @Query(
        """
        UPDATE day_themes
        SET syncedAt = :syncedAt
        WHERE id = :id
          AND version = :expectedVersion
          AND syncedAt IS NULL
        """,
    )
    suspend fun markDayThemeSyncedIfVersionMatches(
        id: String,
        expectedVersion: Long,
        syncedAt: Long,
    ): Int

    @Query(
        """
        UPDATE day_theme_assignment_documents
        SET syncedAt = :syncedAt
        WHERE dayPlanId = :dayPlanId
          AND version = :expectedVersion
          AND syncedAt IS NULL
        """,
    )
    suspend fun markAssignmentDocumentSyncedIfVersionMatches(
        dayPlanId: String,
        expectedVersion: Long,
        syncedAt: Long,
    ): Int

    @Query("DELETE FROM day_theme_assignment_documents")
    suspend fun deleteAllAssignmentDocuments()

    @Query("DELETE FROM day_themes")
    suspend fun deleteAllDayThemes()

    @Query("DELETE FROM theme_definitions")
    suspend fun deleteAllThemeDefinitions()
}
