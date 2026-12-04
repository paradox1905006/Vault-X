package com.dparadox.vaultx.data.db

import android.util.JsonReader
import android.util.JsonWriter
import com.dparadox.vaultx.ServiceLocator
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Bot API message ids are the plain number, TDLib ids are that number times 2^20: treat both as the same message. */
object TgDedupe {
    suspend fun exists(dao: TgDao, chat: String, msg: Long): Boolean {
        if (dao.has(chat, msg) > 0) return true
        val alt = if (msg >= (1L shl 20)) msg shr 20 else msg shl 20
        return alt > 0 && dao.has(chat, alt) > 0
    }
}

/** Reads the destination chat (TDLib) and adds files that Vault X does not know yet to the local upload list. */
object CloudSync {
    /** @return number of files that were new. */
    suspend fun sync(sl: ServiceLocator): Result<Int> = runCatching {
        val remote = sl.telegram.listRemote().getOrThrow()
        val dao = sl.db.tgDao()
        var added = 0
        for (r in remote) {
            if (TgDedupe.exists(dao, r.chatId, r.messageId)) continue
            dao.insert(TgUpload(chatId = r.chatId, messageId = r.messageId, fileId = r.fileId, fileName = r.fileName,
                fileSize = r.fileSize, folderPath = r.folderPath, uploadedAt = r.date))
            added++
        }
        added
    }
}

/**
 * Empties this app's upload database: the upload list, the backup history and the waiting queue, so backups start
 * again from zero. Nothing in Telegram or on the phone is deleted. Uploads that are running right now are not stopped.
 */
object DbReset {
    suspend fun run(sl: ServiceLocator) {
        sl.db.tgDao().clearAll()
        sl.db.backupDao().clearAll()
        sl.db.queueDao().clearAll()
        sl.settings.setDbLastMsg("")
    }
}

/** Export / import of the upload database (what was uploaded and backed up) as a JSON file. */
object DbBackup {
    data class ImportResult(val uploads: Int, val history: Int, val channels: Int = 0, val folders: Int = 0)

    fun fileName(): String = "vaultx_upload_db_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".json"

    /** Writes uploads, backup history and the list of files that are still waiting (not uploaded yet). */
    suspend fun export(sl: ServiceLocator, out: OutputStream) {
        val uploads = sl.db.tgDao().list()
        val history = sl.db.backupDao().all()
        val waiting = sl.db.queueDao().notDone()
        val targets = sl.db.targetDao().list()
        val folders = sl.db.targetDao().folderList()
        val w = JsonWriter(OutputStreamWriter(out, Charsets.UTF_8))
        w.beginObject()
        w.name("app").value("VaultX")
        w.name("format").value(1L)
        w.name("exportedAt").value(System.currentTimeMillis())
        w.name("uploads").beginArray()
        for (u in uploads) {
            w.beginObject()
            w.name("chatId").value(u.chatId)
            w.name("messageId").value(u.messageId)
            w.name("fileId").value(u.fileId)
            w.name("fileName").value(u.fileName)
            w.name("fileSize").value(u.fileSize)
            w.name("folderPath").value(u.folderPath)
            w.name("uploadedAt").value(u.uploadedAt)
            w.endObject()
        }
        w.endArray()
        w.name("history").beginArray()
        for (b in history) {
            w.beginObject()
            w.name("fp").value(b.fp)
            w.name("path").value(b.path)
            w.name("size").value(b.size)
            w.name("backedUpAt").value(b.backedUpAt)
            w.name("chatId").value(b.chatId)
            w.endObject()
        }
        w.endArray()
        // Backup channels and the folders of each channel (restored on import).
        w.name("targets").beginArray()
        for (t in targets) {
            w.beginObject()
            w.name("chatId").value(t.chatId)
            w.name("title").value(t.title)
            w.name("addedAt").value(t.addedAt)
            w.endObject()
        }
        w.endArray()
        w.name("folders").beginArray()
        for (f in folders) {
            w.beginObject()
            w.name("chatId").value(f.chatId)
            w.name("path").value(f.path)
            w.endObject()
        }
        w.endArray()
        // Informational: files that were queued but not uploaded. Not restored on import.
        w.name("notUploaded").beginArray()
        for (q in waiting) {
            w.beginObject()
            w.name("path").value(q.path)
            w.name("relPath").value(q.relPath)
            w.name("status").value(q.status)
            w.endObject()
        }
        w.endArray()
        w.endObject()
        w.flush()
    }

