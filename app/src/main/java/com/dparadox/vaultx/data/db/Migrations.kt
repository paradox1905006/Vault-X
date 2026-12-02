package com.dparadox.vaultx.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** v1 -> v2: queue items remember the backup fingerprint, so scheduled backups can live in the upload queue. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE upload_queue ADD COLUMN fp TEXT")
    }
}
