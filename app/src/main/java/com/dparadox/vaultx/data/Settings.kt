package com.dparadox.vaultx.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.dparadox.vaultx.security.Crypto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.vxStore by preferencesDataStore("vaultx_settings")

class Settings(private val ctx: Context) {
    private object K {
        val tgToken = stringPreferencesKey("tg_token")
        val tgChat = stringPreferencesKey("tg_chat")
        val tgMode = stringPreferencesKey("tg_mode")
        val tgChatName = stringPreferencesKey("tg_chat_name")
        val tdId = stringPreferencesKey("td_api_id")
        val tdHash = stringPreferencesKey("td_api_hash")
        val tgBase = stringPreferencesKey("tg_base")
        val trashDays = intPreferencesKey("trash_days")
        val wifiOnly = booleanPreferencesKey("wifi_only")
        val charging = booleanPreferencesKey("charging_only")
        val backupOn = booleanPreferencesKey("backup_on")
        val backupInt = stringPreferencesKey("backup_interval")
        val folders = stringSetPreferencesKey("backup_folders")
        val theme = stringPreferencesKey("theme")
        val liquidGlass = booleanPreferencesKey("liquid_glass")
        val lock = booleanPreferencesKey("app_lock")
        val cfPath = stringPreferencesKey("cf_path")
        val shortcuts = stringSetPreferencesKey("custom_shortcuts")
        val terms = booleanPreferencesKey("terms_accepted")
        val dbAutoOn = booleanPreferencesKey("db_auto_on")
        val dbAutoInt = stringPreferencesKey("db_auto_interval")
        val dbLastMsg = stringPreferencesKey("db_last_msg")
        val uploadDelay = stringPreferencesKey("upload_delay")
        val ftpPort = intPreferencesKey("ftp_port")
        val ftpUser = stringPreferencesKey("ftp_user")
        val ftpPass = stringPreferencesKey("ftp_pass")
        val ftpRandom = booleanPreferencesKey("ftp_random")
        val ftpHidden = booleanPreferencesKey("ftp_hidden")
        val ftpReadOnly = booleanPreferencesKey("ftp_readonly")
        val gdClientId = stringPreferencesKey("gd_client_id")
        val gdSecret = stringPreferencesKey("gd_client_secret")
        val gdRefresh = stringPreferencesKey("gd_refresh")
        val gdAccess = stringPreferencesKey("gd_access")
        val gdExpiry = longPreferencesKey("gd_expiry")
        val gdEmail = stringPreferencesKey("gd_email")
    }

    private fun <T> f(k: Preferences.Key<T>, d: T): Flow<T> = ctx.vxStore.data.map { it[k] ?: d }
    private suspend fun <T> p(k: Preferences.Key<T>, v: T) { ctx.vxStore.edit { it[k] = v } }

    /** Bot token is stored encrypted with a Keystore key. */
    val tgToken: Flow<String> = ctx.vxStore.data.map { pr ->
        pr[K.tgToken]?.let { runCatching { Crypto.decryptString(it) }.getOrDefault("") } ?: ""
    }
    suspend fun setTgToken(v: String) = p(K.tgToken, if (v.isBlank()) "" else Crypto.encryptString(v.trim()))

