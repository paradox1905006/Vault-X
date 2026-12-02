package com.dparadox.vaultx.share

import android.content.Context
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Runs one `cloudflared tunnel --url http://127.0.0.1:PORT` process per share link
 * (TryCloudflare quick tunnel: no account, domain or VPS).
 *
 * The binary must be packaged as app/src/main/jniLibs/arm64-v8a/libcloudflared.so
 * so Android extracts it to nativeLibraryDir where it is executable. See README.md.
 */
class TunnelManager(private val ctx: Context) {
    private val procs = ConcurrentHashMap<String, Process>()
    private val urlRegex = Regex("https://(?!api\\.)[a-z0-9-]+\\.trycloudflare\\.com")

    fun binary(custom: String): File? {
        if (custom.isNotBlank()) File(custom).takeIf { it.exists() }?.let { return it }
        return File(ctx.applicationInfo.nativeLibraryDir, "libcloudflared.so").takeIf { it.exists() }
    }

    fun start(id: String, port: Int, customPath: String, scope: CoroutineScope): CompletableDeferred<String> {
        val result = CompletableDeferred<String>()
        val bin = binary(customPath)
        if (bin == null) {
            result.completeExceptionally(IllegalStateException("cloudflared binary not found (see README)"))
            return result
        }
        try {
            val pb = ProcessBuilder(
                bin.path, "tunnel", "--url", "http://127.0.0.1:$port",
                "--no-autoupdate", "--protocol", "http2"
            ).redirectErrorStream(true)
            pb.environment()["HOME"] = ctx.filesDir.path
            pb.environment()["TMPDIR"] = ctx.cacheDir.path
            val p = pb.start()
            procs[id] = p
            scope.launch(Dispatchers.IO) {
                try {
                    p.inputStream.bufferedReader().forEachLine { line ->
                        urlRegex.find(line)?.let { result.complete(it.value) }
                    }
                } catch (_: Exception) {}
                result.completeExceptionally(IllegalStateException("cloudflared exited"))
                procs.remove(id)
            }
        } catch (e: Exception) {
            result.completeExceptionally(e)
        }
        return result
    }

    fun stop(id: String) { procs.remove(id)?.destroy() }
    fun stopAll() { procs.keys.toList().forEach { stop(it) } }
}
