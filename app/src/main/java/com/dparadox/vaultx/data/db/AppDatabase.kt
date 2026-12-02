package com.dparadox.vaultx.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [TrashItem::class, Favorite::class, Recent::class, TgUpload::class, QueueItem::class,
        BackupRecord::class, ShareLink::class, AccessLog::class, VaultItem::class],
    version = 2, exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun trashDao(): TrashDao
    abstract fun favDao(): FavDao
    abstract fun tgDao(): TgDao
    abstract fun queueDao(): QueueDao
    abstract fun backupDao(): BackupDao
    abstract fun shareDao(): ShareDao
    abstract fun logDao(): LogDao
    abstract fun vaultDao(): VaultDao
}
