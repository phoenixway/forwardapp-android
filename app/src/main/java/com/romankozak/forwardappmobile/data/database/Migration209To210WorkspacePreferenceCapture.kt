package com.romankozak.forwardappmobile.data.database

import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.romankozak.forwardappmobile.core.sync.WorkspacePreferenceCaptureStore

/** Journal tables and triggers are local SQL metadata outside Room's entity schema. */
val MIGRATION_209_210 = object : Migration(209, 210) {
    override fun migrate(db: SupportSQLiteDatabase) {
        WorkspacePreferenceCaptureStore(db).install()
    }
}

val MIGRATION_210_211 = object : Migration(210, 211) {
    override fun migrate(db: SupportSQLiteDatabase) {
        WorkspacePreferenceCaptureStore(db).addOwnerCoverage()
    }
}

val WORKSPACE_PREFERENCE_CAPTURE_FRESH_DATABASE_CALLBACK = object : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        WorkspacePreferenceCaptureStore(db).apply {
            install()
            addOwnerCoverage()
        }
    }
}
