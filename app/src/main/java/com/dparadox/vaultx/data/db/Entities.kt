package com.dparadox.vaultx.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "recycle_bin")
data class TrashItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val originalPath: String, val trashPath: String, val name: String,
    val size: Long, val deletedAt: Long
)

@Entity(tableName = "favorites")
data class Favorite(@PrimaryKey val path: String, val addedAt: Long)

@Entity(tableName = "recents")
data class Recent(@PrimaryKey val path: String, val openedAt: Long)

@Entity(tableName = "telegram_uploads")
data class TgUpload(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val chatId: String, val messageId: Long, val fileId: String,
    val fileName: String, val fileSize: Long, val folderPath: String, val uploadedAt: Long
)

@Entity(tableName = "upload_queue")
data class QueueItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val path: String, val relPath: String,
    val status: String = "PENDING", // PENDING, UPLOADING, DONE, FAILED, PAUSED
    val error: String? = null, val priority: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    /** Set for items queued by the scheduled backup: after upload a BackupRecord with this fingerprint is stored. */
    val fp: String? = null,
    /** Big files are uploaded in parts: how many parts are already in Telegram (upload continues from here). */
    @ColumnInfo(defaultValue = "0") val partsDone: Int = 0,
    /** Part size in bytes that was chosen when the first part was sent (0 = not split). */
    @ColumnInfo(defaultValue = "0") val partSize: Long = 0L,
    /** Channel this item is sent to ("me" = Saved Messages). null = the channel selected when the upload runs. */
    val chatId: String? = null
)

/** One row per (file fingerprint, channel): the same file can be backed up to several channels. */
@Entity(tableName = "backup_history", primaryKeys = ["fp", "chatId"])
data class BackupRecord(
    val fp: String, val path: String, val size: Long, val backedUpAt: Long,
    /** Channel the file was backed up to. "" = made before channels were tracked (counts for every channel). */
    val chatId: String = ""
)

/** A channel/group that scheduled backup uploads to. chatId = settings key ("me" = Saved Messages). Several can be selected at once. */
@Entity(tableName = "backup_targets")
data class BackupTarget(@PrimaryKey val chatId: String, val title: String, val addedAt: Long = System.currentTimeMillis())

/** A backup folder that belongs to one channel: files of this folder are uploaded to that channel only. */
@Entity(tableName = "backup_folders", primaryKeys = ["chatId", "path"])
data class BackupFolder(val chatId: String, val path: String)

@Entity(tableName = "share_links")
data class ShareLink(
    @PrimaryKey val id: String, val name: String, val hasPassword: Boolean,
    val expiresAt: Long, val active: Boolean, val createdAt: Long
)

@Entity(tableName = "access_logs")
data class AccessLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val linkId: String, val ip: String, val userAgent: String,
    val event: String, val detail: String, val at: Long
)

@Entity(tableName = "vault_items")
data class VaultItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val originalName: String, val storedName: String, val size: Long, val addedAt: Long
)
