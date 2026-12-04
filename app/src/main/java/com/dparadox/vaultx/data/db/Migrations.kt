package com.dparadox.vaultx.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** v1 -> v2: queue items remember the backup fingerprint, so scheduled backups can live in the upload queue. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE upload_queue ADD COLUMN fp TEXT")
    }
}

/** v3 -> v4: uploads and backups remember their channel; backup history is per channel. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE upload_queue ADD COLUMN chatId TEXT")
        db.execSQL("CREATE TABLE IF NOT EXISTS backup_history_new (fp TEXT NOT NULL, path TEXT NOT NULL, size INTEGER NOT NULL, backedUpAt INTEGER NOT NULL, chatId TEXT NOT NULL, PRIMARY KEY(fp, chatId))")
        db.execSQL("INSERT INTO backup_history_new (fp, path, size, backedUpAt, chatId) SELECT fp, path, size, backedUpAt, '' FROM backup_history")
        db.execSQL("DROP TABLE backup_history")
        db.execSQL("ALTER TABLE backup_history_new RENAME TO backup_history")
    }
}

/** v2 -> v3: resumable uploads of big files that are split into parts. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE upload_queue ADD COLUMN partsDone INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE upload_queue ADD COLUMN partSize INTEGER NOT NULL DEFAULT 0")
    }
}

/** v4 -> v5: several backup channels can be selected at once, each with its own folders (stored in the upload database). */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS backup_targets (chatId TEXT NOT NULL, title TEXT NOT NULL, addedAt INTEGER NOT NULL, PRIMARY KEY(chatId))")
        db.execSQL("CREATE TABLE IF NOT EXISTS backup_folders (chatId TEXT NOT NULL, path TEXT NOT NULL, PRIMARY KEY(chatId, path))")
    }
}
