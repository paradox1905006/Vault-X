package com.dparadox.vaultx.stream

import android.content.Context
import com.dparadox.vaultx.ServiceLocator
import com.dparadox.vaultx.data.db.TgUpload
import com.dparadox.vaultx.security.VxCrypt
import io.ktor.http.*
import io.ktor.http.content.OutgoingContent
import io.ktor.server.application.*
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.utils.io.ByteWriteChannel
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Plays a video that sits in a Telegram channel in a web browser, without downloading the whole file first.
 * The browser asks this small local web server for byte ranges (HTTP Range); each range is fetched from Telegram
 * through TDLib on demand (and decrypted on the fly when the upload was encrypted). Works with TDLib mode only.
 *
 * The page / video links contain a random one-time token. The server listens on every network interface, so the
 * Wi-Fi link also works on another device on the same Wi-Fi; a 127.0.0.1 link only works on this phone.
 */
object StreamServer {
    private class Session(
        val name: String, val mime: String, val tdId: Int, val encSize: Long, val plainSize: Long,
        val key: ByteArray?, val prefix: ByteArray?
    )

    /** [local] works on this phone only; [wifi] (when allowed and a Wi-Fi address exists) works on every device on the same Wi-Fi. */
    data class Links(val token: String, val local: String, val wifi: String?)

    private val sessions = ConcurrentHashMap<String, Session>()
    private var server: ApplicationEngine? = null
    private var port = 0
    @Volatile private var wifiOn = true
    @Volatile private var lastHit = 0L
    private var watchdog: Job? = null
    private const val PLAIN_STEP = 2 * 1024 * 1024
    private const val IDLE_MS = 30 * 60_000L

    val active: Boolean get() = server != null

