package com.dparadox.vaultx.work

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What the Cloud dashboard and the notification show while Telegram uploads are running. */
data class TransferState(
    val active: Boolean = false,
    val label: String = "",
    val queueId: Long = -1L,
    val fileName: String = "",
    val fileDone: Long = 0L,
    val fileTotal: Long = 0L,
    val filesDone: Int = 0,
    val filesTotal: Int = 0,
    val bytesDone: Long = 0L,
    val bytesTotal: Long = 0L,
    /** Smoothed upload speed in bytes per second (0 = not measured yet). */
    val speedBps: Long = 0L,
    /** Seconds until everything queued is uploaded, or -1 while unknown. */
    val etaSec: Long = -1L,
    /** > 0 while the queue waits before the next file (upload delay / flood wait). */
    val waitSec: Long = 0L
) {
    val percent: Int get() = if (bytesTotal > 0) ((bytesDone * 100) / bytesTotal).toInt().coerceIn(0, 100) else 0
    val filePercent: Int get() = if (fileTotal > 0) ((fileDone * 100) / fileTotal).toInt().coerceIn(0, 100) else 0
}

/**
 * Collects progress from Bot API / TDLib uploads and turns it into speed + ETA.
 * Thread-safe: progress callbacks arrive from OkHttp and TDLib threads.
 */
class TransferTracker {
    private val _state = MutableStateFlow(TransferState())
    val state: StateFlow<TransferState> = _state

    private var doneBefore = 0L          // bytes of files that are completely finished in this session
    private var lastMark = 0L            // time of the last speed sample
    private var lastBytes = 0L           // bytes at the last speed sample
    private var speed = 0.0
    private var lastPublish = 0L

    @Synchronized
    fun begin(label: String, files: Int, bytes: Long) {
        doneBefore = 0L; lastMark = SystemClock.elapsedRealtime(); lastBytes = 0L; speed = 0.0; lastPublish = 0L
        _state.value = TransferState(active = true, label = label, filesTotal = files, bytesTotal = bytes)
    }

    /** More items were queued while a session is running. */
    @Synchronized
    fun extend(files: Int, bytes: Long) {
        val s = _state.value
        if (!s.active) return
        _state.value = s.copy(filesTotal = s.filesTotal + files, bytesTotal = s.bytesTotal + bytes)
    }

    @Synchronized
    fun startFile(queueId: Long, name: String, size: Long) {
        val s = _state.value
        _state.value = s.copy(queueId = queueId, fileName = name, fileDone = 0L, fileTotal = size)
    }

    @Synchronized
    fun progress(sent: Long) {
        val s = _state.value
        if (!s.active) return
        val now = SystemClock.elapsedRealtime()
        val file = sent.coerceIn(0L, if (s.fileTotal > 0) s.fileTotal else sent)
        val total = doneBefore + file
        if (now - lastPublish < 250 && file < s.fileTotal) return
        lastPublish = now
        val dt = now - lastMark
        if (dt >= 700) {
            val inst = (total - lastBytes).coerceAtLeast(0L) * 1000.0 / dt
            speed = if (speed <= 0.0) inst else speed * 0.6 + inst * 0.4
            lastMark = now; lastBytes = total
        }
        val bps = speed.toLong()
        val remaining = (s.bytesTotal - total).coerceAtLeast(0L)
        val eta = if (bps > 0) remaining / bps else -1L
        _state.value = s.copy(fileDone = file, bytesDone = total, speedBps = bps, etaSec = eta)
    }

    @Synchronized
    fun finishFile(size: Long, ok: Boolean) {
        val s = _state.value
        if (!s.active) return
        if (ok) doneBefore += size
        // Failed or skipped files leave the session total, otherwise the ETA would never reach zero.
        val bytesTotal = if (ok) s.bytesTotal else (s.bytesTotal - size).coerceAtLeast(doneBefore)
        val filesTotal = if (ok) s.filesTotal else (s.filesTotal - 1).coerceAtLeast(s.filesDone)
        _state.value = s.copy(
            filesDone = if (ok) s.filesDone + 1 else s.filesDone, filesTotal = filesTotal,
            bytesDone = doneBefore, bytesTotal = bytesTotal, fileDone = 0L, fileTotal = 0L, queueId = -1L, fileName = ""
        )
        lastBytes = doneBefore
    }

    // ---- parallel mode (restore: several files at the same time) ----

    private var aggregate = 0L

    @Synchronized
    fun beginAggregate(label: String, files: Int, bytes: Long) {
        begin(label, files, bytes)
        aggregate = 0L
    }

    /** Adds [delta] downloaded bytes (from any of the parallel downloads). */
    @Synchronized
    fun addBytes(delta: Long) {
        val s = _state.value
        if (!s.active || delta <= 0L) return
        aggregate += delta
        val now = SystemClock.elapsedRealtime()
        if (now - lastPublish < 250 && aggregate < s.bytesTotal) return
        lastPublish = now
        val dt = now - lastMark
        if (dt >= 700) {
            val inst = (aggregate - lastBytes).coerceAtLeast(0L) * 1000.0 / dt
            speed = if (speed <= 0.0) inst else speed * 0.6 + inst * 0.4
            lastMark = now; lastBytes = aggregate
        }
        val bps = speed.toLong()
        val remaining = (s.bytesTotal - aggregate).coerceAtLeast(0L)
        _state.value = s.copy(bytesDone = aggregate, speedBps = bps, etaSec = if (bps > 0) remaining / bps else -1L)
    }

    @Synchronized
    fun nameNow(name: String) {
        val s = _state.value
        if (s.active) _state.value = s.copy(fileName = name)
    }

    @Synchronized
    fun unitDone() {
        val s = _state.value
        if (s.active) _state.value = s.copy(filesDone = minOf(s.filesDone + 1, s.filesTotal))
    }

    @Synchronized
    fun setWait(sec: Long) {
        val s = _state.value
        if (s.active) _state.value = s.copy(waitSec = sec)
    }

    @Synchronized
    fun end() { _state.value = TransferState() }

    companion object {
        fun speedText(bps: Long): String = if (bps <= 0) "measuring…" else com.dparadox.vaultx.data.files.FileOps.formatSize(bps) + "/s"

        fun etaText(sec: Long): String = when {
            sec < 0 -> "calculating…"
            sec < 60 -> "${sec}s"
            sec < 3600 -> "${sec / 60}m ${sec % 60}s"
            sec < 86_400 -> "${sec / 3600}h ${(sec % 3600) / 60}m"
            else -> "${sec / 86_400}d ${(sec % 86_400) / 3600}h"
        }
    }
}
