package com.dparadox.vaultx.data.files

import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import com.dparadox.vaultx.R
import java.io.File
import java.io.FileNotFoundException

/** On/off switch for [VaultXDocumentsProvider]. Kept in plain SharedPreferences so the provider can read it instantly. */
object DocumentsAccess {
    private const val PREFS = "vx_documents"
    private const val KEY = "enabled"

    fun authority(ctx: Context) = "${ctx.packageName}.documents"

    fun isEnabled(ctx: Context): Boolean = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun setEnabled(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
        // tells the system file picker to reload its list of roots
        ctx.contentResolver.notifyChange(android.provider.DocumentsContract.buildRootsUri(authority(ctx)), null)
    }
}

/**
 * Lists Vault X in the system file picker ("Browse files in other apps"), so any app that asks for a file can pick one
 * through Vault X. Read-only: other apps can browse and open files, but cannot create, change or delete them.
 * It does nothing until the switch in Settings is turned on.
 */
class VaultXDocumentsProvider : DocumentsProvider() {
    private val rootDir: File get() = Environment.getExternalStorageDirectory()

    private val rootProjection = arrayOf(
        Root.COLUMN_ROOT_ID, Root.COLUMN_FLAGS, Root.COLUMN_ICON, Root.COLUMN_TITLE,
        Root.COLUMN_SUMMARY, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_AVAILABLE_BYTES
    )
    private val docProjection = arrayOf(
        Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE,
        Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS
    )

    override fun onCreate(): Boolean = true

    private fun enabled(): Boolean = context?.let { DocumentsAccess.isEnabled(it) } == true

    /** Turns a document id (an absolute path) into a file, refusing anything outside the storage root. */
    private fun fileFor(id: String): File {
        if (!enabled()) throw FileNotFoundException("Vault X file access is turned off in Settings")
        val f = File(id)
        val root = rootDir.canonicalPath
        val p = f.canonicalPath
        if (p != root && !p.startsWith(root + File.separator)) throw FileNotFoundException("Outside storage: $id")
        if (!f.exists()) throw FileNotFoundException("Missing: $id")
        return f
    }

    private fun mimeOf(f: File): String {
        if (f.isDirectory) return Document.MIME_TYPE_DIR
        val m = FileOps.mime(f)
        return if (m == "*/*") "application/octet-stream" else m
    }

    private fun addRow(c: MatrixCursor, f: File) {
        c.newRow()
            .add(Document.COLUMN_DOCUMENT_ID, f.absolutePath)
            .add(Document.COLUMN_DISPLAY_NAME, if (f.absolutePath == rootDir.absolutePath) "Internal storage" else f.name)
            .add(Document.COLUMN_SIZE, if (f.isFile) f.length() else null)
            .add(Document.COLUMN_MIME_TYPE, mimeOf(f))
            .add(Document.COLUMN_LAST_MODIFIED, f.lastModified())
            .add(Document.COLUMN_FLAGS, 0)   // read-only: no write, delete, rename or create flags
    }

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val c = MatrixCursor(projection ?: rootProjection)
        val ctx = context ?: return c
        if (!enabled()) return c   // no root while the switch is off, so Vault X is not listed
        c.newRow()
            .add(Root.COLUMN_ROOT_ID, "vaultx")
            .add(Root.COLUMN_FLAGS, Root.FLAG_LOCAL_ONLY or Root.FLAG_SUPPORTS_IS_CHILD)
            .add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
            .add(Root.COLUMN_TITLE, "Vault X")
            .add(Root.COLUMN_SUMMARY, "Internal storage")
            .add(Root.COLUMN_DOCUMENT_ID, rootDir.absolutePath)
            .add(Root.COLUMN_AVAILABLE_BYTES, runCatching { android.os.StatFs(rootDir.path).availableBytes }.getOrDefault(0L))
        return c
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val c = MatrixCursor(projection ?: docProjection)
        addRow(c, fileFor(documentId))
        return c
    }

    override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor {
        val c = MatrixCursor(projection ?: docProjection)
        val dir = fileFor(parentDocumentId)
        if (!dir.isDirectory) throw FileNotFoundException("Not a folder: $parentDocumentId")
        val appPrivate = File(rootDir, "Android")
        dir.listFiles()
            ?.filter { !it.name.startsWith(".") && !(it.parentFile == appPrivate && (it.name == "data" || it.name == "obb")) }
            ?.sortedByDescending { it.lastModified() }
            ?.forEach { addRow(c, it) }
        return c
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean = runCatching {
        val p = File(parentDocumentId).canonicalPath
        val d = File(documentId).canonicalPath
        d == p || d.startsWith(p + File.separator)
    }.getOrDefault(false)

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        if (mode.any { it == 'w' || it == 'a' || it == 't' }) throw SecurityException("Vault X shares files read-only")
        val f = fileFor(documentId)
        if (!f.isFile) throw FileNotFoundException("Not a file: $documentId")
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }
}
