@file:OptIn(ExperimentalMaterial3Api::class)

package com.dparadox.vaultx.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dparadox.vaultx.VaultXApp
import com.dparadox.vaultx.data.files.FileOps
import com.dparadox.vaultx.share.ShareManager
import com.dparadox.vaultx.ui.MainViewModel
import com.dparadox.vaultx.ui.components.*
import com.dparadox.vaultx.ui.theme.VxColor
import com.dparadox.vaultx.ui.theme.VxOverline
import com.dparadox.vaultx.ui.theme.VxRadius
import com.dparadox.vaultx.ui.theme.VxSpace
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
        LazyColumn(
            contentPadding = PaddingValues(bottom = 132.dp),
            verticalArrangement = Arrangement.spacedBy(VxSpace.md)
        ) {
            item {
                VxTopAppBar(onSettings = { nav.navigate("settings") })
            }
            item {
                Box(Modifier.padding(horizontal = VxSpace.screen)) {
                    ShareHero(
                        links = links.size,
                        online = links.sumOf { it.online },
                        traffic = FileOps.formatSize(links.sumOf { it.traffic }),
                        onNew = { main.shareDraft = null; nav.navigate("newlink") },
                        onConsole = { nav.navigate("console") },
                        onFtp = { nav.navigate("ftp") },
                        onHelp = { nav.navigate("help") }
                    )
                }
            }
            item {
                Box(Modifier.padding(horizontal = VxSpace.screen)) {
                    BackgroundCard()
                }
            }
            item {
                VxSectionLabel(
                    text = "Your links",
                    modifier = Modifier.padding(horizontal = VxSpace.screen)
                )
            }
            if (links.isEmpty()) item {
                Box(Modifier.padding(horizontal = VxSpace.screen)) {
                    VxEmptyState(
                        icon = Icons.Rounded.Link,
                        title = "No active links yet",
                        message = "Tap New link, or select files in the Files tab and tap the share icon.",
                        actionLabel = "New link",
                        onAction = { main.shareDraft = null; nav.navigate("newlink") }
                    )
                }
            }
            items(links, key = { it.id }) { l ->
                VxCard(Modifier.fillMaxWidth().padding(horizontal = VxSpace.screen)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(l.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "Online ${l.online} · Traffic ${FileOps.formatSize(l.traffic)} · Wrong tries ${l.failed}/3",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        VxStatusPill(
                            label = if (l.paused) "Paused" else "Active",
                            tone = if (l.paused) VxTone.Warning else VxTone.Success
                        )
                    }

                    Spacer(Modifier.height(VxSpace.md))
                    UrlPillRow(
                        label = "Local",
                        url = l.localUrl,
                        locked = l.hasPassword
                    ) {
                        clipboard.setText(AnnotatedString(it))
                        Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show()
                    }
                    l.tunnelUrl?.let { tunnel ->
                        Spacer(Modifier.height(VxSpace.xs))
                        UrlPillRow(label = "Public", url = tunnel, locked = l.hasPassword) { u ->
                            clipboard.setText(AnnotatedString(u))
                            Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show()
                        }
                    }

                    val left = ((l.expiresAt - now) / 1000).coerceAtLeast(0)
                    Spacer(Modifier.height(VxSpace.sm))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.Timer, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "Expires in %dh %02dm %02ds · %s".format(
                                left / 3600, left % 3600 / 60, left % 60,
                                if (l.hasPassword) (if (l.username != null) "user: ${l.username}" else "password") else "no password"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(Modifier.height(VxSpace.md))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(VxSpace.sm)) {
                        FilledTonalButton(
                            onClick = { sl.share.setPaused(l.id, !l.paused) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(VxRadius.Button)
                        ) { Text(if (l.paused) "Resume" else "Pause", maxLines = 1) }
                        OutlinedButton(
                            onClick = { logsFor = l.id },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(VxRadius.Button)
                        ) { Text("Logs", maxLines = 1) }
                        FilledTonalButton(
                            onClick = { sl.share.kill(l.id, "deleted by user") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(VxRadius.Button),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = VxColor.Danger.copy(alpha = 0.14f),
                                contentColor = VxColor.Danger
                            )
                        ) { Text("Stop", maxLines = 1) }
                    }
                }
            }
        }
    }

    logsFor?.let { id ->
        val logs by produceState(emptyList<String>(), id) { while (true) { value = sl.share.logs(id).map { sl.share.format(it) }; delay(2000) } }
        AlertDialog(
            onDismissRequest = { logsFor = null },
            title = { Text("Access logs") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()).heightIn(max = 380.dp)) {
                    if (logs.isEmpty()) Text("No activity yet")
                    logs.forEach { Text(it, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace); Spacer(Modifier.height(6.dp)) }
                }
            },
            confirmButton = {
                TextButton({
                    scope.launch {
                        val f = sl.share.exportLogs(id)
                        Toast.makeText(ctx, "Saved ${f.path}", Toast.LENGTH_LONG).show()
                    }
                }) { Text("Export") }
            },
            dismissButton = { TextButton({ logsFor = null }) { Text("Close") } }
        )
    }
}

