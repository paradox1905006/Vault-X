package com.dparadox.vaultx.share

import com.dparadox.vaultx.data.files.FileOps
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.http.content.*
import io.ktor.server.plugins.origin
import io.ktor.server.plugins.partialcontent.PartialContent
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class LinkState(
    val id: String, val roots: List<File>, val username: String?, val password: String?, val expiresAt: Long, val port: Int
) {
    @Volatile var paused = false
    @Volatile var localUrl = ""
    @Volatile var tunnelUrl: String? = null
    @Volatile var status = "starting"
    val failed = AtomicInteger(0)
    val traffic = AtomicLong(0)
    val sessions: MutableSet<String> = ConcurrentHashMap.newKeySet()
    val recentIps = ConcurrentHashMap<String, Long>()
    var server: ApplicationEngine? = null
}

/** One embedded Ktor (CIO) server per share link: own port, password, expiry, folder and logs. */
object ShareServer {
    private const val COOKIE = "vx_s"
    private const val MAX_FAILS = 3

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    private fun enc(seg: String) = URLEncoder.encode(seg, "UTF-8").replace("+", "%20")
    private fun href(prefix: String, rel: String) = prefix + rel.split('/').joinToString("/") { enc(it) }

    private fun relOf(s: LinkState, f: File): String {
        val c = f.canonicalPath
        // a symlink that points outside the shared folder must not crash the listing (resolve() refuses to serve it)
        val root = s.roots.firstOrNull { c == it.canonicalPath || c.startsWith(it.canonicalPath + File.separator) }
            ?: return (s.roots.firstOrNull { f.path.startsWith(it.path + File.separator) }?.let { it.name + f.path.removePrefix(it.path) } ?: f.name)
        return root.name + c.removePrefix(root.canonicalPath).replace(File.separatorChar, '/')
    }

    private fun resolve(s: LinkState, rel: String): File? {
        val parts = rel.split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        val root = s.roots.firstOrNull { it.name == parts[0] } ?: return null
        var f = root
        for (p in parts.drop(1)) { if (p == "..") return null; f = File(f, p) }
        val rc = root.canonicalPath; val fc = f.canonicalPath
        return if ((fc == rc || fc.startsWith(rc + File.separator)) && f.exists()) f else null
    }

    private const val CSS = """
        :root{color-scheme:dark light}
        body{font-family:system-ui,sans-serif;margin:0;background:#101018;color:#e8e8f0}
        header{padding:16px 20px;background:#1b1b2f;position:sticky;top:0}
        header a{color:#9fa8ff;text-decoration:none} h1{font-size:18px;margin:0 0 8px}
        main{max-width:900px;margin:0 auto;padding:12px}
        .row{display:flex;align-items:center;gap:12px;padding:12px 14px;margin:6px 0;background:#1b1b2f;border-radius:16px;color:inherit;text-decoration:none}
        .row b,.row .n{flex:1;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;color:#e8e8f0;text-decoration:none}
        .row small{color:#9a9ab0} .dl{color:#9fa8ff;text-decoration:none;font-size:18px}
        input{width:100%;box-sizing:border-box;padding:12px;border-radius:14px;border:1px solid #333;background:#16161f;color:inherit;margin:8px 0}
        button{padding:12px 20px;border:0;border-radius:14px;background:#6b76ff;color:#fff;font-size:16px}
        .err{color:#ff8a8a}
    """

    private fun page(title: String, body: String) =
        "<!doctype html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>" +
            "<title>${esc(title)}</title><style>$CSS</style></head><body>$body</body></html>"

    private fun loginPage(err: String?, askUser: Boolean) = page(
        "Vault X",
        "<main><h1>🔒 Vault X</h1><form method='post' action='/login'>" +
            (if (askUser) "<input name='username' placeholder='Username' autocomplete='username' autocapitalize='none' autofocus>" else "") +
            "<input type='password' name='password' placeholder='Password' autocomplete='current-password'" + (if (askUser) "" else " autofocus") + ">" +
            (if (err != null) "<p class='err'>${esc(err)}</p>" else "") +
            "<button>Open</button></form></main>"
    )

    private fun icon(f: File) = when (FileOps.kind(f)) {
        com.dparadox.vaultx.data.files.FileKind.IMAGE -> "🖼️"
        com.dparadox.vaultx.data.files.FileKind.VIDEO -> "🎬"
        com.dparadox.vaultx.data.files.FileKind.AUDIO -> "🎵"
        com.dparadox.vaultx.data.files.FileKind.PDF -> "📕"
        com.dparadox.vaultx.data.files.FileKind.ARCHIVE -> "🗜️"
        else -> "📄"
    }

