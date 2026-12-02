package com.dparadox.vaultx.share

import android.app.Application
import android.os.Environment
import com.dparadox.vaultx.data.Settings
import com.dparadox.vaultx.data.db.AccessLog
import com.dparadox.vaultx.data.db.AppDatabase
import com.dparadox.vaultx.data.db.ShareLink
import com.dparadox.vaultx.data.files.FileOps
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class ShareManager(
    private val app: Application, private val db: AppDatabase,
    private val scope: CoroutineScope, private val settings: Settings
) {
    private val states = ConcurrentHashMap<String, LinkState>()
    private val tunnel = TunnelManager(app)
    private val loginHtml by lazy { app.assets.open("login.html").bufferedReader().use { it.readText() } }
    val ssh = SshTunnel(scope, File(app.filesDir, "ssh"))

    data class LinkUi(
        val id: String, val name: String, val localUrl: String, val tunnelUrl: String?,
        val expiresAt: Long, val paused: Boolean, val traffic: Long, val failed: Int,
        val hasPassword: Boolean, val status: String, val online: Int, val username: String?
    )

    private fun freePort() = ServerSocket(0).use { it.localPort }

    private fun lanIp(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
            .firstOrNull { !it.isLoopbackAddress && it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()

    private fun log(id: String, ip: String, ua: String, event: String, detail: String) {
        scope.launch(Dispatchers.IO) {
            runCatching { db.logDao().insert(AccessLog(linkId = id, ip = ip, userAgent = ua, event = event, detail = detail, at = System.currentTimeMillis())) }
        }
    }

    suspend fun create(paths: List<String>, username: String?, password: String?, minutes: Int, useTunnel: Boolean): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val roots = paths.map { File(it) }.filter { it.exists() }.distinctBy { it.name }
                require(roots.isNotEmpty()) { "Nothing to share" }
                require(username.isNullOrBlank() || !password.isNullOrBlank()) { "A password is required when a username is set" }
                val id = UUID.randomUUID().toString().take(8)
                val port = freePort()
                val s = LinkState(id, roots, username?.trim()?.takeIf { it.isNotEmpty() }, password?.takeIf { it.isNotBlank() }, System.currentTimeMillis() + minutes * 60_000L, port)
                s.server = ShareServer.start(s, loginHtml, { ip, ua, ev, d -> s.recentIps[ip] = System.currentTimeMillis(); log(id, ip, ua, ev, d) }) { kill(it, "too many wrong passwords") }
                s.localUrl = "http://${lanIp() ?: "127.0.0.1"}:$port"
                states[id] = s
                ShareService.sync(app, true)
                db.shareDao().insert(ShareLink(id, roots.joinToString { it.name }, s.password != null, s.expiresAt, true, System.currentTimeMillis()))
                if (useTunnel) {
                    s.status = "opening tunnel…"
                    var url: String? = null
                    var err = ""
                    try {
                        val d = tunnel.start(id, port, settings.cfPath.first(), scope)
                        url = withTimeout(25_000) { d.await() }
                    } catch (e: Exception) { tunnel.stop(id); err = "cloudflared: ${e.message}" }
                    if (url == null) {
                        s.status = "trying SSH tunnel…"
                        try {
                            val d = ssh.start(id, port, reconnect = true,
                                onUrl = { u -> s.tunnelUrl = u; s.status = "active" },
                                onDown = { s.status = "tunnel dropped, reconnecting…" })
                            url = withTimeout(70_000) { d.await() }
                        } catch (e: Exception) { ssh.stop(id); err += " | ssh: ${e.message}" }
                    }
                    if (url != null) { s.tunnelUrl = url; s.status = "active" } else s.status = "local only: $err"
                } else s.status = "active (local network)"
                scope.launch { delay(maxOf(0L, s.expiresAt - System.currentTimeMillis())); kill(id, "expired") }
                id
            }
        }

    fun kill(id: String, reason: String) {
        val s = states.remove(id) ?: return
        log(id, "-", "-", "LINK_DISABLED", reason)
        tunnel.stop(id)
        ssh.stop(id)
        scope.launch(Dispatchers.IO) {
            runCatching { s.server?.stop(200, 500) }
            runCatching { db.shareDao().deactivate(id) }
        }
        if (states.isEmpty()) ShareService.sync(app, false)
    }

    fun killAll() { states.keys.toList().forEach { kill(it, "stopped") } }

    fun setPaused(id: String, paused: Boolean) { states[id]?.let { it.paused = paused; log(id, "-", "-", if (paused) "PAUSED" else "RESUMED", "") } }

    fun tunnelBinary(custom: String): File? = tunnel.binary(custom)

    fun activeCount() = states.size

    fun snapshot(): List<LinkUi> {
        val now = System.currentTimeMillis()
        return states.values.sortedBy { it.expiresAt }.map { s ->
            LinkUi(s.id, s.roots.joinToString { it.name }, s.localUrl, s.tunnelUrl, s.expiresAt, s.paused,
                s.traffic.get(), s.failed.get(), s.password != null, s.status,
                s.recentIps.values.count { now - it < 60_000 }, s.username)
        }
    }

    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    suspend fun logs(id: String): List<AccessLog> = db.logDao().forLink(id)

    fun format(l: AccessLog) = "${fmt.format(Date(l.at))}  ${l.event}  ${l.ip}  ${l.detail}  [${l.userAgent.take(60)}]"

    suspend fun exportLogs(id: String): File = withContext(Dispatchers.IO) {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "VaultX").apply { mkdirs() }
        val f = FileOps.unique(dir, "share_log_$id.txt")
        f.writeText(logs(id).reversed().joinToString("\n") { format(it) })
        f
    }
}
