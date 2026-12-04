package com.dparadox.vaultx.data.files

import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.webkit.MimeTypeMap
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

enum class SortMode { NAME, SIZE, DATE, TYPE }
enum class FileKind { DIR, IMAGE, VIDEO, AUDIO, PDF, TEXT, ARCHIVE, APK, OTHER }

object FileOps {
    data class Volume(val name: String, val root: File, val total: Long, val free: Long)

    private val img = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic")
    private val vid = setOf("mp4", "mkv", "webm", "avi", "mov", "3gp", "m4v", "ts")
    private val aud = setOf("mp3", "m4a", "aac", "wav", "ogg", "flac", "opus")
    private val txt = setOf("txt", "html", "htm", "css", "js", "json", "xml", "yaml", "yml", "md", "py", "vtt", "srt", "log", "sh", "kt", "java", "csv", "ini", "conf")
    private val arc = setOf("zip", "7z", "tar", "gz", "tgz")

    fun kind(f: File): FileKind {
        if (f.isDirectory) return FileKind.DIR
        val e = f.extension.lowercase()
        return when {
            e in img -> FileKind.IMAGE; e in vid -> FileKind.VIDEO; e in aud -> FileKind.AUDIO
            e == "pdf" -> FileKind.PDF; e in txt -> FileKind.TEXT; e in arc -> FileKind.ARCHIVE
            e == "apk" -> FileKind.APK; else -> FileKind.OTHER
        }
    }

    fun mime(f: File): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"

    fun formatSize(b: Long): String {
        if (b < 1024) return "$b B"
        val u = arrayOf("KB", "MB", "GB", "TB")
        var v = b / 1024.0; var i = 0
        while (v >= 1024 && i < u.lastIndex) { v /= 1024; i++ }
        return String.format("%.1f %s", v, u[i])
    }

    fun volumes(ctx: Context): List<Volume> {
        fun vol(name: String, root: File): Volume {
            val s = StatFs(root.path)
            return Volume(name, root, s.totalBytes, s.availableBytes)
        }
        val list = mutableListOf(vol("Internal storage", Environment.getExternalStorageDirectory()))
        ctx.getExternalFilesDirs(null).drop(1).filterNotNull().forEach { d ->
            val root = File(d.path.substringBefore("/Android"))
            if (root.exists()) runCatching {
                list += vol(if (Environment.isExternalStorageRemovable(d)) "SD card / USB" else "External storage", root)
            }
        }
        return list
    }

    fun list(dir: File, hidden: Boolean, sort: SortMode): List<File> {
        var raw = dir.listFiles()?.toList().orEmpty()
        // Android/data & Android/obb look empty to normal apps; Root / Shizuku can read them.
        if (raw.isEmpty() && PrivilegedAccess.shouldUse(dir)) raw = runCatching { PrivilegedAccess.list(dir) }.getOrDefault(emptyList())
        val all = raw.filter { hidden || !it.name.startsWith(".") }
        val cmp: Comparator<File> = when (sort) {
            SortMode.NAME -> compareBy<File> { it.name.lowercase() }
            SortMode.SIZE -> compareByDescending<File> { it.length() }
            SortMode.DATE -> compareByDescending<File> { it.lastModified() }
            SortMode.TYPE -> compareBy<File>({ it.extension.lowercase() }, { it.name.lowercase() })
        }
        // Date sort mixes folders and files (newest first); the other modes keep folders on top.
        return if (sort == SortMode.DATE) all.sortedWith(cmp.then(compareBy<File> { it.name.lowercase() }))
        else all.sortedWith(compareByDescending<File> { it.isDirectory }.then(cmp))
    }

    /** Files of the same kind in the same folder (used for swipe / next-previous in viewers and players). */
    fun siblings(f: File, k: FileKind): List<File> {
        val p = f.parentFile ?: return listOf(f)
        val l = list(p, true, SortMode.DATE).filter { kind(it) == k }
        return if (l.any { it.path == f.path }) l else listOf(f)
    }

    fun search(root: File, q: String, limit: Int = 300): List<File> =
        root.walkTopDown().filter { it != root && it.name.contains(q, ignoreCase = true) }.take(limit).toList()

    fun unique(dir: File, name: String): File {
        // Android/data & Android/obb: java.io cannot see what is there, so ask Root / Shizuku for the names
        if (PrivilegedAccess.shouldUse(dir)) {
            val taken = runCatching { PrivilegedAccess.list(dir).map { it.name }.toSet() }.getOrDefault(emptySet())
            var n = name; var i = 1
            val base = name.substringBeforeLast('.', name)
            val ext = if (name.contains('.')) "." + name.substringAfterLast('.') else ""
            while (n in taken) { n = "$base ($i)$ext"; i++ }
            return File(dir, n)
        }
        var t = File(dir, name)
        if (!t.exists()) return t
        val base = name.substringBeforeLast('.', name)
        val ext = if (name.contains('.')) "." + name.substringAfterLast('.') else ""
        var i = 1
        while (t.exists()) { t = File(dir, "$base ($i)$ext"); i++ }
        return t
    }

