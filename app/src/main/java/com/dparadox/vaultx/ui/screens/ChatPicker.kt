@file:OptIn(ExperimentalMaterial3Api::class)

package com.dparadox.vaultx.ui.screens

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.dparadox.vaultx.ServiceLocator
import com.dparadox.vaultx.data.telegram.ChatInfo
import kotlinx.coroutines.launch

/**
 * Pick where files are uploaded: lists the channels/groups you own or administer (TDLib) or that your bot
 * was added to (Bot API), with search, and lets you create a new channel/group (TDLib) in one tap.
 */
@Composable
fun ChatPickerDialog(sl: ServiceLocator, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val mode by sl.settings.tgMode.collectAsState("bot")
    var reload by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var chats by remember { mutableStateOf<List<ChatInfo>>(emptyList()) }
    var createChannel by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(reload, mode) {
        loading = true; error = null
        sl.telegram.listChats().onSuccess { chats = it }.onFailure { error = it.message }
        loading = false
    }

    fun pick(id: String, name: String) {
        scope.launch {
            sl.settings.setTgChat(id); sl.settings.setTgChatName(name)
            Toast.makeText(ctx, "Destination: $name", Toast.LENGTH_SHORT).show()
            onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Upload destination") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text("Search channels and groups") }, modifier = Modifier.fillMaxWidth())
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                if (mode != "tdlib") {
                    Text("Bot API: add your bot to the channel/group as admin, send any message there, then tap Refresh.", style = MaterialTheme.typography.bodySmall)
                }
                LazyColumn(Modifier.heightIn(max = 340.dp)) {
                    if (mode == "tdlib") item {
                        ListItem(
                            modifier = Modifier.clickable { pick("", "Saved Messages") },
                            headlineContent = { Text("Saved Messages") },
                            supportingContent = { Text("Your private cloud chat") },
                            leadingContent = { Icon(Icons.Rounded.Bookmark, null) })
                    }
                    items(chats.filter { it.title.contains(query, ignoreCase = true) }, key = { it.id }) { c ->
                        ListItem(
                            modifier = Modifier.clickable { pick(c.id.toString(), c.title) },
                            headlineContent = { Text(c.title) },
                            supportingContent = { Text("${c.kind}" + if (c.role != "bot") " • ${c.role}" else "") },
                            leadingContent = { Icon(if (c.kind == "channel") Icons.Rounded.Campaign else Icons.Rounded.Groups, null) })
                    }
                    if (!loading && chats.isEmpty()) item { Text("No channels or groups found yet.", Modifier.padding(8.dp)) }
                }
                if (mode == "tdlib") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton({ createChannel = true }) { Text("New channel") }
                    FilledTonalButton({ createChannel = false }) { Text("New group") }
                }
            }
        },
        confirmButton = { TextButton({ reload++ }) { Text("Refresh") } },
        dismissButton = { TextButton(onDismiss) { Text("Close") } }
    )

    createChannel?.let { ch ->
        InputDialog(if (ch) "New channel name" else "New group name", "Vault X Cloud", { createChannel = null }) { name ->
            createChannel = null
            scope.launch {
                sl.telegram.createChat(name, ch)
                    .onSuccess { pick(it.id.toString(), it.title) }
                    .onFailure { Toast.makeText(ctx, it.message ?: "Could not create", Toast.LENGTH_LONG).show() }
            }
        }
    }
}
