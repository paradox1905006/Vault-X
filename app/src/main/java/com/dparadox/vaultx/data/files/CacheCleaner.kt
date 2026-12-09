package com.dparadox.vaultx.data.files

import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Process
import android.os.storage.StorageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** One app's cache: [before] = size when measured first, [after] = size after cleaning (equal until cleaned). */
data class AppCache(val pkg: String, val label: String, val before: Long, val after: Long = before, val system: Boolean = false) {
    val freed: Long get() = (before - after).coerceAtLeast(0L)
}

sealed interface CacheState {
    object Idle : CacheState
    data class Scanning(val text: String) : CacheState
    data class Ready(val apps: List<AppCache>, val total: Long) : CacheState
    data class Cleaning(val done: Int, val total: Int, val text: String) : CacheState
    data class Done(val before: Long, val after: Long, val apps: List<AppCache>) : CacheState
    data class Error(val msg: String, val needsAccess: Boolean = false) : CacheState
}

/**
 * Clears the cache of the selected installed apps (user and system apps) through Root or Shizuku.
 *
 * Sizes come from StorageStatsManager (Vault X is given "usage access" through the privileged shell, no screen needed);
 * if that is not possible `dumpsys diskstats` is used. Cleaning:
 *  - Every app: `cmd package clear --cache-only <pkg>` (Android's own cache wipe; needs no root, works for system apps too).
 *  - Root: additionally the cache / code_cache folders (internal and external) are emptied.
 *  - Shizuku: the external cache folders are emptied directly; with every app selected `pm trim-caches` runs as well.
 * The work runs in an app-wide scope, so it goes on when the screen is closed.
 */
object CacheCleaner {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<CacheState>(CacheState.Idle)
    val state: StateFlow<CacheState> = _state.asStateFlow()
    private var job: Job? = null

    val busy: Boolean get() = _state.value is CacheState.Scanning || _state.value is CacheState.Cleaning

    fun reset() { if (!busy) _state.value = CacheState.Idle }

    fun scan(ctx: Context) {
        if (busy) return
        val app = ctx.applicationContext
        job = scope.launch {
            _state.value = CacheState.Scanning("Measuring app caches…")
            _state.value = try {
                val apps = measure(app)
                CacheState.Ready(apps, apps.sumOf { it.before })
            } catch (e: Exception) {
                CacheState.Error(e.message ?: "Could not measure the caches", needsAccess = true)
            }
        }
    }

    /** [uploadsActive]: Telegram uploads keep temporary parts in Vault X's own cache, so cleaning waits for them. */
    fun clean(ctx: Context, uploadsActive: Boolean, selected: Set<String>? = null) {
        if (busy) return
        val app = ctx.applicationContext
        if (uploadsActive) { _state.value = CacheState.Error("Telegram uploads are running. Clean the cache when they are finished."); return }
        if (selected != null && selected.isEmpty()) return
        if (!PrivilegedAccess.enabled) { _state.value = CacheState.Error("Turn on Root or Shizuku in Settings → System file access.", needsAccess = true); return }
        job = scope.launch {
            try {
                _state.value = CacheState.Cleaning(0, 1, "Measuring…")
                val all = measure(app)
                val before = if (selected == null) all else all.filter { it.pkg in selected }
                val pkgs = before.map { it.pkg }.filter { Regex("[A-Za-z0-9._]+").matches(it) }
                val chunks = pkgs.chunked(25)
                var step = 0
                // `pm trim-caches` cannot pick apps, so it only runs when every app is selected (extra safety net on top of the per-app clean)
                val trimAll = PrivilegedAccess.mode == PrivilegedAccess.SHIZUKU && pkgs.size == all.size
                val steps = chunks.size + if (trimAll) 1 else 0
                if (trimAll) {
                    _state.value = CacheState.Cleaning(step, steps, "Trimming the caches of all apps…")
                    // A huge target makes Android free every cache it is allowed to. A "Failure" answer is normal then.
                    runCatching { PrivilegedAccess.exec("pm trim-caches 9999999999999") }
                    step++
                }
                for (c in chunks) {
                    _state.value = CacheState.Cleaning(step, steps, "Cleaning ${minOf((step - (steps - chunks.size)) * 25, pkgs.size)} of ${pkgs.size} apps…")
                    runCatching { PrivilegedAccess.exec(script(c, internal = PrivilegedAccess.mode == PrivilegedAccess.ROOT)) }
                    step++
                }
                                _state.value = CacheState.Cleaning(steps, steps, "Checking the result…")
                val after = measure(app).associate { it.pkg to it.before }
                val result = before.map { it.copy(after = (after[it.pkg] ?: 0L).coerceAtMost(it.before)) }
                    .sortedWith(compareByDescending<AppCache> { it.freed }.thenByDescending { it.before })
                _state.value = CacheState.Done(before.sumOf { it.before }, result.sumOf { it.after }, result)
            } catch (e: Exception) {
                _state.value = CacheState.Error(e.message ?: "Cleaning failed")
            }
        }
    }

