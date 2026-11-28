package com.ivy.data.db.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class Migration134to135_Settlements : Migration(134, 135) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS settlements (id TEXT NOT NULL PRIMARY KEY, payload TEXT NOT NULL)")
    }
}
