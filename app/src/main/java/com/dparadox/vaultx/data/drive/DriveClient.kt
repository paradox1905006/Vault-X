package com.dparadox.vaultx.data.drive

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import com.dparadox.vaultx.data.GdAccount
import com.dparadox.vaultx.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Headers.Companion.headersOf
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.SecureRandom

data class DriveFile(
    val id: String, val name: String, val mime: String, val size: Long, val modified: Long, val webLink: String
) {
    val isFolder: Boolean get() = mime == FOLDER
    /** Google Docs / Sheets / Slides: no file content, they must be exported. */
    val isGoogleDoc: Boolean get() = mime.startsWith("application/vnd.google-apps.") && !isFolder
    val isTextEditable: Boolean
        get() = !isFolder && !isGoogleDoc && size <= 1_000_000L &&
            (mime.startsWith("text/") || mime == "application/json" || mime == "application/xml" || mime == "application/javascript" ||
                name.substringAfterLast('.', "").lowercase() in setOf("txt", "md", "json", "xml", "html", "htm", "css", "js", "csv", "log", "ini", "yml", "yaml", "srt", "vtt", "kt", "py", "sh"))

    companion object { const val FOLDER = "application/vnd.google-apps.folder" }
}

private class DriveBody(private val file: File, private val type: String, private val onProgress: ((Long) -> Unit)?) : RequestBody() {
    override fun contentType() = type.toMediaType()
    override fun contentLength() = file.length()
    override fun writeTo(sink: BufferedSink) {
        val out = sink.outputStream()
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            var sent = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                sent += n
                onProgress?.invoke(sent)
            }
        }
    }
}

/** Storage of the signed-in account in bytes. [limit] is 0 when the plan is unlimited. */
data class DriveStorage(val used: Long, val limit: Long, val trash: Long)

private class Tokens(val refresh: String, val access: String, val expiry: Long)

/**
 * Google Drive over the REST API. Sign-in uses the system browser and a loopback redirect (http://127.0.0.1:port),
 * so it works without Google Play services. You bring your own OAuth client of type "Desktop app".
 */
class DriveClient(private val http: OkHttpClient, private val settings: Settings) {
    private val tokenLock = Mutex()

    /** "" (idle), progress text, or an error message of the last sign-in. */
    val status: StateFlow<String> get() = _status
    private val _status = MutableStateFlow("")
    @Volatile private var pending: ServerSocket? = null

    suspend fun signedIn(): Boolean = settings.gdAccounts.first().isNotEmpty()

    private suspend fun active(): GdAccount {
        val all = settings.gdAccounts.first()
        val email = settings.gdActive.first()
        return all.firstOrNull { it.email == email } ?: all.firstOrNull() ?: throw IOException("Not signed in to Google Drive")
    }

    // ---------------------------------------------------------------- sign in / out

    fun cancelSignIn() {
        runCatching { pending?.close() }
        pending = null
        _status.value = ""
    }

    private fun b64url(b: ByteArray) = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

    /** Opens the Google sign-in page in the browser and waits (up to 5 minutes) for the redirect back to 127.0.0.1. */
    suspend fun signIn(ctx: Context): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val clientId = settings.gdClientId.first()
            val secret = settings.gdSecret.first()
            if (clientId.isBlank() || secret.isBlank()) throw IOException("Enter the OAuth client ID and client secret first")
            cancelSignIn()
            val server = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
            pending = server
            server.soTimeout = 5 * 60 * 1000
            val redirect = "http://127.0.0.1:${server.localPort}"
            val rnd = SecureRandom()
            val verifier = b64url(ByteArray(48).also { rnd.nextBytes(it) })
            val challenge = b64url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
            val state = b64url(ByteArray(16).also { rnd.nextBytes(it) })
            val url = "https://accounts.google.com/o/oauth2/v2/auth".toHttpUrl().newBuilder()
                .addQueryParameter("client_id", clientId)
                .addQueryParameter("redirect_uri", redirect)
                .addQueryParameter("response_type", "code")
                .addQueryParameter("scope", SCOPE)
                .addQueryParameter("code_challenge", challenge)
                .addQueryParameter("code_challenge_method", "S256")
                .addQueryParameter("state", state)
                .addQueryParameter("access_type", "offline")
                .addQueryParameter("prompt", "select_account consent")
                .build().toString()
            _status.value = "Waiting for Google sign-in in your browser…"
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

