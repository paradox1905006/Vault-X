package com.dparadox.vaultx.ui.screens

import android.os.Environment
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dparadox.vaultx.data.files.FileOps
import com.dparadox.vaultx.data.files.SortMode
import java.io.File
import java.util.Date

/** Remembers the folder of the last pick, so the next picker opens there. */
private var lastPickerDir: File? = null

/**
 * Vault X's own file picker. Use it instead of the system picker (which opens another file manager).
 * Browses the internal storage, newest first. [multi] lets the user tick several files; otherwise a tap picks the file.
 * [extensions] (lower case, no dot) limits the files shown; folders are always shown.
 */
@Composable
fun InAppFilePicker(
    title: String,
    multi: Boolean,
    onDismiss: () -> Unit,
    extensions: Set<String>? = null,
    onPicked: (List<File>) -> Unit
) {
    val root = remember { Environment.getExternalStorageDirectory() }
    var cur by remember { mutableStateOf(lastPickerDir?.takeIf { it.isDirectory } ?: root) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    val items = remember(cur) {
        FileOps.list(cur, false, SortMode.DATE).filter { it.isDirectory || extensions == null || it.extension.lowercase() in extensions }
    }
    fun up() { cur = cur.parentFile?.takeIf { cur.path != root.path && it.path.startsWith(root.path) } ?: root }
    fun finish(files: List<File>) { lastPickerDir = cur; onPicked(files) }

    // Back goes up one folder first, and closes the picker at the top
    Dialog(
        onDismissRequest = { if (cur.path != root.path) up() else onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onDismiss) { Icon(Icons.Rounded.Close, "Close") }
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (multi) Text(if (selected.isEmpty()) "Tap files to select" else "${selected.size} selected", style = MaterialTheme.typography.labelMedium)
                    }
                    if (multi && selected.isNotEmpty()) {
                        TextButton({ finish(items.filter { it.path in selected }) }) { Text("Select (${selected.size})") }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ up() }, enabled = cur.path != root.path) { Icon(Icons.Rounded.ArrowUpward, "Up") }
                    Text(cur.path.removePrefix(root.path).ifEmpty { "/" }.let { "Internal storage$it" }, Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val quick = listOf("Internal storage" to root) + listOf("Download", "DCIM", "Documents", "Pictures", "Movies", "Music")
                        .map { it to File(root, it) }.filter { it.second.isDirectory }
                    items(quick, key = { it.first }) { (label, dir) ->
                        AssistChip(onClick = { cur = dir }, label = { Text(label) })
                    }
                }
                HorizontalDivider(Modifier.padding(top = 4.dp))
                if (items.isEmpty()) {
                    Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Nothing here", style = MaterialTheme.typography.bodyMedium) }
                } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(items, key = { it.path }) { f ->
                        val date = dateFmt.format(Date(f.lastModified()))
                        ListItem(
                            modifier = Modifier.clickable {
                                when {
                                    f.isDirectory -> cur = f
                                    multi -> selected = if (f.path in selected) selected - f.path else selected + f.path
                                    else -> finish(listOf(f))
                                }
                            },
                            leadingContent = { Icon(if (f.isDirectory) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile, null) },
                            headlineContent = { Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text(if (f.isDirectory) date else "$date • ${FileOps.formatSize(f.length())}") },
                            trailingContent = if (multi && f.isFile) ({ Checkbox(f.path in selected, null) }) else null
                        )
                    }
                }
            }
        }
    }
}
