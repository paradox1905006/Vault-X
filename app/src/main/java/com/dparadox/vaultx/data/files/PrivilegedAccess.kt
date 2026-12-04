package com.dparadox.vaultx.data.files

import android.content.pm.PackageManager
import java.io.File
import java.io.InputStream

/**
 * Optional Root / Shizuku access for folders Android hides from normal apps (Android/data, Android/obb, ...).
 * Mode is set in Settings → System file access and mirrored here by MainActivity.
 * Commands run through `su` (Root) or through the Shizuku shell (uid 2000).
 */
object PrivilegedAccess {
    const val OFF = "off"
    const val ROOT = "root"
    const val SHIZUKU = "shizuku"

    @Volatile var mode: String = OFF

    val enabled: Boolean get() = mode == ROOT || mode == SHIZUKU

    /** Folders that a normal all-files-access app cannot list on Android 11+. */
    fun isRestricted(f: File): Boolean {
        val p = f.path.replace("//", "/")
        return Regex("^/(storage/emulated/\\d+|sdcard|storage/self/primary|data/media/\\d+)/Android/(data|obb)(/.*)?$").matches(p) ||
            p.contains("/Android/data/") || p.contains("/Android/obb/") || p.endsWith("/Android/data") || p.endsWith("/Android/obb")
    }

    fun shouldUse(f: File) = enabled && isRestricted(f)

    private fun q(s: String) = "'" + s.replace("'", "'\\''") + "'"

    // ---------------- process plumbing ----------------

    private fun startProcess(cmd: String): Process = when (mode) {
        ROOT -> ProcessBuilder("su", "-c", cmd).redirectErrorStream(false).start()
        SHIZUKU -> shizukuProcess(cmd)
        else -> error("System file access is off")
    }

    /** Shizuku keeps newProcess() private since API 13, so it is called through reflection. */
    private fun shizukuProcess(cmd: String): Process {
        val m = Class.forName("rikka.shizuku.Shizuku").getDeclaredMethod(
            "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java
        )
        m.isAccessible = true
        return m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
    }

    /**
     * Runs [cmd] and returns what it printed. Error output is merged into the output and the exit code is read from a
     * marker line, so a chatty command can never block on a full error pipe.
     */
    fun exec(cmd: String): String {
        val p = startProcess("( $cmd ) 2>&1; echo \"__RC=\$?\"")
        val raw = p.inputStream.bufferedReader().readText()
        p.waitFor()
        val i = raw.lastIndexOf("__RC=")
        val out = if (i >= 0) raw.substring(0, i) else raw
        val code = if (i >= 0) raw.substring(i + 5).trim().toIntOrNull() ?: 1 else 1
        if (code != 0) error(out.trim().ifBlank { "Command failed ($code)" })
        return out
    }

    fun stream(cmd: String): Pair<Process, InputStream> {
        val p = startProcess("( $cmd ) 2>/dev/null")
        return p to p.inputStream
    }

    // ---------------- availability ----------------

    fun rootAvailable(): Boolean = runCatching {
        val p = ProcessBuilder("su", "-c", "id").start()
        val o = p.inputStream.bufferedReader().readText()
        p.waitFor() == 0 && o.contains("uid=0")
    }.getOrDefault(false)

    private const val SHIZUKU_PERMISSION = "moe.shizuku.manager.permission.API_V23"
    private const val SHIZUKU_OFFICIAL = "moe.shizuku.privileged.api"

    private fun hasPackage(pm: PackageManager, pkg: String): Boolean =
        runCatching { pm.getPackageInfo(pkg, 0); true }.getOrDefault(false)