@Composable
private fun UrlPillRow(label: String, url: String, locked: Boolean, onCopy: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(VxRadius.Button))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(start = VxSpace.md, end = VxSpace.xs, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (locked) Icons.Rounded.Lock else Icons.Rounded.Public,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(VxSpace.sm))
        Column(Modifier.weight(1f)) {
            Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(url, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = { onCopy(url) }) { Icon(Icons.Rounded.ContentCopy, "Copy", modifier = Modifier.size(18.dp)) }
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
    if (!ignoring) VxCard(Modifier.fillMaxWidth()) {
        Text("Keep links alive in the background", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(4.dp))
        Text(
            "Android can stop sharing when the app is in the background. Allow unrestricted battery use. On Realme / Oppo / Xiaomi also turn on Auto-start and Background activity in App settings.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(VxSpace.md))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { runCatching { ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))) } },
                shape = RoundedCornerShape(VxRadius.Button)
            ) { Text("Allow") }
            OutlinedButton(
                onClick = { runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))) } },
                shape = RoundedCornerShape(VxRadius.Button)
            ) { Text("App settings") }
        }
    }
}

/** Hero card at the top of the Share tab matching Vault X design tokens. */
@Composable
private fun ShareHero(
    links: Int,
    online: Int,
    traffic: String,
    onNew: () -> Unit,
    onConsole: () -> Unit,
    onFtp: () -> Unit,
    onHelp: () -> Unit
) {
    VxHeroCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("ACTIVE LINKS", style = VxOverline, color = Color.White.copy(alpha = 0.78f))
                Text(links.toString(), style = MaterialTheme.typography.displaySmall, color = Color.White)
            }
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.18f))
                    .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(if (links > 0) VxColor.Success else Color.White.copy(alpha = 0.65f)))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (links > 0) "Tunnel online" else "Ready",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White
                )
            }
        }

        Spacer(Modifier.height(VxSpace.md))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(VxSpace.sm)) {
            HeroStatTile(Icons.Rounded.Visibility, "Online now", online.toString(), Modifier.weight(1f))
            HeroStatTile(Icons.Rounded.SwapVert, "Traffic today", traffic, Modifier.weight(1f))
        }

        Spacer(Modifier.height(VxSpace.md))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(VxSpace.sm)) {
            VxHeroSolidButton("New link", Icons.Rounded.AddLink, onNew, Modifier.weight(1f))
            VxHeroGlassButton("Tunnel console", Icons.Rounded.Terminal, onConsole, Modifier.weight(1f))
        }

        Spacer(Modifier.height(VxSpace.sm))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(VxSpace.sm)) {
            VxHeroGlassButton("FTP server", Icons.Rounded.Dns, onFtp, Modifier.weight(1f))
            VxHeroGlassButton("How it works", Icons.AutoMirrored.Rounded.HelpOutline, onHelp, Modifier.weight(1f))
        }
    }
}

@Composable
private fun HeroStatTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(VxRadius.Button))
            .background(Color.White.copy(alpha = 0.14f))
            .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(VxRadius.Button))
            .padding(VxSpace.md)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, tint = Color.White.copy(alpha = 0.78f), modifier = Modifier.size(15.dp))
            Text(label, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.78f), maxLines = 1)
        }
        Spacer(Modifier.height(4.dp))
        Text(value, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold), color = Color.White, maxLines = 1)
    }
}
