package com.dparadox.vaultx.share

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * Settings for sharing under your own domain with a Cloudflare named tunnel.
 * The tunnel token (from the Cloudflare Zero Trust dashboard) carries the account id and tunnel id.
 */
data class DomainConfig(val domain: String, val tunnelToken: String, val apiToken: String, val accountId: String, val tunnelId: String) {
    /** DNS target for the wildcard record: CNAME  *  →  this. */
    val cnameTarget: String get() = "$tunnelId.cfargotunnel.com"

    companion object {
        /** Finds the token in pasted text (a bare token, or the whole "cloudflared ... run --token eyJ..." command). */
        fun extractToken(text: String): String? = Regex("eyJ[A-Za-z0-9+/=_-]{20,}").find(text)?.value

        fun cleanDomain(text: String): String =
            text.trim().lowercase().removePrefix("https://").removePrefix("http://").removePrefix("*.").substringBefore('/').trim('.')

        fun validDomain(d: String) = Regex("^[a-z0-9-]+(\\.[a-z0-9-]+)+$").matches(d)

        fun ids(token: String): Pair<String, String>? {
            val raw = runCatching { String(Base64.decode(token, Base64.DEFAULT), Charsets.UTF_8) }.getOrNull()
                ?: runCatching { String(Base64.decode(token, Base64.URL_SAFE), Charsets.UTF_8) }.getOrNull() ?: return null
            val j = runCatching { JSONObject(raw) }.getOrNull() ?: return null
            val a = j.optString("a"); val t = j.optString("t")
            return if (a.isNotEmpty() && t.isNotEmpty()) a to t else null
        }

        fun parse(domainText: String, tokenText: String, apiToken: String): DomainConfig? {
            val domain = cleanDomain(domainText)
            if (!validDomain(domain) || apiToken.isBlank()) return null
            val token = extractToken(tokenText) ?: return null
            val (a, t) = ids(token) ?: return null
            return DomainConfig(domain, token, apiToken.trim(), a, t)
        }
    }
}

/** The two Cloudflare API calls Vault X needs: which hostname goes to which local port, and a health check. */
object CloudflareApi {
    private const val BASE = "https://api.cloudflare.com/client/v4"
    private val json = "application/json".toMediaType()

    private fun checked(r: Response): JSONObject {
        val text = r.body?.string().orEmpty()
        val j = runCatching { JSONObject(text) }.getOrNull()
        if (!r.isSuccessful || j?.optBoolean("success") != true) {
            val msg = j?.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
            throw IOException(if (msg.isNullOrBlank()) "Cloudflare answered HTTP ${r.code}" else msg)
        }
        return j
    }

    /** Replaces the whole ingress of the tunnel: one rule per hostname → http://127.0.0.1:port, then a 404 rule. */
    suspend fun putIngress(http: OkHttpClient, cfg: DomainConfig, rules: List<Pair<String, Int>>) = withContext(Dispatchers.IO) {
        val ingress = JSONArray()
        rules.forEach { (host, port) -> ingress.put(JSONObject().put("hostname", host).put("service", "http://127.0.0.1:$port")) }
        ingress.put(JSONObject().put("service", "http_status:404"))
        val body = JSONObject().put("config", JSONObject().put("ingress", ingress)).toString().toRequestBody(json)
        val req = Request.Builder().url("$BASE/accounts/${cfg.accountId}/cfd_tunnel/${cfg.tunnelId}/configurations")
            .header("Authorization", "Bearer ${cfg.apiToken}").put(body).build()
        http.newCall(req).execute().use { checked(it) }
        Unit
    }

    /** "name (status)" of the tunnel, or an exception with Cloudflare's message. */
    suspend fun tunnelInfo(http: OkHttpClient, cfg: DomainConfig): String = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("$BASE/accounts/${cfg.accountId}/cfd_tunnel/${cfg.tunnelId}")
            .header("Authorization", "Bearer ${cfg.apiToken}").build()
        val res = http.newCall(req).execute().use { checked(it) }.optJSONObject("result")
        "${res?.optString("name").orEmpty()} (${res?.optString("status").orEmpty()})"
    }
}
