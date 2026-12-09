@file:OptIn(ExperimentalMaterial3Api::class)

package com.dparadox.vaultx.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.dparadox.vaultx.VaultXApp
import com.dparadox.vaultx.data.chatKey
import com.dparadox.vaultx.data.db.TgUpload
import com.dparadox.vaultx.data.files.FileOps
import com.dparadox.vaultx.security.VxCrypt
import com.dparadox.vaultx.stream.StreamServer
import com.dparadox.vaultx.work.FileParts
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val VIDEO_EXT = setOf("mp4", "mkv", "webm", "mov", "m4v", "avi", "3gp", "ts")

private fun plainNameOf(u: TgUpload) = VxCrypt.plainName(u.fileName)

/** Videos only; files that were split into parts cannot be streamed as one piece. */
private fun isStreamable(u: TgUpload): Boolean {
    val n = plainNameOf(u)
    return n.substringAfterLast('.', "").lowercase() in VIDEO_EXT && FileParts.parse(u.fileName) == null && FileParts.parse(n) == null
}

private fun browse(ctx: Context, url: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { Toast.makeText(ctx, "No browser found", Toast.LENGTH_SHORT).show() }
}

/**
 * Cloud → Stream: the videos (mp4, mkv, …) that were uploaded to your channels. Pick one and it plays in the browser
 * straight from Telegram, without downloading the file first. Search by name, filter by channel.
 */
