@file:OptIn(ExperimentalMaterial3Api::class)

package com.dparadox.vaultx.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.dparadox.vaultx.VaultXApp
import com.dparadox.vaultx.data.files.FileOps
import com.dparadox.vaultx.share.ShareManager
import com.dparadox.vaultx.ui.MainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ShareScreen(main: MainViewModel, nav: androidx.navigation.NavController) {
    val ctx = LocalContext.current
    val sl = remember { (ctx.applicationContext as VaultXApp).sl }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val links by produceState(emptyList<ShareManager.LinkUi>()) { while (true) { value = sl.share.snapshot(); delay(1000) } }
    val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(1000) } }
    var logsFor by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 100.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                ShareHero(
                    links = links.size, online = links.sumOf { it.online }, traffic = FileOps.formatSize(links.sumOf { it.traffic }),
                    onNew = { main.shareDraft = null; nav.navigate("newlink") },
                    onConsole = { nav.navigate("console") },
                    onFtp = { nav.navigate("ftp") },
                    onHelp = { nav.navigate("help") }
                )
            }
            item { BackgroundCard() }
            if (links.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Link, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.outline)
                    Text("No active links yet", style = MaterialTheme.typography.titleMedium)
                    Text("Tap New link, or select files in the Files tab and tap the share icon.", color = MaterialTheme.colorScheme.outline, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            items(links, key = { it.id }) { l ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(l.name, style = MaterialTheme.typography.titleMedium)
                        UrlRow("Local", l.localUrl) { clipboard.setText(AnnotatedString(it)); Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show() }
                        l.tunnelUrl?.let { UrlRow("Public", it) { u -> clipboard.setText(AnnotatedString(u)); Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show() } }
                        val left = ((l.expiresAt - now) / 1000).coerceAtLeast(0)
                        Text("Status: ${if (l.paused) "paused" else l.status}")
                        Text("Expires in %d:%02d:%02d • Traffic %s • Online %d • Wrong tries %d/3 • %s".format(
                            left / 3600, left % 3600 / 60, left % 60, FileOps.formatSize(l.traffic), l.online, l.failed,
                            if (l.hasPassword) (if (l.username != null) "user: ${l.username}" else "password") else "no password"), style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton({ sl.share.setPaused(l.id, !l.paused) }) { Text(if (l.paused) "Resume" else "Pause") }
                            OutlinedButton({ logsFor = l.id }) { Text("Logs") }
                            OutlinedButton({ sl.share.kill(l.id, "deleted by user") }) { Text("Delete") }
                        }
                    }
                }
            }
        }
        FloatingActionButton({ main.shareDraft = null; nav.navigate("newlink") }, Modifier.align(Alignment.BottomEnd).padding(16.dp)) { Icon(Icons.Rounded.Add, "New link") }
    }

    logsFor?.let { id ->
        val logs by produceState(emptyList<String>(), id) { while (true) { value = sl.share.logs(id).map { sl.share.format(it) }; delay(2000) } }
        AlertDialog(onDismissRequest = { logsFor = null }, title = { Text("Access logs") },
            text = { Column(Modifier.verticalScroll(rememberScrollState()).heightIn(max = 380.dp)) {
                if (logs.isEmpty()) Text("No activity yet")
                logs.forEach { Text(it, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace); Spacer(Modifier.height(6.dp)) } } },
            confirmButton = { TextButton({ scope.launch { val f = sl.share.exportLogs(id); Toast.makeText(ctx, "Saved ${f.path}", Toast.LENGTH_LONG).show() } }) { Text("Export") } },
            dismissButton = { TextButton({ logsFor = null }) { Text("Close") } })
    }
}

@Composable
private fun UrlRow(label: String, url: String, onCopy: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(label, style = MaterialTheme.typography.labelSmall); Text(url, style = MaterialTheme.typography.bodyMedium) }
        IconButton({ onCopy(url) }) { Icon(Icons.Rounded.ContentCopy, "Copy") }
    }
}

@Composable
private fun BackgroundCard() {
    val ctx = LocalContext.current
    val ignoring by produceState(true) {
        while (true) {
            value = runCatching { ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName) }.getOrDefault(true)
            delay(2000)
        }
    }
    if (!ignoring) Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Keep links alive in the background", style = MaterialTheme.typography.titleSmall)
            Text("Android can stop sharing when the app is in the background. Allow unrestricted battery use. On Realme / Oppo / Xiaomi also turn on Auto-start and Background activity in App settings.",
                style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ runCatching { ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))) } }) { Text("Allow") }
                OutlinedButton({ runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))) } }) { Text("App settings") }
            }
        }
    }
}

/** Big card at the top of the Share tab: what Share does, live numbers and the main buttons. */
@Composable
private fun ShareHero(links: Int, online: Int, traffic: String, onNew: () -> Unit, onConsole: () -> Unit, onFtp: () -> Unit, onHelp: () -> Unit) {
    Card(
        Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer)
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                    Icon(Icons.Rounded.Share, null, Modifier.padding(14.dp).size(30.dp))
                }
                Column {
                    Text("Share", style = MaterialTheme.typography.headlineSmall)
                    Text("Your phone is the server. Pick files or folders, get a link.", style = MaterialTheme.typography.bodyMedium)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HeroStat("Links", links.toString(), Modifier.weight(1f))
                HeroStat("Online", online.toString(), Modifier.weight(1f))
                HeroStat("Traffic", traffic, Modifier.weight(1f))
            }
            Button(onNew, Modifier.fillMaxWidth().height(52.dp)) {
                Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(8.dp)); Text("New link")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(onConsole, Modifier.weight(1f)) { Icon(Icons.Rounded.Terminal, null); Spacer(Modifier.width(6.dp)); Text("Tunnel console", maxLines = 1) }
                FilledTonalButton(onFtp, Modifier.weight(1f)) { Icon(Icons.Rounded.Dns, null); Spacer(Modifier.width(6.dp)); Text("FTP server", maxLines = 1) }
            }
            OutlinedButton(onHelp, Modifier.fillMaxWidth()) { Icon(Icons.AutoMirrored.Rounded.HelpOutline, null); Spacer(Modifier.width(6.dp)); Text("How sharing works") }
        }
    }
}

@Composable
private fun HeroStat(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)) {
        Column(Modifier.padding(vertical = 10.dp, horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}
