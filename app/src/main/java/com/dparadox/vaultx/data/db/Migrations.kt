package com.dparadox.vaultx.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** v1 -> v2: queue items remember the backup fingerprint, so scheduled backups can live in the upload queue. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE upload_queue ADD COLUMN fp TEXT")
    }
}

/** v2 -> v3: resumable uploads of big files that are split into parts. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE upload_queue ADD COLUMN partsDone INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE upload_queue ADD COLUMN partSize INTEGER NOT NULL DEFAULT 0")
    }
}