    /** Empties the cache folders of [pkgs]. Vault X itself is left alone (it may be uploading). */
    private fun script(pkgs: List<String>, internal: Boolean): String {
        val list = pkgs.joinToString(" ")
        val inner = if (internal) """
            for d in /data/data/${'$'}p /data/user/0/${'$'}p /data/user_de/0/${'$'}p; do
              for s in cache code_cache; do rm -rf "${'$'}d/${'$'}s"/* "${'$'}d/${'$'}s"/.[!.]* 2>/dev/null; done
            done
        """.trimIndent() else ""
        return """
            for p in $list; do
              cmd package clear --cache-only ${'$'}p >/dev/null 2>&1 || pm clear --cache-only ${'$'}p >/dev/null 2>&1
              $inner
              for r in /sdcard/Android/data /storage/emulated/0/Android/data; do
                rm -rf "${'$'}r/${'$'}p/cache"/* "${'$'}r/${'$'}p/cache"/.[!.]* 2>/dev/null
              done
            done; true
        """.trimIndent()
    }

    // ---------------- measuring ----------------

    private fun measure(ctx: Context): List<AppCache> {
        val pm = ctx.packageManager
        val self = ctx.packageName
        val sizes = sizesByPackage(ctx)
        return sizes.mapNotNull { (pkg, bytes) ->
            if (bytes <= 0L || pkg == self) return@mapNotNull null
            val info = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
            val label = info?.let { runCatching { pm.getApplicationLabel(it).toString() }.getOrNull() } ?: pkg
            val system = info != null && (info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
            AppCache(pkg, label, bytes, system = system)
        }.sortedByDescending { it.before }
    }

    @Suppress("DEPRECATION")
    private fun sizesByPackage(ctx: Context): Map<String, Long> {
        val pm = ctx.packageManager
        val pkgs = pm.getInstalledApplications(0).map { it.packageName }
        val ssm = ctx.getSystemService(StorageStatsManager::class.java)
        val user = Process.myUserHandle()
        fun query(): Map<String, Long>? {
            val out = HashMap<String, Long>()
            for (p in pkgs) {
                try { out[p] = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, p, user).cacheBytes }
                catch (_: SecurityException) { return null }
                catch (_: Exception) { /* app removed meanwhile */ }
            }
            return out
        }
        query()?.let { return it }
        if (PrivilegedAccess.enabled) {
            // "usage access" without opening the settings screen
            runCatching { PrivilegedAccess.exec("appops set ${ctx.packageName} GET_USAGE_STATS allow") }
            query()?.let { return it }
            diskstats()?.let { return it }
        }
        throw IllegalStateException("Cannot read cache sizes. Turn on Root or Shizuku in Settings, or give Vault X usage access.")
    }

    private fun diskstats(): Map<String, Long>? = runCatching {
        val raw = PrivilegedAccess.exec("dumpsys diskstats")
        fun arr(key: String): List<String>? =
            Regex("$key: \\[(.*?)\\]").find(raw)?.groupValues?.get(1)?.split(',')?.map { it.trim().trim('"') }
        val names = arr("Package Names") ?: return null
        val cache = arr("Cache Sizes") ?: return null
        names.indices.associate { names[it] to (cache.getOrNull(it)?.toLongOrNull() ?: 0L) }
    }.getOrNull()
}
