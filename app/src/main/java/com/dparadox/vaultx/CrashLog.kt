package com.dparadox.vaultx

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Saves the stack trace of an uncaught exception to a small file. The next launch shows it in a dialog
 * (with a Copy button), so a crash that only happens on a real phone / release build can be diagnosed.
 */
object CrashLog {
    private const val FILE_NAME = "last_crash.txt"

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val sw = StringWriter()
                error.printStackTrace(PrintWriter(sw))
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                File(app.filesDir, FILE_NAME).writeText("$stamp  thread=${thread.name}\n$sw")
            } catch (_: Throwable) {
            }
            if (previous != null) previous.uncaughtException(thread, error)
        }
    }

    /** The saved report, or null when the last run did not crash. */
    fun read(ctx: Context): String? = try {
        val f = File(ctx.filesDir, FILE_NAME)
        (if (f.exists()) f.readText().trim().ifEmpty { null } else null) ?: readExitInfo(ctx)
    } catch (_: Throwable) {
        null
    }

    private const val SEEN = "last_exit_seen"

    /** Native crashes (e.g. inside TDLib) bypass the Java handler; Android 11+ still records them. */
    private fun readExitInfo(ctx: Context): String? {
        if (android.os.Build.VERSION.SDK_INT < 30) return null
        return try {
            val am = ctx.getSystemService(android.app.ActivityManager::class.java)
            val info = am.getHistoricalProcessExitReasons(ctx.packageName, 0, 1).firstOrNull() ?: return null
            val prefs = ctx.getSharedPreferences("crashlog", Context.MODE_PRIVATE)
            if (prefs.getLong(SEEN, 0L) >= info.timestamp) return null
            prefs.edit().putLong(SEEN, info.timestamp).apply()
            val bad = info.reason == android.app.ApplicationExitInfo.REASON_CRASH ||
                info.reason == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE ||
                info.reason == android.app.ApplicationExitInfo.REASON_ANR
            if (!bad) return null
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(info.timestamp))
            val trace = try {
                info.traceInputStream?.use { s -> readableTrace(s.readBytes()) }
            } catch (_: Throwable) { null }
            "$stamp  reason=${info.reason} (${info.description})\n${trace.orEmpty()}".trim()
        } catch (_: Throwable) {
            null
        }
    }

    /** A native tombstone is binary; keep only the readable lines that name the failure (library, assert text). */
    private fun readableTrace(bytes: ByteArray): String {
        val runs = ArrayList<String>()
        val cur = StringBuilder()
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            if (c in 32..126) cur.append(c.toChar()) else { if (cur.length >= 6) runs.add(cur.toString()); cur.setLength(0) }
        }
        if (cur.length >= 6) runs.add(cur.toString())
        val keys = listOf(".so", "tdjni", "td::", "abort", "JNI", "drinkless", "SIG", "Wrong", "LogEvent", ".cpp", ".h:")
        return runs.filter { r -> keys.any { r.contains(it, ignoreCase = true) } }.distinct().take(40).joinToString("\n")
    }

    /** Adds a line to the report shown on next launch. */
    fun note(ctx: Context, text: String) {
        try {
            val f = File(ctx.filesDir, FILE_NAME)
            f.writeText((if (f.exists()) f.readText() + "\n\n" else "") + text)
        } catch (_: Throwable) {
        }
    }

    fun clear(ctx: Context) {
        try { File(ctx.filesDir, FILE_NAME).delete() } catch (_: Throwable) {}
    }
}