    fun lanIp(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
            .firstOrNull { !it.isLoopbackAddress && it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()

    private fun mimeOf(name: String) = when (name.substringAfterLast('.', "").lowercase()) {
        "mp4", "m4v" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        "avi" -> "video/x-msvideo"
        "3gp" -> "video/3gpp"
        "ts" -> "video/mp2t"
        else -> "video/mp4"
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** Prepares one uploaded video for streaming and returns its page links. */
    suspend fun open(ctx: Context, sl: ServiceLocator, u: TgUpload): Result<Links> = runCatching {
        require(sl.settings.tgMode.first() == "tdlib") { "Streaming needs TDLib mode (Settings → Telegram → Mode)" }
        val file = sl.td.streamOpen(u.fileId)
        require(file.size > 0) { "Telegram did not report the file size" }
        val encrypted = VxCrypt.isEncryptedName(u.fileName)
        var key: ByteArray? = null
        var prefix: ByteArray? = null
        if (encrypted) {
            val head = sl.td.streamRead(file.tdId, 0, VxCrypt.HEADER_LEN, file.size)
            val (kid, pre) = VxCrypt.parseHeader(head)
            key = sl.settings.encRing.first().keyFor(kid) ?: throw VxCrypt.MissingKeyException(kid)
            prefix = pre
        }
        val plainName = VxCrypt.plainName(u.fileName)
        register(ctx, sl, Session(
            plainName, mimeOf(plainName), file.tdId, file.size,
            if (encrypted) VxCrypt.plainSize(file.size) else file.size, key, prefix
        ))
    }

    /** Streams the video of a pasted Telegram message link (public channel / group, or a chat you are in). */
    suspend fun openLink(ctx: Context, sl: ServiceLocator, url: String): Result<Links> = runCatching {
        require(sl.settings.tgMode.first() == "tdlib") { "Streaming needs TDLib mode (Settings → Telegram → Mode)" }
        require(url.contains("t.me/") || url.contains("telegram.me/")) { "Paste a Telegram message link, like https://t.me/channel/123" }
        val l = sl.td.streamResolveLink(url.trim())
        register(ctx, sl, Session(l.name, if (l.mime.startsWith("video/")) l.mime else mimeOf(l.name), l.tdId, l.size, l.size, null, null))
    }

    private suspend fun register(ctx: Context, sl: ServiceLocator, session: Session): Links {
        val token = UUID.randomUUID().toString().replace("-", "").take(16)
        sessions[token] = session
        ensureServer(ctx.applicationContext, sl)
        lastHit = System.currentTimeMillis()
        return links(token)!!
    }

    fun nameOf(token: String): String = sessions[token]?.name.orEmpty()

    /** Current page links of a stream (they follow the "other devices on Wi-Fi" switch). */
    fun links(token: String): Links? {
        if (!sessions.containsKey(token) || port == 0) return null
        val wifi = if (wifiOn) lanIp()?.let { "http://$it:$port/watch/$token" } else null
        return Links(token, "http://127.0.0.1:$port/watch/$token", wifi)
    }

    /** Lets other devices on the same Wi-Fi open the links (on) or only this phone (off). Running streams keep their links. */
    suspend fun setWifi(sl: ServiceLocator, on: Boolean) {
        sl.settings.setStreamWifi(on)
        wifiOn = on
        if (server != null) {
            runCatching { server?.stop(200, 500) }
            server = null
            startEngine(sl)
        }
    }

    private suspend fun ensureServer(ctx: Context, sl: ServiceLocator) {
        if (server != null) return
        wifiOn = sl.settings.streamWifi.first()
        port = ServerSocket(0).use { it.localPort }
        startEngine(sl)
        StreamService.start(ctx)
        watchdog = sl.scope.launch {
            while (true) {
                delay(60_000)
                if (System.currentTimeMillis() - lastHit > IDLE_MS) { stopAll(ctx, sl); break }
            }
        }
    }

    private fun startEngine(sl: ServiceLocator) {
        server = embeddedServer(CIO, port = port, host = if (wifiOn) "0.0.0.0" else "127.0.0.1", configure = { connectionIdleTimeoutSeconds = 3600 }) {
            routing {
                get("/watch/{t}") {
                    lastHit = System.currentTimeMillis()
                    val t = call.parameters["t"].orEmpty()
                    val s = sessions[t]
                    if (s == null) call.respondText(page("Link closed", "<div class='msg'>This stream has ended. Open it again from Vault X.</div>"), ContentType.Text.Html, HttpStatusCode.NotFound)
                    else call.respondText(playerPage(t, s), ContentType.Text.Html)
                }
                get("/v/{t}") {
                    lastHit = System.currentTimeMillis()
                    val s = sessions[call.parameters["t"].orEmpty()]
                    if (s == null) { call.respondText("Not found", status = HttpStatusCode.NotFound); return@get }
                    serve(call, sl, s)
                }
            }
        }.also { it.start(wait = false) }
    }

    private suspend fun serve(call: ApplicationCall, sl: ServiceLocator, s: Session) {
        val total = s.plainSize
        val rangeHeader = call.request.header(HttpHeaders.Range)
        var start = 0L
        var end = total - 1
        if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
            val spec = rangeHeader.removePrefix("bytes=").substringBefore(',').trim()
            val a = spec.substringBefore('-')
            val b = spec.substringAfter('-', "")
            if (a.isEmpty()) start = (total - (b.toLongOrNull() ?: 0L)).coerceAtLeast(0)
            else { start = a.toLongOrNull() ?: 0L; if (b.isNotEmpty()) end = minOf(b.toLongOrNull() ?: end, total - 1) }
            if (start >= total || start > end) {
                call.response.header(HttpHeaders.ContentRange, "bytes */$total")
                call.respondText("", status = HttpStatusCode.RequestedRangeNotSatisfiable)
                return
            }
        }
        val partial = rangeHeader != null
        call.response.header(HttpHeaders.AcceptRanges, "bytes")
        call.response.header(HttpHeaders.CacheControl, "no-store")
        if (partial) call.response.header(HttpHeaders.ContentRange, "bytes $start-$end/$total")
        val from = start
        val to = end
        call.respond(object : OutgoingContent.WriteChannelContent() {
            override val contentLength: Long = to - from + 1
            override val contentType: ContentType = ContentType.parse(s.mime)
            override val status: HttpStatusCode = if (partial) HttpStatusCode.PartialContent else HttpStatusCode.OK
            override suspend fun writeTo(channel: ByteWriteChannel) {
                runCatching { pump(sl, s, from, to, channel) }   // the browser closes the connection when the user seeks: not an error
            }
        })
    }

    /** Sends plain bytes [start, end] to the browser, fetching the next piece from Telegram while the current one is being sent. */
    private suspend fun pump(sl: ServiceLocator, s: Session, start: Long, end: Long, out: ByteWriteChannel) = coroutineScope {
        val td = sl.td
        if (s.key == null) {
            val count = ((end - start + 1 + PLAIN_STEP - 1) / PLAIN_STEP).toInt()
            fun fetch(i: Int): Deferred<ByteArray> = async {
                val off = start + i.toLong() * PLAIN_STEP
                td.streamRead(s.tdId, off, minOf(PLAIN_STEP.toLong(), end - off + 1).toInt(), s.encSize)
            }
            var cur = fetch(0)
            for (i in 0 until count) {
                val data = cur.await()
                if (i + 1 < count) cur = fetch(i + 1)
                lastHit = System.currentTimeMillis()
                out.writeFully(data, 0, data.size)
            }
        } else {
            val chunk = VxCrypt.CHUNK_PLAIN.toLong()
            val unit = VxCrypt.CHUNK_SEALED.toLong()
            val lastIdx = (s.encSize - VxCrypt.HEADER_LEN + unit - 1) / unit - 1
            val first = start / chunk
            val last = end / chunk
            fun fetch(idx: Long): Deferred<ByteArray> = async {
                val encOff = VxCrypt.HEADER_LEN + idx * unit
                val sealed = td.streamRead(s.tdId, encOff, unit.toInt(), s.encSize)
                VxCrypt.decryptChunk(s.key, s.prefix!!, idx, idx == lastIdx, sealed)
            }
            var cur = fetch(first)
            for (idx in first..last) {
                val plain = cur.await()
                if (idx + 1 <= last) cur = fetch(idx + 1)
                val cs = idx * chunk
                val a = (maxOf(start, cs) - cs).toInt()
                val b = (minOf(end, cs + plain.size - 1) - cs).toInt() + 1
                lastHit = System.currentTimeMillis()
                if (b > a) out.writeFully(plain, a, b - a)
            }
        }
    }

    /** Stops the server, forgets every stream and frees TDLib's cached video data. */
    suspend fun stopAll(ctx: Context, sl: ServiceLocator) {
        watchdog?.cancel(); watchdog = null
        val ids = sessions.values.map { it.tdId }.distinct()
        sessions.clear()
        runCatching { server?.stop(200, 500) }
        server = null
        ids.forEach { sl.td.streamClose(it) }
        StreamService.stop(ctx)
    }

    // ---------------------------------------------------------------------------------------------------------
    // Web player page (same look as the share pages)
    // ---------------------------------------------------------------------------------------------------------
    private const val CSS = """
        :root{--bg:#0a0a0a;--card:#111;--line:rgba(255,255,255,.09);--text:#f4f4f4;--muted:#8b8b8b;--ok:#4ade80;--danger:#ff6b6b;
          --sans:"Inter",system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;--display:"Inter Tight","Inter",system-ui,sans-serif;
          --mono:"JetBrains Mono",ui-monospace,SFMono-Regular,Menlo,monospace}
        *{box-sizing:border-box;margin:0;padding:0}
        body{background:var(--bg);color:var(--text);font-family:var(--sans);-webkit-font-smoothing:antialiased;min-height:100dvh}
        .grid{position:fixed;inset:0;z-index:0;pointer-events:none;background-image:linear-gradient(rgba(255,255,255,.045) 1px,transparent 1px),linear-gradient(90deg,rgba(255,255,255,.045) 1px,transparent 1px);background-size:64px 64px;-webkit-mask-image:radial-gradient(ellipse 80% 60% at 50% 20%,#000 30%,transparent 100%);mask-image:radial-gradient(ellipse 80% 60% at 50% 20%,#000 30%,transparent 100%)}
        .wrap{position:relative;z-index:1;max-width:980px;margin:0 auto;padding:max(18px,env(safe-area-inset-top)) 16px max(28px,env(safe-area-inset-bottom))}
        .bar{display:flex;align-items:center;justify-content:space-between;margin-bottom:16px}
        .logo{font-family:var(--display);font-weight:800;font-size:20px;letter-spacing:-.045em}
        .status{display:inline-flex;align-items:center;gap:8px;font-family:var(--mono);font-size:10.5px;letter-spacing:.14em;text-transform:uppercase;color:var(--muted)}
        .status i{width:7px;height:7px;border-radius:50%;background:var(--ok)}
        .player{background:#000;border:1px solid var(--line);border-radius:22px;overflow:hidden;box-shadow:0 40px 80px -30px rgba(0,0,0,.9)}
        video{display:block;width:100%;max-height:78dvh;background:#000;outline:0}
        h1{font-family:var(--display);font-weight:700;font-size:clamp(20px,5vw,30px);letter-spacing:-.03em;margin:18px 2px 6px;word-break:break-word}
        .meta{font-family:var(--mono);font-size:11px;letter-spacing:.1em;text-transform:uppercase;color:var(--muted);margin:0 2px 14px}
        .speeds{display:flex;gap:8px;flex-wrap:wrap}
        .speeds button{font:500 13px var(--mono);color:var(--muted);background:var(--card);border:1px solid var(--line);border-radius:999px;padding:8px 14px;cursor:pointer;transition:.2s}
        .speeds button.on,.speeds button:hover{color:#0a0a0a;background:#fff;border-color:#fff}
        .err{display:none;margin-top:14px;padding:14px 16px;background:rgba(255,107,107,.08);border:1px solid rgba(255,107,107,.25);border-radius:14px;color:var(--danger);font-size:13.5px;line-height:1.5}
        .err.show{display:block}
        .msg{margin:28vh auto 0;max-width:420px;text-align:center;background:var(--card);border:1px solid var(--line);border-radius:24px;padding:28px;color:var(--muted);line-height:1.5}
    """

    private fun page(title: String, body: String) =
        "<!doctype html><html lang='en'><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1,viewport-fit=cover'>" +
            "<meta name='theme-color' content='#0a0a0a'><title>${esc(title)}</title>" +
            "<link href='https://fonts.googleapis.com/css2?family=Inter+Tight:wght@600;700;800&family=Inter:wght@400;500;600&family=JetBrains+Mono:wght@400;500&display=swap' rel='stylesheet'>" +
            "<style>$CSS</style></head><body><div class='grid'></div><div class='wrap'>$body</div></body></html>"

    private fun playerPage(token: String, s: Session): String {
        val size = com.dparadox.vaultx.data.files.FileOps.formatSize(s.plainSize)
        val ext = s.name.substringAfterLast('.', "video").uppercase()
        val script = """
            (function(){
              var v=document.getElementById('v'),e=document.getElementById('e');
              v.addEventListener('error',function(){e.classList.add('show')});
              [].forEach.call(document.querySelectorAll('.speeds button'),function(b){
                b.addEventListener('click',function(){v.playbackRate=parseFloat(b.getAttribute('data-r'));
                  [].forEach.call(document.querySelectorAll('.speeds button'),function(x){x.classList.toggle('on',x===b)});});
              });
            })();
        """
        return page(
            s.name + " — Vault X",
            "<div class='bar'><div class='logo'>Vault X</div><div class='status'><i></i>Streaming from Telegram</div></div>" +
                "<div class='player'><video id='v' controls autoplay playsinline preload='auto' src='/v/$token'></video></div>" +
                "<h1>${esc(s.name)}</h1><div class='meta'>$ext · $size</div>" +
                "<div class='speeds'>" + listOf("0.5", "0.75", "1", "1.25", "1.5", "2").joinToString("") {
                    "<button data-r='$it'${if (it == "1") " class='on'" else ""}>${it}x</button>"
                } + "</div>" +
                "<div class='err' id='e'>This browser could not play this file. The video codec or container may not be supported " +
                "(for example HEVC or some MKV audio). Try another browser such as Chrome or Firefox, or download the file in Vault X.</div>" +
                "<script>$script</script>"
        )
    }
}