    private fun listing(s: LinkState, rel: String, entries: List<File>, q: String): String {
        val crumbs = StringBuilder("<a href='/'>Home</a>")
        var acc = ""
        rel.split('/').filter { it.isNotEmpty() }.forEach {
            acc += (if (acc.isEmpty()) "" else "/") + it
            crumbs.append(" / <a href='${href("/b/", acc)}'>${esc(it)}</a>")
        }
        val rows = entries.joinToString("") { f ->
            val r = relOf(s, f)
            if (f.isDirectory) "<a class='row' href='${href("/b/", r)}'><span>📁</span><b>${esc(f.name)}</b></a>"
            else "<div class='row'><span>${icon(f)}</span><a class='n' target='_blank' href='${href("/f/", r)}'>${esc(f.name)}</a>" +
                "<small>${FileOps.formatSize(f.length())}</small><a class='dl' href='${href("/f/", r)}?dl=1'>⬇</a></div>"
        }
        val search = if (rel.isNotEmpty()) "<form method='get'><input name='q' placeholder='Search in this folder' value='${esc(q)}'></form>" else ""
        return page("Vault X", "<header><h1>Vault X</h1>$crumbs</header><main>$search$rows" +
            (if (entries.isEmpty()) "<p><small>Empty</small></p>" else "") + "</main>")
    }

    private fun ip(call: ApplicationCall) =
        call.request.header("CF-Connecting-IP") ?: call.request.header("X-Forwarded-For")?.substringBefore(',')?.trim()
            ?: call.request.origin.remoteHost

    private fun eq(a: String, b: String) = java.security.MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    private fun credsOk(s: LinkState, u: String, p: String): Boolean {
        val pw = s.password ?: return false
        val user = s.username
        return eq(p, pw) && (user == null || eq(u, user))
    }

    private fun basicCreds(call: ApplicationCall): Pair<String, String>? {
        val h = call.request.header(HttpHeaders.Authorization) ?: return null
        if (!h.startsWith("Basic ", ignoreCase = true)) return null
        return try {
            val d = String(java.util.Base64.getDecoder().decode(h.substring(6).trim()), Charsets.UTF_8)
            val i = d.indexOf(':')
            if (i < 0) null else d.substring(0, i) to d.substring(i + 1)
        } catch (e: Exception) { null }
    }

    private fun loginJson(msg: String?, redirect: String?) = JSONObject().apply {
        if (redirect != null) put("redirect", redirect)
        if (msg != null) put("message", msg)
    }.toString()