            try {
                var tries = 0
                while (tries++ < 8) {
                    val sock = server.accept()
                    sock.soTimeout = 15_000
                    sock.use { s ->
                        val line = BufferedReader(InputStreamReader(s.getInputStream())).readLine().orEmpty()
                        val path = line.split(' ').getOrNull(1).orEmpty()
                        val q = Uri.parse("http://127.0.0.1$path")
                        val code = q.getQueryParameter("code")
                        val err = q.getQueryParameter("error")
                        if (code == null && err == null) { respond(s, 404, "Not found"); return@use }
                        if (q.getQueryParameter("state") != state) { respond(s, 400, page(false, "State mismatch, please try again.")); throw IOException("Sign-in state mismatch") }
                        if (err != null) { respond(s, 200, page(false, "Google said: $err")); throw IOException("Google: $err") }
                        _status.value = "Finishing sign-in…"
                        val result = runCatching {
                            val t = exchange(clientId, secret, code!!, verifier, redirect)
                            val email = withContext(Dispatchers.IO) { emailOf(t.access) }.ifBlank { "account-${System.currentTimeMillis() % 100000}" }
                            settings.upsertGdAccount(GdAccount(email, t.refresh, t.access, t.expiry))
                            settings.setGdActive(email)
                        }
                        if (result.isFailure) {
                            respond(s, 200, page(false, result.exceptionOrNull()?.message ?: "Sign-in failed"))
                            throw result.exceptionOrNull()!!
                        }
                        respond(s, 200, page(true, "Google Drive is connected."))
                        // Try to bring Vault X forward; the page also links to vaultx://drive.
                        runCatching { ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                        tries = 100
                    }
                }
            } catch (e: SocketTimeoutException) {
                throw IOException("Sign-in timed out. Try again.")
            } finally {
                runCatching { server.close() }
                pending = null
            }
            _status.value = ""
        }.onFailure { _status.value = "Sign-in failed: ${it.message}" }
    }

    private fun respond(s: java.net.Socket, code: Int, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $code ${if (code == 200) "OK" else "Error"}\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        s.getOutputStream().write(head.toByteArray()); s.getOutputStream().write(bytes); s.getOutputStream().flush()
    }

    private fun page(ok: Boolean, msg: String): String =
        "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'><title>Vault X</title></head>" +
            "<body style='font-family:sans-serif;text-align:center;padding:40px'><h2>${if (ok) "✓" else "✗"} Vault X</h2><p>$msg</p>" +
            (if (ok) "<p><a href='vaultx://drive' style='font-size:20px'>Open Vault X</a></p><script>setTimeout(function(){location.href='vaultx://drive'},600)</script>" else "") +
            "</body></html>"

    private fun emailOf(access: String): String {
        val url = "$API/about".toHttpUrl().newBuilder().addQueryParameter("fields", "user(emailAddress)").build()
        http.newCall(Request.Builder().url(url).header("Authorization", "Bearer $access").build()).execute().use { r ->
            if (!r.isSuccessful) return ""
            return JSONObject(r.body?.string().orEmpty()).optJSONObject("user")?.optString("emailAddress").orEmpty()
        }
    }

    private fun exchange(clientId: String, secret: String, code: String, verifier: String, redirect: String): Tokens {
        val body = FormBody.Builder().add("client_id", clientId).add("client_secret", secret).add("code", code)
            .add("code_verifier", verifier).add("redirect_uri", redirect).add("grant_type", "authorization_code").build()
        val j = tokenCall(body)
        val refresh = j.optString("refresh_token")
        if (refresh.isEmpty()) throw IOException("Google did not return a refresh token. Remove Vault X in myaccount.google.com/permissions and sign in again.")
        val exp = System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000
        return Tokens(refresh, j.getString("access_token"), exp)
    }

    private fun tokenCall(body: FormBody): JSONObject {
        http.newCall(Request.Builder().url(TOKEN_URL).post(body).build()).execute().use { r ->
            val text = r.body?.string().orEmpty()
            val j = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
            if (!r.isSuccessful) throw IOException(j.optString("error_description").ifEmpty { j.optString("error").ifEmpty { "HTTP ${r.code}" } })
            return j
        }
    }

    /** Signs one account out (default: the active one) and switches to another signed-in account if there is one. */
    suspend fun signOut(email: String? = null) = withContext(Dispatchers.IO) {
        val all = settings.gdAccounts.first()
        val target = (if (email == null) active() else all.firstOrNull { it.email == email }) ?: return@withContext
        runCatching {
            http.newCall(Request.Builder().url("https://oauth2.googleapis.com/revoke").post(FormBody.Builder().add("token", target.refresh).build()).build()).execute().close()
        }
        settings.removeGdAccount(target.email)
        if (settings.gdActive.first() == target.email) settings.setGdActive(all.firstOrNull { it.email != target.email }?.email.orEmpty())
    }

    suspend fun switchTo(email: String) = settings.setGdActive(email)

    private suspend fun token(force: Boolean = false): String = tokenLock.withLock {
        val acc = active()
        val now = System.currentTimeMillis()
        if (!force && acc.access.isNotEmpty() && acc.expiry - 60_000L > now) return@withLock acc.access
        val body = FormBody.Builder().add("client_id", settings.gdClientId.first()).add("client_secret", settings.gdSecret.first())
            .add("refresh_token", acc.refresh).add("grant_type", "refresh_token").build()
        val j = withContext(Dispatchers.IO) { tokenCall(body) }
        val a = j.getString("access_token")
        settings.updateGdAccess(acc.email, a, now + j.optLong("expires_in", 3600) * 1000)
        a
    }

    // ---------------------------------------------------------------- REST helpers

    private fun errorOf(r: Response): String {
        val text = r.body?.string().orEmpty()
        val msg = runCatching { JSONObject(text).getJSONObject("error").getString("message") }.getOrNull()
        return msg ?: "HTTP ${r.code}"
    }

    private suspend fun <T> api(build: (String) -> Request, parse: (Response) -> T): T = withContext(Dispatchers.IO) {
        var res = http.newCall(build(token())).execute()
        if (res.code == 401) { res.close(); res = http.newCall(build(token(true))).execute() }
        res.use { r ->
            if (!r.isSuccessful) throw IOException(errorOf(r))
            parse(r)
        }
    }

    private fun authed(url: okhttp3.HttpUrl, t: String) = Request.Builder().url(url).header("Authorization", "Bearer $t")

    private fun json(o: JSONObject) = o.toString().toRequestBody("application/json; charset=utf-8".toMediaType())

    private fun fileOf(j: JSONObject) = DriveFile(
        id = j.getString("id"), name = j.optString("name"), mime = j.optString("mimeType"),
        size = j.optString("size").toLongOrNull() ?: 0L,
        modified = runCatching { java.time.Instant.parse(j.optString("modifiedTime")).toEpochMilli() }.getOrDefault(0L),
        webLink = j.optString("webViewLink")
    )

    suspend fun about(): String {
        val url = "$API/about".toHttpUrl().newBuilder().addQueryParameter("fields", "user(emailAddress,displayName)").build()
        return api({ t -> authed(url, t).build() }) { r ->
            val u = JSONObject(r.body!!.string()).optJSONObject("user")
            u?.optString("emailAddress").orEmpty()
        }
    }

    /** Files and folders inside [parent] ("root" = My Drive), or every file whose name contains [search]. */
    suspend fun list(parent: String, search: String? = null): List<DriveFile> {
        val q = if (search != null) "name contains '${search.replace("\\", "\\\\").replace("'", "\\'")}' and trashed=false"
        else "'$parent' in parents and trashed=false"
        return listQ(q)
    }

    private suspend fun listQ(q: String): List<DriveFile> {
        val out = ArrayList<DriveFile>()
        var page: String? = null
        do {
            val b = "$API/files".toHttpUrl().newBuilder()
                .addQueryParameter("q", q)
                .addQueryParameter("fields", "nextPageToken,files(id,name,mimeType,size,modifiedTime,webViewLink)")
                .addQueryParameter("pageSize", "1000")
                .addQueryParameter("orderBy", "folder,name")
            page?.let { b.addQueryParameter("pageToken", it) }
            val url = b.build()
            val j = api({ t -> authed(url, t).build() }) { r -> JSONObject(r.body!!.string()) }
            val arr = j.optJSONArray("files")
            if (arr != null) for (i in 0 until arr.length()) out += fileOf(arr.getJSONObject(i))
            page = j.optString("nextPageToken").ifEmpty { null }
        } while (page != null)
        return out
    }

    /** Used / total space of the active account (shared with Gmail and Google Photos) and how much of it is trash. */
    suspend fun storage(): DriveStorage {
        val url = "$API/about".toHttpUrl().newBuilder().addQueryParameter("fields", "storageQuota(limit,usage,usageInDriveTrash)").build()
        return api({ t -> authed(url, t).build() }) { r ->
            val q = JSONObject(r.body!!.string()).optJSONObject("storageQuota")
            DriveStorage(
                used = q?.optString("usage")?.toLongOrNull() ?: 0L,
                limit = q?.optString("limit")?.toLongOrNull() ?: 0L,
                trash = q?.optString("usageInDriveTrash")?.toLongOrNull() ?: 0L
            )
        }
    }

    /** Everything in the Drive trash. */
    suspend fun listTrash(): List<DriveFile> = listQ("trashed=true")

    suspend fun restore(id: String) {
        val url = "$API/files/$id".toHttpUrl().newBuilder().addQueryParameter("fields", "id").build()
        api({ t -> authed(url, t).patch(json(JSONObject().put("trashed", false))).build() }) { r -> r.body?.string() }
    }

    suspend fun deleteForever(id: String) {
        val url = "$API/files/$id".toHttpUrl()
        api({ t -> authed(url, t).delete().build() }) { r -> r.body?.string() }
    }

    /** Permanently deletes everything in the trash. */
    suspend fun emptyTrash() {
        val url = "$API/files/trash".toHttpUrl()
        api({ t -> authed(url, t).delete().build() }) { r -> r.body?.string() }
    }

    private fun exportMime(m: String) = when (m) {
        "application/vnd.google-apps.document" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "application/vnd.google-apps.spreadsheet" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "application/vnd.google-apps.presentation" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "application/vnd.google-apps.drawing" -> "image/png"
        else -> "application/pdf"
    }

    private fun exportExt(m: String) = when (m) {
        "application/vnd.google-apps.document" -> ".docx"
        "application/vnd.google-apps.spreadsheet" -> ".xlsx"
        "application/vnd.google-apps.presentation" -> ".pptx"
        "application/vnd.google-apps.drawing" -> ".png"
        else -> ".pdf"
    }

    /** Name to save the file under (Google Docs get an Office extension). */
    fun localName(f: DriveFile): String =
        (if (f.isGoogleDoc && !f.name.endsWith(exportExt(f.mime), true)) f.name + exportExt(f.mime) else f.name).replace('/', '_')

    suspend fun download(f: DriveFile, dest: File, onProgress: (Long, Long) -> Unit = { _, _ -> }): File {
        val url = if (f.isGoogleDoc) "$API/files/${f.id}/export".toHttpUrl().newBuilder().addQueryParameter("mimeType", exportMime(f.mime)).build()
        else "$API/files/${f.id}".toHttpUrl().newBuilder().addQueryParameter("alt", "media").build()
        return api({ t -> authed(url, t).build() }) { r ->
            val body = r.body!!
            val total = if (f.size > 0) f.size else body.contentLength()
            dest.parentFile?.mkdirs()
            body.byteStream().use { i ->
                dest.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = i.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n)
                        done += n
                        onProgress(done, total)
                    }
                }
            }
            dest
        }
    }

    suspend fun downloadBytes(f: DriveFile): ByteArray {
        val url = "$API/files/${f.id}".toHttpUrl().newBuilder().addQueryParameter("alt", "media").build()
        return api({ t -> authed(url, t).build() }) { r -> r.body!!.bytes() }
    }

    private suspend fun resumable(
        initUrl: okhttp3.HttpUrl, method: String, meta: JSONObject, type: String, length: Long, body: () -> RequestBody
    ): DriveFile {
        val session = api({ t ->
            authed(initUrl, t).header("X-Upload-Content-Type", type).header("X-Upload-Content-Length", length.toString())
                .method(method, json(meta)).build()
        }) { r -> r.header("Location") ?: throw IOException("Drive did not start the upload") }
        return api({ t -> Request.Builder().url(session).header("Authorization", "Bearer $t").put(body()).build() }) { r ->
            fileOf(JSONObject(r.body!!.string()))
        }
    }

    private val uploadFields = "id,name,mimeType,size,modifiedTime,webViewLink"

    /** Uploads [local] into [parent]; with [existingId] the content of that file is replaced instead. */
    suspend fun upload(local: File, parent: String, existingId: String? = null, onProgress: ((Long) -> Unit)? = null): DriveFile {
        val type = com.dparadox.vaultx.data.files.FileOps.mime(local).let { if (it == "*/*") "application/octet-stream" else it }
        val body = { DriveBody(local, type, onProgress) as RequestBody }
        return if (existingId == null) {
            val url = "$UPLOAD/files".toHttpUrl().newBuilder().addQueryParameter("uploadType", "resumable").addQueryParameter("fields", uploadFields).build()
            resumable(url, "POST", JSONObject().put("name", local.name).put("parents", org.json.JSONArray().put(parent)), type, local.length(), body)
        } else {
            val url = "$UPLOAD/files/$existingId".toHttpUrl().newBuilder().addQueryParameter("uploadType", "resumable").addQueryParameter("fields", uploadFields).build()
            resumable(url, "PATCH", JSONObject(), type, local.length(), body)
        }
    }

    /** Replaces the content of a text file (the in-app editor). */
    suspend fun updateBytes(id: String, bytes: ByteArray, mime: String): DriveFile {
        val type = mime.ifBlank { "text/plain" }
        val url = "$UPLOAD/files/$id".toHttpUrl().newBuilder().addQueryParameter("uploadType", "resumable").addQueryParameter("fields", uploadFields).build()
        return resumable(url, "PATCH", JSONObject(), type, bytes.size.toLong()) { bytes.toRequestBody(type.toMediaType()) }
    }

    suspend fun createFolder(name: String, parent: String): DriveFile {
        val url = "$API/files".toHttpUrl().newBuilder().addQueryParameter("fields", uploadFields).build()
        val meta = JSONObject().put("name", name).put("mimeType", DriveFile.FOLDER).put("parents", org.json.JSONArray().put(parent))
        return api({ t -> authed(url, t).post(json(meta)).build() }) { r -> fileOf(JSONObject(r.body!!.string())) }
    }

    suspend fun rename(id: String, name: String) {
        val url = "$API/files/$id".toHttpUrl().newBuilder().addQueryParameter("fields", "id").build()
        api({ t -> authed(url, t).patch(json(JSONObject().put("name", name))).build() }) { r -> r.body?.string() }
    }

    /** Moves to the Drive trash (can be restored there for 30 days). */
    suspend fun trash(id: String) {
        val url = "$API/files/$id".toHttpUrl().newBuilder().addQueryParameter("fields", "id").build()
        api({ t -> authed(url, t).patch(json(JSONObject().put("trashed", true))).build() }) { r -> r.body?.string() }
    }

    companion object {
        private const val API = "https://www.googleapis.com/drive/v3"
        private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
        private const val TOKEN_URL = "https://oauth2.googleapis.com/token"
        private const val SCOPE = "https://www.googleapis.com/auth/drive"
    }
}
