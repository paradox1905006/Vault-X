@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.dparadox.vaultx.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import android.os.Environment
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.dparadox.vaultx.VaultXApp
import com.dparadox.vaultx.work.BackupScheduler
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    com.dparadox.vaultx.ui.components.VxSectionLabel(title)
    com.dparadox.vaultx.ui.components.VxCard(Modifier.fillMaxWidth()) { Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = content) }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge); Switch(checked, onChange) }
}

@Composable
fun SettingsScreen(nav: NavController) {
    val ctx = LocalContext.current
    val sl = remember { (ctx.applicationContext as VaultXApp).sl }
    val s = sl.settings
    val scope = rememberCoroutineScope()

    val theme by s.theme.collectAsState("system")
    val liquidGlass by s.liquidGlass.collectAsState(true)
    val wifi by s.wifiOnly.collectAsState(true)
    val charging by s.chargingOnly.collectAsState(false)
    val backupOn by s.backupEnabled.collectAsState(false)
    val interval by s.backupInterval.collectAsState("daily")
    val folders by s.backupFolders.collectAsState(emptySet())
    val uploadDelay by s.uploadDelay.collectAsState("off")
    val trashDays by s.trashDays.collectAsState(30)
    val lock by s.appLock.collectAsState(false)

    var token by remember { mutableStateOf("") }
    var chat by remember { mutableStateOf("") }
    var base by remember { mutableStateOf("") }
    var cf by remember { mutableStateOf("") }
    var folderPicker by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf(false) }
    val chatStored by s.tgChat.collectAsState("")
    val chatName by s.tgChatName.collectAsState("")
    LaunchedEffect(chatStored) { chat = chatStored }
    fun openUrl(u: String) { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) } }
    val versionName = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty() }
    var tdId by remember { mutableStateOf("") }
    var tdHash by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    val mode by s.tgMode.collectAsState("bot")
    val tdStep by sl.td.step.collectAsState()
    val tdErr by sl.td.error.collectAsState()
    val codeHint by sl.td.codeHint.collectAsState()
    val nextWay by sl.td.nextCodeWay.collectAsState()
    LaunchedEffect(Unit) {
        token = s.tgToken.first(); chat = s.tgChat.first(); base = s.tgBase.first(); cf = s.cfPath.first()
        tdId = s.tdApiId.first(); tdHash = s.tdApiHash.first()
    }

    fun reschedule() { scope.launch { BackupScheduler.apply(ctx, s) } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall)
        Text("Telegram, appearance, security and storage", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Section("Theme") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("system" to "System", "light" to "Light", "dark" to "Dark", "amoled" to "AMOLED").forEach { (k, l) ->
                    FilterChip(theme == k, { scope.launch { s.setTheme(k) } }, { Text(l) })
                }
            }
            SwitchRow("Liquid Glass animation", liquidGlass) { scope.launch { s.setLiquidGlass(it) } }
        }

        Section("Telegram") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(mode == "bot", { scope.launch { s.setTgMode("bot") } }, { Text("Bot API") })
                FilterChip(mode == "tdlib", { scope.launch { s.setTgMode("tdlib") } }, { Text("TDLib (2 GB)") })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Upload destination", style = MaterialTheme.typography.labelMedium)
                    Text(chatName.ifBlank { if (chat.isBlank()) "Saved Messages / not chosen" else chat }, style = MaterialTheme.typography.titleSmall)
                }
                FilledTonalButton({ picker = true }) { Text("Choose / create") }
            }
            if (mode == "bot") OutlinedTextField(chat, { chat = it }, label = { Text("Chat ID (optional, or use Choose)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (picker) ChatPickerDialog(sl) { picker = false }
            if (mode == "bot") {
                Text("Create a bot with @BotFather, add it to your channel/group as admin, paste its token and the chat ID. Limits: 50 MB up / 20 MB down.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(token, { token = it }, label = { Text("Bot token") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(base, { base = it }, label = { Text("Bot API base URL") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text("Default: official server. Use your own telegram-bot-api server to lift the limits.") })
                Button({
                    scope.launch {
                        s.setTgToken(token); s.setTgChat(chat); s.setTgBase(base)
                        sl.telegram.getMe().fold({ Toast.makeText(ctx, "Saved. Bot: @$it", Toast.LENGTH_LONG).show() },
                            { Toast.makeText(ctx, "Saved, but: ${it.message}", Toast.LENGTH_LONG).show() })
                    }
                }) { Text("Save & test") }
            } else {
                Text("Uses your own Telegram account (files up to 2 GB). Get API ID and API hash once from my.telegram.org → API development tools.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(tdId, { tdId = it.filter(Char::isDigit) }, label = { Text("API ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(tdHash, { tdHash = it }, label = { Text("API hash") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ scope.launch { s.setTdApiId(tdId); s.setTdApiHash(tdHash); s.setTgChat(chat); sl.td.start() } }) { Text("Save & start login") }
                    if (tdStep == com.dparadox.vaultx.data.telegram.TdlibClient.Step.READY) OutlinedButton({ sl.td.logout() }) { Text("Log out") }
                }
                Text("Status: ${tdStep.name.lowercase().replace('_', ' ')}", style = MaterialTheme.typography.bodySmall)
                when (tdStep) {
                    com.dparadox.vaultx.data.telegram.TdlibClient.Step.WAIT_PHONE -> {
                        OutlinedTextField(phone, { phone = it }, label = { Text("Phone (+8801…)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Button({ sl.td.submitPhone(phone) }) { Text("Send code") }
                    }
                    com.dparadox.vaultx.data.telegram.TdlibClient.Step.WAIT_CODE -> {
                        if (codeHint.isNotBlank()) Text(codeHint, style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(code, { code = it.filter(Char::isDigit) }, label = { Text("Login code") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button({ sl.td.submitCode(code) }) { Text("Confirm code") }
                            OutlinedButton({ sl.td.resendCode() }) { Text(if (nextWay.isNotBlank()) "Resend via ${nextWay.substringBefore(" (")}" else "Resend code") }
                        }
                    }
                    com.dparadox.vaultx.data.telegram.TdlibClient.Step.WAIT_PASSWORD -> {
                        OutlinedTextField(pass, { pass = it }, label = { Text("2-step password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                        Button({ sl.td.submitPassword(pass) }) { Text("Confirm password") }
                    }
                    else -> {}
                }
                tdErr?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        }

        Section("Telegram upload delay") {
            Text(
                "Waits between two files so Telegram does not answer with a flood wait. If Telegram still asks for a pause, Vault X waits exactly that long and retries the file.",
                style = MaterialTheme.typography.bodySmall
            )
            DelayPicker(uploadDelay) { v -> scope.launch { s.setUploadDelay(v) } }
        }

        Section("Auto backup → Telegram") {
            SwitchRow("Enable scheduled backup", backupOn) { scope.launch { s.setBackupEnabled(it); reschedule() } }
            SwitchRow("Wi-Fi only (uploads and backups)", wifi) { scope.launch { s.setWifiOnly(it); reschedule() } }
            SwitchRow("Only while charging", charging) { scope.launch { s.setChargingOnly(it); reschedule() } }
            Text("Run backup", style = MaterialTheme.typography.labelLarge)
            IntervalPicker(interval) { v -> scope.launch { s.setBackupInterval(v); reschedule() } }
            folders.forEach { f ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(f, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    IconButton({ scope.launch { s.setBackupFolders(folders - f); reschedule() } }) { Icon(Icons.Rounded.Close, "Remove") }
                }
            }
            if (folders.isEmpty()) Text("No folders selected yet. Add one or more folders to back up.", style = MaterialTheme.typography.bodySmall)
            OutlinedButton({ folderPicker = true }) { Icon(Icons.Rounded.CreateNewFolder, null); Spacer(Modifier.width(6.dp)); Text("Add folder") }
            if (folderPicker) {
                val root = Environment.getExternalStorageDirectory()
                FolderPickerDialog(root, root, { folderPicker = false }) { picked ->
                    folderPicker = false
                    scope.launch { s.setBackupFolders(folders + picked.absolutePath); reschedule() }
                }
            }
        }

        Section("Share / Cloudflare") {
            OutlinedTextField(cf, { cf = it }, label = { Text("cloudflared path (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("Leave empty to use the binary bundled as libcloudflared.so (see README).") })
            OutlinedButton({ scope.launch { s.setCfPath(cf); Toast.makeText(ctx, "Saved", Toast.LENGTH_SHORT).show() } }) { Text("Save") }
        }

        Section("Recycle bin auto-cleanup") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(7 to "7 days", 15 to "15 days", 30 to "30 days", 0 to "Never").forEach { (d, l) ->
                    FilterChip(trashDays == d, { scope.launch { s.setTrashDays(d) } }, { Text(l) })
                }
            }
            OutlinedButton({ nav.navigate("trash") }) { Text("Open recycle bin") }
        }

        Section("Security") {
            SwitchRow("App lock (biometric / device PIN)", lock) { scope.launch { s.setAppLock(it) } }
            OutlinedButton({ nav.navigate("vault") }) { Text("Open secret vault") }
            Text("Bot token is encrypted with an Android Keystore key. Vault files use AES-256-GCM.", style = MaterialTheme.typography.bodySmall)
        }
        Section("Help & about") {
            Button({ nav.navigate("help") }, Modifier.fillMaxWidth()) { Text("How to use Vault X") }
            OutlinedButton({ nav.navigate("privacy") }, Modifier.fillMaxWidth()) { Text("Privacy policy & terms") }
            Text("Vault X $versionName", style = MaterialTheme.typography.titleSmall)
            Text("Developer: D.Paradox")
            OutlinedButton({ openUrl("https://t.me/paradoxical_store") }, Modifier.fillMaxWidth()) { Text("Official Telegram channel") }
            Text("t.me/paradoxical_store", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
            OutlinedButton({ openUrl("https://t.me/Parad0x1905006") }, Modifier.fillMaxWidth()) { Text("Developer on Telegram") }
            Text("t.me/Parad0x1905006", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        }
        Spacer(Modifier.height(40.dp))
    }
}
