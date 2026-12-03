package com.dparadox.vaultx.share

import android.content.Context
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Runs one `cloudflared tunnel --url http://127.0.0.1:PORT` process per share link
 * (TryCloudflare quick tunnel: no account, domain or VPS).
 *
 * The process is supervised: when it exits after it was working (Android killed it, the network changed, ...)
 * it is started again with back-off. A quick tunnel gets a new address on every start, so [onUrl] reports it.
 *
 * The binary must be packaged as app/src/main/jniLibs/arm64-v8a/libcloudflared.so
 * so Android extracts it to nativeLibraryDir where it is executable. See README.md.
 */
class TunnelManager(private val ctx: Context) {
    private val procs = ConcurrentHashMap<String, Process>()
    private val stopped = ConcurrentHashMap.newKeySet<String>()
    private val urlRegex = Regex("https://(?!api\\.)[a-z0-9-]+\\.trycloudflare\\.com")

    private companion object {
        val EDGE_HOSTS = listOf("region1.v2.argotunnel.com", "region2.v2.argotunnel.com")
        const val EDGE_PORT = 7844
    }

    fun binary(custom: String): File? {
        if (custom.isNotBlank()) File(custom).takeIf { it.exists() }?.let { return it }
        return File(ctx.applicationInfo.nativeLibraryDir, "libcloudflared.so").takeIf { it.exists() }
    }

    /**
     * @param protocol "http2", "quic" or anything else for cloudflared's own choice (quic first, http2 as fallback)
     * @param onUrl called when a restarted tunnel got a new address
     * @param onState "active", "reconnecting" or "restarting"
     * @return completes with the first address, or fails when cloudflared exits before it had one
     */
    fun start(
        id: String, port: Int, customPath: String, protocol: String, scope: CoroutineScope,
        onUrl: (String) -> Unit = {}, onState: (String) -> Unit = {}
    ): CompletableDeferred<String> {
        val result = CompletableDeferred<String>()
        val bin = binary(customPath)
        if (bin == null) {
            result.completeExceptionally(IllegalStateException("cloudflared binary not found (see README)"))
            return result
        }
        stopped.remove(id)
        scope.launch(Dispatchers.IO) {
            var backoff = 3_000L
            while (!stopped.contains(id)) {
                try {
                    val args = mutableListOf(bin.path, "tunnel", "--url", "http://127.0.0.1:$port", "--no-autoupdate")
                    if (protocol == "http2" || protocol == "quic") { args.add("--protocol"); args.add(protocol) }
                    args.addAll(edgeArgs())
                    val pb = ProcessBuilder(args).redirectErrorStream(true)
                    pb.environment()["HOME"] = ctx.filesDir.path
                    pb.environment()["TMPDIR"] = ctx.cacheDir.path
                    val p = pb.start()
                    procs[id] = p
                    p.inputStream.bufferedReader().forEachLine { line ->
                        urlRegex.find(line)?.let {
                            backoff = 3_000L
                            if (!result.isCompleted) result.complete(it.value) else onUrl(it.value)
                        }
                        when {
                            line.contains("Registered tunnel connection") -> onState("active")
                            line.contains("Retrying connection") || line.contains("Unregistered tunnel connection") -> onState("reconnecting")
                        }
                    }
                } catch (e: Exception) {
                    if (!result.isCompleted) result.completeExceptionally(e)
                }
                procs.remove(id)
                if (stopped.contains(id)) break
                if (!result.isCompleted) {
                    result.completeExceptionally(IllegalStateException("cloudflared exited"))
                    break
                }
                onState("restarting")
                delay(backoff)
                backoff = minOf(backoff * 2, 30_000L)
            }
        }
        return result
    }

    /**
     * Runs ONE named tunnel (`cloudflared tunnel run --token ...`) for your own domain. The hostnames are added to the
     * tunnel through the Cloudflare API, so the process never has to restart when links come and go. Restarted with
     * back-off if it exits. Completes when the first connection to Cloudflare is registered.
     */
    fun startNamed(
        id: String, token: String, customPath: String, protocol: String, scope: CoroutineScope, onState: (String) -> Unit = {}
    ): CompletableDeferred<Unit> {
        val result = CompletableDeferred<Unit>()
        val bin = binary(customPath)
        if (bin == null) {
            result.completeExceptionally(IllegalStateException("cloudflared binary not found (see README)"))
            return result
        }
        stopped.remove(id)
        scope.launch(Dispatchers.IO) {
            var backoff = 3_000L
            while (!stopped.contains(id)) {
                var lastError = ""
                try {
                    val args = mutableListOf(bin.path, "tunnel", "--no-autoupdate")
                    if (protocol == "http2" || protocol == "quic") { args.add("--protocol"); args.add(protocol) }
                    args.addAll(edgeArgs())
                    args.addAll(listOf("run", "--token", token))
                    val pb = ProcessBuilder(args).redirectErrorStream(true)
                    pb.environment()["HOME"] = ctx.filesDir.path
                    pb.environment()["TMPDIR"] = ctx.cacheDir.path
                    val p = pb.start()
                    procs[id] = p
                    p.inputStream.bufferedReader().forEachLine { line ->
                        if (line.contains(" ERR ") || line.contains("error", ignoreCase = true)) lastError = line.takeLast(160)
                        when {
                            line.contains("Registered tunnel connection") -> {
                                backoff = 3_000L
                                if (!result.isCompleted) result.complete(Unit)
                                onState("active")
                            }
                            line.contains("Retrying connection") || line.contains("Unregistered tunnel connection") -> onState("reconnecting")
                        }
                    }
                } catch (e: Exception) {
                    if (!result.isCompleted) result.completeExceptionally(e)
                }
                procs.remove(id)
                if (stopped.contains(id)) break
                if (!result.isCompleted) {
                    result.completeExceptionally(IllegalStateException("cloudflared exited" + if (lastError.isNotBlank()) ": $lastError" else ""))
                    break
                }
                onState("restarting")
                delay(backoff)
                backoff = minOf(backoff * 2, 30_000L)
            }
        }
        return result
    }

    /**
     * cloudflared is a Go program. On Android there is no /etc/resolv.conf, so its own resolver falls back to
     * [::1]:53 and fails ("lookup _v2-origintunnel._tcp.argotunnel.com ... connection refused") before it can
     * reach Cloudflare. We resolve the edge hosts here, with Android's resolver, and pass the IPv4 addresses
     * with --edge, which makes cloudflared skip its own DNS lookup. Re-resolved on every (re)start.
     * Returns no arguments when resolution fails, so cloudflared then tries its default behaviour.
     */
    private fun edgeArgs(): List<String> {
        val ips = linkedSetOf<String>()
        for (host in EDGE_HOSTS) {
            runCatching { java.net.InetAddress.getAllByName(host) }.getOrNull()
                ?.filterIsInstance<java.net.Inet4Address>()
                ?.forEach { ips.add(it.hostAddress ?: return@forEach) }
        }
        return ips.flatMap { listOf("--edge", "$it:$EDGE_PORT") }
    }

    fun stop(id: String) {
        stopped.add(id)
        procs.remove(id)?.destroy()
    }

    fun stopAll() { procs.keys.toList().forEach { stop(it) } }
}
