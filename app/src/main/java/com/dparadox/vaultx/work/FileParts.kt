package com.dparadox.vaultx.work

import java.io.File
import java.io.RandomAccessFile

/** Big files are uploaded as name.part001of012, name.part002of012 ... and joined again when they are restored. */
object FileParts {
    private val rx = Regex("^(.*)\\.part(\\d{3,})of(\\d{3,})$")

    data class Info(val base: String, val index: Int, val total: Int)

    fun name(base: String, index: Int, total: Int): String = base + ".part%03dof%03d".format(index, total)

    /** index is 1-based. Returns null when [fileName] is not a part name. */
    fun parse(fileName: String): Info? {
        val m = rx.matchEntire(fileName) ?: return null
        val i = m.groupValues[2].toIntOrNull() ?: return null
        val t = m.groupValues[3].toIntOrNull() ?: return null
        return if (i in 1..t) Info(m.groupValues[1], i, t) else null
    }

    fun count(size: Long, partSize: Long): Int = ((size + partSize - 1) / partSize).toInt()

    /** Copies bytes [offset, offset+length) of [src] into [dest]. */
    fun cut(src: File, offset: Long, length: Long, dest: File) {
        dest.parentFile?.mkdirs()
        RandomAccessFile(src, "r").use { raf ->
            raf.seek(offset)
            dest.outputStream().buffered(256 * 1024).use { out ->
                val buf = ByteArray(256 * 1024)
                var left = length
                while (left > 0) {
                    val n = raf.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                    if (n < 0) break
                    out.write(buf, 0, n)
                    left -= n
                }
            }
        }
    }

    /** Joins [parts] (already in order) into [dest]. */
    fun join(parts: List<File>, dest: File) {
        dest.parentFile?.mkdirs()
        dest.outputStream().buffered(256 * 1024).use { out ->
            for (p in parts) p.inputStream().use { it.copyTo(out, 256 * 1024) }
        }
    }
}
