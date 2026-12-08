package com.dparadox.vaultx.data.files

import android.os.Environment
import com.dparadox.vaultx.data.Settings
import com.dparadox.vaultx.data.db.TrashDao
import com.dparadox.vaultx.data.db.TrashItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File

class TrashRepo(private val dao: TrashDao, private val settings: Settings) {
    val items = dao.all()

    private fun dir() = File(Environment.getExternalStorageDirectory(), ".VaultXTrash").apply { mkdirs() }

    suspend fun trash(f: File) = withContext(Dispatchers.IO) {
        // Android/data & Android/obb (Root/Shizuku): the recycle bin cannot hold them, so they are deleted for good.
        if (com.dparadox.vaultx.data.files.PrivilegedAccess.shouldUse(f)) { com.dparadox.vaultx.data.files.PrivilegedAccess.delete(f); return@withContext }
        val t = FileOps.unique(dir(), f.name)
        val size = FileOps.size(f)
        FileOps.moveTo(f, t)
        dao.insert(TrashItem(originalPath = f.path, trashPath = t.path, name = f.name, size = size, deletedAt = System.currentTimeMillis()))
    }

    /** Deletes for good: nothing goes to the recycle bin. */
    suspend fun deleteNow(f: File) = withContext(Dispatchers.IO) {
        if (com.dparadox.vaultx.data.files.PrivilegedAccess.shouldUse(f)) { com.dparadox.vaultx.data.files.PrivilegedAccess.delete(f); return@withContext }
        require(f.deleteRecursively() || !f.exists()) { "Could not delete ${f.name}" }
    }

    suspend fun restore(i: TrashItem) = withContext(Dispatchers.IO) {
        val orig = File(i.originalPath)
        val parent = orig.parentFile ?: Environment.getExternalStorageDirectory()
        parent.mkdirs()
        FileOps.moveTo(File(i.trashPath), FileOps.unique(parent, i.name))
        dao.delete(i)
    }

    suspend fun deleteForever(i: TrashItem) = withContext(Dispatchers.IO) {
        File(i.trashPath).deleteRecursively(); dao.delete(i)
    }

    suspend fun empty() { dao.list().forEach { deleteForever(it) } }

    suspend fun autoClean() {
        val days = settings.trashDays.first()
        if (days <= 0) return
        val limit = System.currentTimeMillis() - days * 86_400_000L
        dao.list().filter { it.deletedAt < limit }.forEach { deleteForever(it) }
    }
}