    /**
     * Package name of the Shizuku manager app, or null if none is found. Forks of Shizuku use another package name,
     * so this also looks for any app that declares the Shizuku API permission or has "shizuku" in its package / label.
     */
    @Suppress("DEPRECATION")
    fun shizukuPackage(pm: PackageManager, self: String? = null): String? {
        if (hasPackage(pm, SHIZUKU_OFFICIAL)) return SHIZUKU_OFFICIAL
        runCatching { pm.getPermissionInfo(SHIZUKU_PERMISSION, 0).packageName }.getOrNull()
            ?.takeIf { it != self && hasPackage(pm, it) }?.let { return it }
        return runCatching {
            pm.getInstalledPackages(PackageManager.GET_PERMISSIONS).firstOrNull { pi ->
                pi.packageName != self && (
                    pi.packageName.contains("shizuku", true) ||
                        pi.permissions?.any { it.name == SHIZUKU_PERMISSION } == true ||
                        pi.applicationInfo?.loadLabel(pm)?.toString()?.contains("shizuku", true) == true
                    )
            }?.packageName
        }.getOrNull()
    }

    /** True when a Shizuku app (official or fork) is installed, or its service is already running. */
    fun shizukuInstalled(pm: PackageManager, self: String? = null): Boolean =
        shizukuRunning() || shizukuPackage(pm, self) != null

    private fun shizuku(): Class<*>? = runCatching { Class.forName("rikka.shizuku.Shizuku") }.getOrNull()

    fun shizukuRunning(): Boolean = runCatching {
        shizuku()!!.getMethod("pingBinder").invoke(null) as Boolean
    }.getOrDefault(false)

    fun shizukuGranted(): Boolean = runCatching {
        (shizuku()!!.getMethod("checkSelfPermission").invoke(null) as Int) == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    fun shizukuRequest() {
        runCatching { shizuku()!!.getMethod("requestPermission", Int::class.javaPrimitiveType).invoke(null, 4242) }
    }

    // ---------------- file operations ----------------

    /** A file listed through Root/Shizuku: remembers what the shell told us, because java.io cannot see it. */
    class PFile(path: String, private val dir: Boolean, private val len: Long, private val mtime: Long) : File(path) {
        override fun isDirectory() = dir
        override fun isFile() = !dir
        override fun exists() = true
        override fun canRead() = true
        override fun length() = len
        override fun lastModified() = mtime
        override fun listFiles(): Array<File>? = if (dir) PrivilegedAccess.list(this).toTypedArray() else null
    }

    fun list(dir: File): List<File> {
        val d = q(dir.path)
        val out = exec("cd $d 2>/dev/null && for f in * .[!.]* ..?*; do [ -e \"\$f\" ] || [ -L \"\$f\" ] || continue; stat -L -c '%F|%s|%Y|%n' \"\$f\" 2>/dev/null; done; true")
        return out.lineSequence().mapNotNull { line ->
            val p = line.split('|', limit = 4)
            if (p.size < 4) return@mapNotNull null
            PFile(File(dir, p[3]).path, p[0].contains("directory"), p[1].toLongOrNull() ?: 0L, (p[2].toLongOrNull() ?: 0L) * 1000L)
        }.toList()
    }

    /** Copies a file or folder out of / into a restricted location. */
    fun copy(src: File, dst: File) {
        dst.parentFile?.let { if (!isRestricted(it)) it.mkdirs() }
        // "cp -r a b" would copy INTO b when b already exists, so a stale target is removed first (cache copies only)
        if (!isRestricted(dst)) dst.deleteRecursively()
        exec("cp -r ${q(src.path)} ${q(dst.path)}")
    }

    /** Streams one restricted file into [dst] (used to open it with a viewer). */
    fun pull(src: File, dst: File) {
        dst.parentFile?.mkdirs()
        val (p, ins) = stream("cat ${q(src.path)}")
        ins.use { i -> dst.outputStream().use { o -> i.copyTo(o) } }
        p.waitFor()
    }

    fun delete(f: File) { exec("rm -rf ${q(f.path)}") }
    fun move(src: File, dst: File) { exec("mv ${q(src.path)} ${q(dst.path)}") }
    fun mkdir(f: File) { exec("mkdir -p ${q(f.path)}") }
}
