package com.romankozak.forwardappmobile.data.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_207_208 = object : Migration(207, 208) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE theme_definitions ADD COLUMN carryRuleJson TEXT")
    }
}
