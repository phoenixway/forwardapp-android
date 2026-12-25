package com.romankozak.forwardappmobile.data.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_211_212 = object : Migration(211, 212) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE reminders ADD COLUMN title TEXT")
        db.execSQL("ALTER TABLE reminders ADD COLUMN description TEXT")
    }
}
