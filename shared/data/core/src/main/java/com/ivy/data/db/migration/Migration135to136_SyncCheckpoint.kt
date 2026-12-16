package com.ivy.data.db.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class Migration135to136_SyncCheckpoint : Migration(135, 136) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS sync_checkpoint (position INTEGER NOT NULL PRIMARY KEY, encrypted BLOB NOT NULL)")
    }
}