    fun size(f: File): Long = if (PrivilegedAccess.shouldUse(f) && !f.isFile) runCatching { PrivilegedAccess.exec("du -sk '" + f.path.replace("'", "'\\''") + "'").substringBefore('\t').trim().toLong() * 1024 }.getOrDefault(0L)
        else if (f.isFile) f.length() else f.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun copyTo(src: File, dst: File) {
        if (PrivilegedAccess.shouldUse(src) || PrivilegedAccess.shouldUse(dst)) { PrivilegedAccess.copy(src, dst); return }
        if (src.isDirectory) src.copyRecursively(dst, overwrite = false) else src.copyTo(dst, overwrite = false)
    }

    fun moveTo(src: File, dst: File) {
        if (PrivilegedAccess.shouldUse(src) || PrivilegedAccess.shouldUse(dst)) { PrivilegedAccess.move(src, dst); return }
        if (src.renameTo(dst)) return
        copyTo(src, dst)
        src.deleteRecursively()
    }

    fun sha1(f: File): String {
        val md = MessageDigest.getInstance("SHA-1")
        f.inputStream().use { i -> val b = ByteArray(65536); while (true) { val r = i.read(b); if (r < 0) break; md.update(b, 0, r) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    // ---------- Archives ----------
    fun compress(files: List<File>, out: File, format: String) {
        val entries = mutableListOf<Pair<File, String>>()
        fun collect(f: File, prefix: String) {
            val name = prefix + f.name
            if (f.isDirectory) { entries += f to "$name/"; f.listFiles()?.forEach { collect(it, "$name/") } }
            else entries += f to name
        }
        files.forEach { collect(it, "") }
        when (format) {
            "zip" -> ZipOutputStream(out.outputStream().buffered()).use { z ->
                entries.forEach { (f, n) ->
                    z.putNextEntry(ZipEntry(n))
                    if (f.isFile) f.inputStream().use { it.copyTo(z) }
                    z.closeEntry()
                }
            }
            "7z" -> SevenZOutputFile(out).use { s ->
                entries.forEach { (f, n) ->
                    s.putArchiveEntry(s.createArchiveEntry(f, n))
                    if (f.isFile) f.inputStream().use { i ->
                        val buf = ByteArray(65536)
                        while (true) { val r = i.read(buf); if (r < 0) break; s.write(buf, 0, r) }
                    }
                    s.closeArchiveEntry()
                }
            }
            "tar.gz" -> TarArchiveOutputStream(GzipCompressorOutputStream(out.outputStream().buffered())).use { t ->
                t.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                entries.forEach { (f, n) ->
                    t.putArchiveEntry(TarArchiveEntry(f, n))
                    if (f.isFile) f.inputStream().use { it.copyTo(t) }
                    t.closeArchiveEntry()
                }
            }
            else -> error("Unsupported format")
        }
    }

    fun isArchive(f: File) = kind(f) == FileKind.ARCHIVE

    fun extract(archive: File, outDir: File) {
        outDir.mkdirs()
        val root = outDir.canonicalPath
        fun target(name: String): File {
            val t = File(outDir, name)
            require(t.canonicalPath == root || t.canonicalPath.startsWith(root + File.separator)) { "Unsafe path in archive" }
            return t
        }
        val n = archive.name.lowercase()
        when {
            n.endsWith(".zip") -> ZipFile(archive).use { z ->
                for (e in z.entries().toList()) {
                    val t = target(e.name)
                    if (e.isDirectory) t.mkdirs() else {
                        t.parentFile?.mkdirs()
                        z.getInputStream(e).use { i -> t.outputStream().use { o -> i.copyTo(o) } }
                    }
                }
            }
            n.endsWith(".7z") -> SevenZFile(archive).use { s ->
                while (true) {
                    val e = s.nextEntry ?: break
                    val t = target(e.name)
                    if (e.isDirectory) t.mkdirs() else {
                        t.parentFile?.mkdirs()
                        t.outputStream().use { o ->
                            val buf = ByteArray(65536)
                            while (true) { val r = s.read(buf); if (r < 0) break; o.write(buf, 0, r) }
                        }
                    }
                }
            }
            n.endsWith(".tar.gz") || n.endsWith(".tgz") ->
                untar(TarArchiveInputStream(GzipCompressorInputStream(archive.inputStream().buffered()))) { target(it) }
            n.endsWith(".tar") -> untar(TarArchiveInputStream(archive.inputStream().buffered())) { target(it) }
            n.endsWith(".gz") -> GzipCompressorInputStream(archive.inputStream().buffered()).use { i ->
                File(outDir, archive.nameWithoutExtension).outputStream().use { o -> i.copyTo(o) }
            }
            else -> error("Unsupported archive")
        }
    }

    private fun untar(t: TarArchiveInputStream, target: (String) -> File) {
        t.use {
            while (true) {
                val e = t.nextTarEntry ?: break
                val f = target(e.name)
                if (e.isDirectory) f.mkdirs() else {
                    f.parentFile?.mkdirs()
                    f.outputStream().use { o -> t.copyTo(o) }
                }
            }
        }
    }
}