    val tgMode = f(K.tgMode, "bot");                    suspend fun setTgMode(v: String) = p(K.tgMode, v)
    val tdApiId = f(K.tdId, "");                        suspend fun setTdApiId(v: String) = p(K.tdId, v.trim())
    val tdApiHash: Flow<String> = ctx.vxStore.data.map { pr ->
        pr[K.tdHash]?.let { runCatching { Crypto.decryptString(it) }.getOrDefault("") } ?: ""
    }
    suspend fun setTdApiHash(v: String) = p(K.tdHash, if (v.isBlank()) "" else Crypto.encryptString(v.trim()))
    val tgChatName = f(K.tgChatName, "");               suspend fun setTgChatName(v: String) = p(K.tgChatName, v)
    val tgChat = f(K.tgChat, "");                       suspend fun setTgChat(v: String) = p(K.tgChat, v.trim())
    val tgBase = f(K.tgBase, "https://api.telegram.org"); suspend fun setTgBase(v: String) = p(K.tgBase, v.trim().ifBlank { "https://api.telegram.org" })
    val trashDays = f(K.trashDays, 30);                 suspend fun setTrashDays(v: Int) = p(K.trashDays, v)
    val wifiOnly = f(K.wifiOnly, true);                 suspend fun setWifiOnly(v: Boolean) = p(K.wifiOnly, v)
    val chargingOnly = f(K.charging, false);            suspend fun setChargingOnly(v: Boolean) = p(K.charging, v)
    val backupEnabled = f(K.backupOn, false);           suspend fun setBackupEnabled(v: Boolean) = p(K.backupOn, v)
    val backupInterval = f(K.backupInt, "daily");       suspend fun setBackupInterval(v: String) = p(K.backupInt, v)
    val backupFolders = f(K.folders, emptySet<String>()); suspend fun setBackupFolders(v: Set<String>) = p(K.folders, v)
    val theme = f(K.theme, "system");                   suspend fun setTheme(v: String) = p(K.theme, v)
    val liquidGlass = f(K.liquidGlass, true);           suspend fun setLiquidGlass(v: Boolean) = p(K.liquidGlass, v)
    val appLock = f(K.lock, false);                     suspend fun setAppLock(v: Boolean) = p(K.lock, v)
    /** Custom Files shortcuts, each encoded as "createdAt|type|value|label" (type = dir or ext). */
    val shortcuts = f(K.shortcuts, emptySet<String>());   suspend fun setShortcuts(v: Set<String>) = p(K.shortcuts, v)
    val cfPath = f(K.cfPath, "");                       suspend fun setCfPath(v: String) = p(K.cfPath, v.trim())
    /** Privacy policy + terms accepted on first launch. */
    val termsAccepted = f(K.terms, false);              suspend fun setTermsAccepted(v: Boolean) = p(K.terms, v)
    /** Upload the upload-database backup to Telegram automatically (interval like "10m", "6h", "8d", or daily/weekly/monthly). */
    val dbAutoEnabled = f(K.dbAutoOn, false);           suspend fun setDbAutoEnabled(v: Boolean) = p(K.dbAutoOn, v)
    val dbAutoInterval = f(K.dbAutoInt, "daily");       suspend fun setDbAutoInterval(v: String) = p(K.dbAutoInt, v)
    /** "chatId|messageId" of the last pinned database backup, so the next one can replace its pin. */
    val dbLastMsg = f(K.dbLastMsg, "");                 suspend fun setDbLastMsg(v: String) = p(K.dbLastMsg, v)

    /** Pause between two Telegram uploads (flood-wait protection): "off", "3s", "40s", "5m", "1h" ... */
    val uploadDelay = f(K.uploadDelay, "off");          suspend fun setUploadDelay(v: String) = p(K.uploadDelay, v.trim().lowercase())

    // ---- FTP server ----
    val ftpPort = f(K.ftpPort, 2121);                   suspend fun setFtpPort(v: Int) = p(K.ftpPort, v)
    val ftpUser = f(K.ftpUser, "vaultx");               suspend fun setFtpUser(v: String) = p(K.ftpUser, v.trim().ifBlank { "vaultx" })
    val ftpPass = f(K.ftpPass, "");                     suspend fun setFtpPass(v: String) = p(K.ftpPass, v)
    val ftpRandom = f(K.ftpRandom, false);              suspend fun setFtpRandom(v: Boolean) = p(K.ftpRandom, v)
    val ftpHidden = f(K.ftpHidden, false);              suspend fun setFtpHidden(v: Boolean) = p(K.ftpHidden, v)
    val ftpReadOnly = f(K.ftpReadOnly, false);          suspend fun setFtpReadOnly(v: Boolean) = p(K.ftpReadOnly, v)

    // ---- Google Drive (your own OAuth "Desktop app" client; secret and tokens are encrypted) ----
    val gdClientId = f(K.gdClientId, "");               suspend fun setGdClientId(v: String) = p(K.gdClientId, v.trim())
    val gdSecret: Flow<String> = ctx.vxStore.data.map { pr ->
        pr[K.gdSecret]?.let { runCatching { Crypto.decryptString(it) }.getOrDefault("") } ?: ""
    }
    suspend fun setGdSecret(v: String) = p(K.gdSecret, if (v.isBlank()) "" else Crypto.encryptString(v.trim()))
    val gdRefresh: Flow<String> = ctx.vxStore.data.map { pr ->
        pr[K.gdRefresh]?.let { runCatching { Crypto.decryptString(it) }.getOrDefault("") } ?: ""
    }
    val gdAccess: Flow<String> = ctx.vxStore.data.map { pr ->
        pr[K.gdAccess]?.let { runCatching { Crypto.decryptString(it) }.getOrDefault("") } ?: ""
    }
    val gdExpiry = f(K.gdExpiry, 0L)
    val gdEmail = f(K.gdEmail, "");                     suspend fun setGdEmail(v: String) = p(K.gdEmail, v)
    suspend fun setGdTokens(refresh: String?, access: String, expiryAt: Long) {
        ctx.vxStore.edit {
            if (refresh != null) it[K.gdRefresh] = if (refresh.isBlank()) "" else Crypto.encryptString(refresh)
            it[K.gdAccess] = if (access.isBlank()) "" else Crypto.encryptString(access)
            it[K.gdExpiry] = expiryAt
        }
    }
}