@Composable
fun StreamScreen(nav: NavController) {
    val ctx = LocalContext.current
    val sl = remember { (ctx.applicationContext as VaultXApp).sl }
    val scope = rememberCoroutineScope()
    val uploads by sl.db.tgDao().all().collectAsState(emptyList())
    val targets by sl.db.targetDao().all().collectAsState(emptyList())
    val mode by sl.settings.tgMode.collectAsState("bot")
    val activeChat by sl.settings.tgChat.collectAsState("")
    var query by rememberSaveable { mutableStateOf("") }
    var channel by rememberSaveable { mutableStateOf("") }      // "" = the channel Vault X is using now
    var busy by remember { mutableStateOf("") }
    var links by remember { mutableStateOf<StreamServer.Links?>(null) }
    var link by remember { mutableStateOf("") }
    val wifiAllowed by sl.settings.streamWifi.collectAsState(true)

    val videos = remember(uploads) { uploads.filter { isStreamable(it) } }
    fun title(key: String) = if (key == "me") "Saved Messages" else targets.firstOrNull { it.chatId == key }?.title ?: key
    val channels = remember(videos, targets) { videos.groupBy { it.chatId }.map { (k, l) -> k to l.size } }
    val selected = channel.ifBlank { chatKey(activeChat).takeIf { k -> channels.any { it.first == k } } ?: channels.firstOrNull()?.first.orEmpty() }
    val shown = videos.filter { it.chatId == selected && (query.isBlank() || plainNameOf(it).contains(query, true)) }

    fun play(u: TgUpload) {
        busy = u.fileName
        scope.launch {
            StreamServer.open(ctx, sl, u)
                .onSuccess { links = it; browse(ctx, it.local) }
                .onFailure { Toast.makeText(ctx, it.message ?: "Could not start the stream", Toast.LENGTH_LONG).show() }
            busy = ""
        }
    }

    fun playLink() {
        if (link.isBlank() || busy.isNotEmpty()) return
        busy = "link"
        scope.launch {
            StreamServer.openLink(ctx, sl, link)
                .onSuccess { links = it; link = ""; browse(ctx, it.local) }
                .onFailure { Toast.makeText(ctx, it.message ?: "Could not open this link", Toast.LENGTH_LONG).show() }
            busy = ""
        }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Stream") },
            navigationIcon = { IconButton({ nav.popBackStack() }) { Icon(Icons.Rounded.ArrowBack, "Back") } }
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (mode != "tdlib") {
                Card(Modifier.fillMaxWidth().padding(16.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("TDLib mode needed", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(4.dp))
                        Text("Streaming reads the video straight from Telegram, which only works in TDLib mode (Settings → Telegram → Mode).", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            // ---- paste a t.me link of a public channel / group video ----
            Card(Modifier.fillMaxWidth().padding(16.dp, 8.dp, 16.dp, 0.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Play from a Telegram link", style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        link, { link = it }, Modifier.fillMaxWidth(), singleLine = true,
                        placeholder = { Text("https://t.me/channel/123") },
                        trailingIcon = {
                            TextButton({
                                val clip = (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
                                link = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim().orEmpty()
                            }) { Text("Paste") }
                        }
                    )
                    Button({ playLink() }, Modifier.fillMaxWidth(), enabled = link.isNotBlank() && busy.isEmpty()) {
                        if (busy == "link") CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else { Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Play in browser") }
                    }
                    Text(
                        "Works with links of public channels and groups (and chats you are a member of). The video plays without being downloaded.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline
                    )
                }
            }
            // ---- sharing on Wi-Fi ----
            Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp, 16.dp, 0.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Allow other devices on Wi-Fi", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        if (wifiAllowed) "Phones, TVs and PCs on the same Wi-Fi can open the stream link."
                        else "Off: only this phone can open stream links.",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline
                    )
                }
                Switch(wifiAllowed, { on -> scope.launch { StreamServer.setWifi(sl, on) } })
            }
            val cur = links?.let { StreamServer.links(it.token) }
            if (StreamServer.active && cur != null) {
                Card(Modifier.fillMaxWidth().padding(16.dp, 8.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Streaming now", style = MaterialTheme.typography.titleSmall)
                        Text(StreamServer.nameOf(cur.token), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        if (cur.wifi != null) {
                            Text("Open this link on any device on the same Wi-Fi:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                            SelectionContainer { Text(cur.wifi, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
                        } else Text(
                            if (wifiAllowed) "No Wi-Fi address found, so only this phone can open the link." else "Only this phone can open the link (Wi-Fi sharing is off).",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ browse(ctx, cur.local) }) { Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(4.dp)); Text("Open here") }
                            if (cur.wifi != null) OutlinedButton({
                                ctx.startActivity(Intent.createChooser(
                                    Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, cur.wifi), "Share stream link"
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }) { Icon(Icons.Rounded.Share, null); Spacer(Modifier.width(4.dp)); Text("Share") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (cur.wifi != null) OutlinedButton({
                                (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Vault X stream", cur.wifi))
                                Toast.makeText(ctx, "Wi-Fi link copied", Toast.LENGTH_SHORT).show()
                            }) { Icon(Icons.Rounded.ContentCopy, null); Spacer(Modifier.width(4.dp)); Text("Copy link") }
                            TextButton({ scope.launch { StreamServer.stopAll(ctx.applicationContext, sl); links = null } }) {
                                Icon(Icons.Rounded.Stop, null); Spacer(Modifier.width(4.dp)); Text("Stop")
                            }
                        }
                    }
                }
            }
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(16.dp, 8.dp), singleLine = true,
                placeholder = { Text("Search videos") }, leadingIcon = { Icon(Icons.Rounded.Search, null) }
            )
            if (channels.size > 1) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(channels, key = { it.first }) { (k, n) ->
                    FilterChip(selected == k, { channel = k }, label = { Text("${title(k)} ($n)", maxLines = 1) })
                }
            }
            when {
                videos.isEmpty() -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "No videos found. Videos (mp4, mkv, …) that you upload to a channel show up here. Open Uploads → Refresh from channel to list files that were already there.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.outline
                    )
                }
                shown.isEmpty() -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) { Text("No matches") }
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 120.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(shown, key = { it.id }) { u ->
                        val enc = VxCrypt.isEncryptedName(u.fileName)
                        Card(onClick = { if (busy.isEmpty()) play(u) }, modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Movie, null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(plainNameOf(u), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        FileOps.formatSize(if (enc) VxCrypt.plainSize(u.fileSize) else u.fileSize) +
                                            if (u.folderPath.isNotBlank()) " • ${u.folderPath}" else "",
                                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (enc) Icon(Icons.Rounded.Lock, "Encrypted", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.outline)
                                Spacer(Modifier.width(8.dp))
                                if (busy == u.fileName) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                                else Icon(Icons.Rounded.PlayArrow, "Play in browser")
                            }
                        }
                    }
                }
            }
        }
    }
}