    private fun readUpload(r: JsonReader): TgUpload? {
        var chat = ""; var msg = 0L; var fid = ""; var name = ""; var size = 0L; var folder = ""; var at = 0L
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "chatId" -> chat = r.nextString()
                "messageId" -> msg = r.nextLong()
                "fileId" -> fid = r.nextString()
                "fileName" -> name = r.nextString()
                "fileSize" -> size = r.nextLong()
                "folderPath" -> folder = r.nextString()
                "uploadedAt" -> at = r.nextLong()
                else -> r.skipValue()
            }
        }
        r.endObject()
        return if (chat.isNotBlank() && msg != 0L && fid.isNotBlank())
            TgUpload(chatId = chat, messageId = msg, fileId = fid, fileName = name, fileSize = size, folderPath = folder, uploadedAt = at)
        else null
    }

    private fun readHistory(r: JsonReader): BackupRecord? {
        var fp = ""; var path = ""; var size = 0L; var at = 0L; var chat = ""
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "fp" -> fp = r.nextString()
                "path" -> path = r.nextString()
                "size" -> size = r.nextLong()
                "backedUpAt" -> at = r.nextLong()
                "chatId" -> chat = r.nextString()
                else -> r.skipValue()
            }
        }
        r.endObject()
        return if (fp.isNotBlank()) BackupRecord(fp, path, size, at, chat) else null
    }

    private fun readTarget(r: JsonReader): BackupTarget? {
        var chat = ""; var title = ""; var at = 0L
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "chatId" -> chat = r.nextString()
                "title" -> title = r.nextString()
                "addedAt" -> at = r.nextLong()
                else -> r.skipValue()
            }
        }
        r.endObject()
        return if (chat.isNotBlank()) BackupTarget(chat, title.ifBlank { chat }, if (at > 0L) at else System.currentTimeMillis()) else null
    }

    private fun readFolder(r: JsonReader): BackupFolder? {
        var chat = ""; var path = ""
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "chatId" -> chat = r.nextString()
                "path" -> path = r.nextString()
                else -> r.skipValue()
            }
        }
        r.endObject()
        return if (chat.isNotBlank() && path.isNotBlank()) BackupFolder(chat, path) else null
    }

    /** Merges a backup file into the database (nothing is deleted, duplicates are skipped). */
    suspend fun import(sl: ServiceLocator, input: InputStream): ImportResult {
        val r = JsonReader(InputStreamReader(input, Charsets.UTF_8))
        val tg = sl.db.tgDao()
        val bk = sl.db.backupDao()
        val td = sl.db.targetDao()
        var uploads = 0
        var history = 0
        var channels = 0
        var folders = 0
        r.beginObject()
        if (!r.hasNext() || r.nextName() != "app" || r.nextString() != "VaultX") throw IOException("This is not a Vault X database backup")
        while (r.hasNext()) {
            when (r.nextName()) {
                "uploads" -> {
                    r.beginArray()
                    while (r.hasNext()) {
                        val u = readUpload(r)
                        if (u != null && !TgDedupe.exists(tg, u.chatId, u.messageId)) { tg.insert(u); uploads++ }
                    }
                    r.endArray()
                }
                "history" -> {
                    r.beginArray()
                    while (r.hasNext()) {
                        val b = readHistory(r)
                        if (b != null) { bk.insert(b); history++ }
                    }
                    r.endArray()
                }
                "targets" -> {
                    r.beginArray()
                    while (r.hasNext()) {
                        val t = readTarget(r)
                        if (t != null && td.addTarget(t) >= 0L) channels++
                    }
                    r.endArray()
                }
                "folders" -> {
                    r.beginArray()
                    while (r.hasNext()) {
                        val f = readFolder(r)
                        if (f != null && td.addFolder(f) >= 0L) folders++
                    }
                    r.endArray()
                }
                else -> r.skipValue()
            }
        }
        r.endObject()
        // A backup that already has channels means the one-time copy of the old settings is not needed.
        if (channels > 0) sl.settings.setTargetsSeeded(true)
        return ImportResult(uploads, history, channels, folders)
    }
}