    fun start(
        s: LinkState,
        loginHtml: String,
        log: (ip: String, ua: String, event: String, detail: String) -> Unit,
        onKill: (String) -> Unit
    ): ApplicationEngine {
        // CIO closes a connection after 45 s without traffic by default, which cut slow downloads (the browser then
        // showed "paused" / "failed"). Keep connections open for up to an hour instead.
        val server = embeddedServer(CIO, port = s.port, host = "0.0.0.0", configure = { connectionIdleTimeoutSeconds = 3600 }) {
            install(PartialContent)

            intercept(ApplicationCallPipeline.Plugins) {
                val path = call.request.path()
                if (System.currentTimeMillis() > s.expiresAt) {
                    call.respondText(page("Expired", "<main><h1>Link expired</h1></main>"), ContentType.Text.Html, HttpStatusCode.Gone)
                    finish(); return@intercept
                }
                if (s.paused) {
                    call.respondText(page("Paused", "<main><h1>Link paused</h1></main>"), ContentType.Text.Html, HttpStatusCode.ServiceUnavailable)
                    finish(); return@intercept
                }
                if (s.password != null && path != "/login") {
                    val c = call.request.cookies[COOKIE]
                    val cookieOk = c != null && c in s.sessions
                    if (!cookieOk) {
                        // Browsers use the login form (cookie); wget/curl/players may send HTTP Basic credentials.
                        val basic = basicCreds(call)
                        if (basic == null || !credsOk(s, basic.first, basic.second)) {
                            var blocked = false
                            if (basic != null) {
                                val n = s.failed.incrementAndGet()
                                log(ip(call), call.request.userAgent().orEmpty(), "LOGIN_FAILED", "basic auth attempt $n/$MAX_FAILS")
                                if (n >= MAX_FAILS) { blocked = true; onKill(s.id) }
                            }
                            when {
                                blocked -> call.respondText("Too many attempts. Link disabled.", status = HttpStatusCode.Forbidden)
                                path.startsWith("/f/") -> {
                                    call.response.header(HttpHeaders.WWWAuthenticate, "Basic realm=\"Vault X\", charset=\"UTF-8\"")
                                    call.respondText("Authentication required", status = HttpStatusCode.Unauthorized)
                                }
                                else -> call.respondRedirect("/login")
                            }
                            finish(); return@intercept
                        }
                    }
                }
                s.recentIps[ip(call)] = System.currentTimeMillis()
            }

            routing {
                get("/login") { call.respondText(loginHtml.replace("__NEED_USER__", (s.username != null).toString()), ContentType.Text.Html) }
                post("/login") {
                    val raw = call.receiveText()
                    var user = ""; var pw = ""
                    if (raw.trimStart().startsWith("{")) {
                        runCatching { val j = JSONObject(raw); user = j.optString("username"); pw = j.optString("password") }
                    } else {
                        val form = raw.parseUrlEncodedParameters()
                        user = form["username"].orEmpty(); pw = form["password"].orEmpty()
                    }
                    val cip = ip(call); val ua = call.request.userAgent().orEmpty()
                    if (s.password == null || credsOk(s, user, pw)) {
                        val tok = UUID.randomUUID().toString()
                        s.sessions.add(tok)
                        call.response.cookies.append(COOKIE, tok, path = "/", httpOnly = true)
                        log(cip, ua, "LOGIN_OK", if (s.username != null) "user=${user.take(40)}" else "")
                        call.respondText(loginJson(null, "/"), ContentType.Application.Json)
                    } else {
                        val n = s.failed.incrementAndGet()
                        log(cip, ua, "LOGIN_FAILED", "user='${user.take(40)}' attempt $n/$MAX_FAILS")
                        if (n >= MAX_FAILS) {
                            call.respondText(loginJson("Too many attempts. This link has been disabled.", null), ContentType.Application.Json, HttpStatusCode.Forbidden)
                            onKill(s.id)
                        } else call.respondText(
                            loginJson((if (s.username != null) "Wrong username or password" else "Wrong password") + " ($n/$MAX_FAILS)", null),
                            ContentType.Application.Json, HttpStatusCode.Unauthorized
                        )
                    }
                }
                get("/") {
                    if (s.roots.size == 1 && s.roots[0].isDirectory) call.respondRedirect(href("/b/", s.roots[0].name))
                    else call.respondText(listing(s, "", s.roots, ""), ContentType.Text.Html)
                }
                get("/b/{p...}") {
                    val rel = call.parameters.getAll("p")?.joinToString("/").orEmpty()
                    val f = resolve(s, rel)
                    when {
                        f == null -> call.respondText(page("404", "<main><h1>Not found</h1></main>"), ContentType.Text.Html, HttpStatusCode.NotFound)
                        f.isFile -> call.respondRedirect(href("/f/", rel))
                        else -> {
                            val q = call.request.queryParameters["q"].orEmpty()
                            val entries = if (q.isNotBlank()) f.walkTopDown().filter { it != f && it.name.contains(q, true) }.take(200).toList()
                            else FileOps.list(f, false, com.dparadox.vaultx.data.files.SortMode.NAME)
                            call.respondText(listing(s, rel, entries, q), ContentType.Text.Html)
                        }
                    }
                }
                get("/f/{p...}") {
                    val rel = call.parameters.getAll("p")?.joinToString("/").orEmpty()
                    val f = resolve(s, rel)
                    if (f == null || !f.isFile) {
                        call.respondText(page("404", "<main><h1>Not found</h1></main>"), ContentType.Text.Html, HttpStatusCode.NotFound)
                    } else {
                        val range = call.request.header(HttpHeaders.Range)
                        if (range == null || range.startsWith("bytes=0-")) {
                            log(ip(call), call.request.userAgent().orEmpty(), "DOWNLOAD", rel)
                            s.traffic.addAndGet(f.length())
                        }
                        if (call.request.queryParameters["dl"] == "1") {
                            call.response.header(
                                HttpHeaders.ContentDisposition,
                                ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, f.name).toString()
                            )
                        }
                        call.respond(LocalFileContent(f, ContentType.defaultForFile(f)))
                    }
                }
            }
        }
        server.start(wait = false)
        return server
    }
}
