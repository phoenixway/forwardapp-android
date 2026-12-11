package com.romankozak.forwardappmobile.data.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_208_209 = object : Migration(208, 209) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE workspace_preference_conflicts (
            workspaceId TEXT NOT NULL, candidateJson TEXT NOT NULL, version INTEGER NOT NULL, updatedAt INTEGER NOT NULL,
            PRIMARY KEY(workspaceId, candidateJson),
            FOREIGN KEY(workspaceId) REFERENCES workspace_presentation_preferences(workspaceId) ON DELETE CASCADE)""")
    }
}
