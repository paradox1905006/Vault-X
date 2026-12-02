package com.dparadox.vaultx.data.files

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Read/modify ZIP archives without extracting everything. Paths inside a zip use "/" and folders end with "/". */
object ZipTools {
    data class ZEntry(val name: String, val isDir: Boolean, val size: Long, val time: Long)

    /** One row of the virtual folder view. [path] has no trailing slash. */
    data class Node(val path: String, val name: String, val isDir: Boolean, val size: Long, val time: Long)

    fun list(zip: File): List<ZEntry> = ZipFile(zip).use { z ->
        z.entries().toList().map { ZEntry(it.name, it.isDirectory, it.size, it.time) }
    }

    /** Direct children of [dir] ("" = zip root), folders first. Folders that only exist implicitly are included. */
    fun children(all: List<ZEntry>, dir: String): List<Node> {
        val prefix = if (dir.isEmpty()) "" else "$dir/"
        val dirs = LinkedHashMap<String, Node>()
        val files = ArrayList<Node>()
        for (e in all) {
            if (!e.name.startsWith(prefix) || e.name == prefix) continue
            val rest = e.name.removePrefix(prefix)
            val slash = rest.indexOf('/')
            if (slash >= 0) {
                val n = rest.substring(0, slash)
                if (n.isNotEmpty()) dirs.putIfAbsent(n, Node(prefix + n, n, true, 0, e.time))
            } else if (!e.isDir) files += Node(prefix + rest, rest, false, e.size, e.time)
        }
        // A zip may contain duplicate names, or a file and a folder with the same path; the list needs unique keys.
        val seen = HashSet<String>()
        return (dirs.values.sortedBy { it.name.lowercase() } + files.sortedBy { it.name.lowercase() }).filter { seen.add(it.path) }
    }

    private fun matches(entry: String, sel: String) = entry == sel || entry == "$sel/" || entry.startsWith("$sel/")

    private fun safe(dest: File, rel: String): File {
        val t = File(dest, rel)
        val root = dest.canonicalPath
        require(t.canonicalPath == root || t.canonicalPath.startsWith(root + File.separator)) { "Unsafe path in archive" }
        return t
    }

    /**
     * Copies the selected files/folders out of the zip into [dest]. Each selected item keeps its own name
     * (renamed with " (1)" etc. if it already exists). Returns the number of files written.
     */
    fun extractSelected(zip: File, selected: Collection<String>, dest: File): Int {
        dest.mkdirs()
        var count = 0
        val tops = selected.associateWith { sel -> FileOps.unique(dest, sel.substringAfterLast('/')).name }
        ZipFile(zip).use { z ->
            for (e in z.entries().toList()) {
                val sel = selected.firstOrNull { matches(e.name, it) } ?: continue
                val parent = sel.substringBeforeLast('/', "")
                val rel = (if (parent.isEmpty()) e.name else e.name.removePrefix("$parent/"))
                val newRel = tops[sel]!! + rel.removePrefix(sel.substringAfterLast('/'))
                val t = safe(dest, newRel)
                if (e.isDirectory) t.mkdirs() else {
                    t.parentFile?.mkdirs()
                    z.getInputStream(e).use { i -> t.outputStream().use { o -> i.copyTo(o) } }
                    count++
                }
            }
        }
        return count
    }

    /** Rewrites the zip: entries are renamed via [rename] (null = keep) or dropped when [drop] says so. */
    private fun rewrite(zip: File, drop: (String) -> Boolean, rename: (String) -> String?) {
        val tmp = File(zip.parentFile, zip.name + ".tmp")
        try {
            ZipFile(zip).use { z ->
                ZipOutputStream(tmp.outputStream().buffered()).use { out ->
                    z.comment?.let { out.setComment(it) }
                    val seen = HashSet<String>()
                    for (e in z.entries().toList()) {
                        if (drop(e.name)) continue
                        val newName = rename(e.name) ?: e.name
                        require(seen.add(newName)) { "Duplicate name in zip: $newName" }
                        val ne = ZipEntry(newName)
                        ne.time = e.time
                        if (e.method == ZipEntry.STORED) {
                            ne.method = ZipEntry.STORED; ne.size = e.size; ne.compressedSize = e.size; ne.crc = e.crc
                        }
                        out.putNextEntry(ne)
                        if (!e.isDirectory) z.getInputStream(e).use { it.copyTo(out) }
                        out.closeEntry()
                    }
                }
            }
            check(zip.delete()) { "Cannot replace the zip" }
            check(tmp.renameTo(zip)) { "Cannot replace the zip" }
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    /** Renames a file or folder inside the zip. [newName] is only the last part, no slashes. */
    fun rename(zip: File, path: String, newName: String) {
        require(newName.isNotBlank() && !newName.contains('/')) { "Invalid name" }
        val parent = path.substringBeforeLast('/', "")
        val newPath = if (parent.isEmpty()) newName else "$parent/$newName"
        val exists = list(zip).any { matches(it.name, newPath) }
        require(!exists) { "\"$newName\" already exists here" }
        rewrite(zip, { false }) { name -> if (matches(name, path)) newPath + name.removePrefix(path) else null }
    }

    /** Removes the selected files/folders from the zip (used after a "move out of zip"). */
    fun remove(zip: File, selected: Collection<String>) {
        rewrite(zip, { name -> selected.any { matches(name, it) } }) { null }
    }
}
