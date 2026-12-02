@file:OptIn(ExperimentalMaterial3Api::class)

package com.dparadox.vaultx.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.dparadox.vaultx.VaultXApp
import com.dparadox.vaultx.ftp.FtpService
import kotlinx.coroutines.launch
import java.security.SecureRandom

/** "Access from network": starts an FTP server so other apps (and computers) can use the files of this phone. */
@Composable
fun FtpScreen(nav: NavController) {
    val ctx = LocalContext.current
    val s = remember { (ctx.applicationContext as VaultXApp).sl.settings }
    val scope = rememberCoroutineScope()
    val savedPort by s.ftpPort.collectAsState(2121)
    val savedUser by s.ftpUser.collectAsState("vaultx")
    val savedPass by s.ftpPass.collectAsState("")
    val random by s.ftpRandom.collectAsState(false)
    val hidden by s.ftpHidden.collectAsState(false)
    val readOnly by s.ftpReadOnly.collectAsState(false)
    val info by FtpService.state.collectAsState()
    val error by FtpService.error.collectAsState()

    var portText by remember(savedPort) { mutableStateOf(savedPort.toString()) }
    var userText by remember(savedUser) { mutableStateOf(savedUser) }
    var passText by remember(savedPass) { mutableStateOf(savedPass) }

    fun copy(text: String) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("ftp", text))
        Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show()
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Access from network") }, navigationIcon = {
            IconButton({ nav.popBackStack() }) { Icon(Icons.Rounded.ArrowBack, "Back") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "Starts an FTP server on this phone. In another app or computer, add an FTP connection with the address shown below.",
                style = MaterialTheme.typography.bodyMedium
            )
            val running = info != null
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(random, { v -> scope.launch { s.setFtpRandom(v) } }, enabled = !running)
                Text("Random password")
            }
            OutlinedTextField(
                portText, { portText = it.filter { c -> c.isDigit() }.take(5) }, label = { Text("Port (1024–65535)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), enabled = !running, modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(userText, { userText = it.trim() }, label = { Text("Username") }, singleLine = true, enabled = !running, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                passText, { passText = it }, label = { Text(if (random) "Password (random on start)" else "Password") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), enabled = !running && !random, modifier = Modifier.fillMaxWidth()
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(hidden, { v -> scope.launch { s.setFtpHidden(v) } }, enabled = !running)
                Text("Show hidden files")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(readOnly, { v -> scope.launch { s.setFtpReadOnly(v) } }, enabled = !running)
                Text("Read only (no upload, delete or rename)")
            }

            error?.let { Text("Could not start: $it", color = MaterialTheme.colorScheme.error) }

            if (!running) {
                Button({
                    val port = portText.toIntOrNull()
                    if (port == null || port !in 1024..65535) { Toast.makeText(ctx, "Port must be between 1024 and 65535", Toast.LENGTH_LONG).show(); return@Button }
                    val pw = if (random) "%06d".format(SecureRandom().nextInt(1_000_000)) else passText
                    if (pw.isEmpty()) { Toast.makeText(ctx, "Enter a password", Toast.LENGTH_LONG).show(); return@Button }
                    val user = userText.ifBlank { "vaultx" }
                    scope.launch {
                        s.setFtpPort(port); s.setFtpUser(user)
                        if (!random) s.setFtpPass(pw)
                        FtpService.start(ctx, port, user, pw, hidden, readOnly)
                    }
                }, Modifier.fillMaxWidth()) { Text("Start service") }
            } else {
                OutlinedButton({ FtpService.stop(ctx) }, Modifier.fillMaxWidth()) { Text("Stop service") }
            }

            info?.let { i ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Server is running", style = MaterialTheme.typography.titleMedium)
                        if (i.addresses.isEmpty()) Text("No network address found. Connect to Wi-Fi or turn on the hotspot.")
                        i.addresses.forEach { a ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(a, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                                IconButton({ copy(a) }) { Icon(Icons.Rounded.ContentCopy, "Copy") }
                            }
                        }
                        Text("Username: ${i.user}")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Password: ${i.pass}", Modifier.weight(1f))
                            IconButton({ copy(i.pass) }) { Icon(Icons.Rounded.ContentCopy, "Copy password") }
                        }
                        if (i.readOnly) Text("Read only", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            Text(
                "FTP is not encrypted. Use it only on a network you trust (your home Wi-Fi or your own hotspot) and stop the service when you are done. " +
                    "Other apps connect with an FTP client; passive mode is supported.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline
            )
        }
    }
}
