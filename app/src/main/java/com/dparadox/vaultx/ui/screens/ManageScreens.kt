@file:OptIn(ExperimentalMaterial3Api::class)

package com.dparadox.vaultx.ui.screens

import android.content.Context
import android.os.Environment
import android.provider.OpenableColumns
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.dparadox.vaultx.VaultXApp
import com.dparadox.vaultx.data.db.VaultItem
import com.dparadox.vaultx.data.files.FileOps
import com.dparadox.vaultx.security.Crypto
import com.dparadox.vaultx.ui.externalOpen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@Composable
private fun Bar(title: String, nav: NavController, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(title = { Text(title) }, navigationIcon = { IconButton({ nav.popBackStack() }) { Icon(Icons.Rounded.ArrowBack, "Back") } }, actions = actions)
}

// ---------------- Recycle bin ----------------
@Composable
fun TrashScreen(nav: NavController) {
    val ctx = LocalContext.current
    val sl = remember { (ctx.applicationContext as VaultXApp).sl }
    val scope = rememberCoroutineScope()
    val items by sl.trash.items.collectAsState(emptyList())
    Column(Modifier.fillMaxSize()) {
        Bar("Recycle bin", nav) { TextButton({ scope.launch { sl.trash.empty() } }, enabled = items.isNotEmpty()) { Text("Empty") } }
        if (items.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Recycle bin is empty") }
        LazyColumn {
            items(items, key = { it.id }) { i ->
                ListItem(
                    headlineContent = { Text(i.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text("${FileOps.formatSize(i.size)} • from ${i.originalPath.substringBeforeLast('/')}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingContent = {
                        Row {
                            IconButton({ scope.launch { runCatching { sl.trash.restore(i) }.onFailure { Toast.makeText(ctx, it.message, Toast.LENGTH_LONG).show() } } }) { Icon(Icons.Rounded.Restore, "Restore") }
                            IconButton({ scope.launch { sl.trash.deleteForever(i) } }) { Icon(Icons.Rounded.DeleteForever, "Delete forever") }
                        }
                    })
            }
        }
    }
}

// ---------------- Secret vault ----------------
private fun displayName(ctx: Context, u: Uri): String =
    ctx.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: "file_${System.currentTimeMillis()}"

@Composable
fun VaultScreen(nav: NavController) {
    val ctx = LocalContext.current
    val sl = remember { (ctx.applicationContext as VaultXApp).sl }
    val scope = rememberCoroutineScope()
    val items by sl.db.vaultDao().all().collectAsState(emptyList())
    val dir = remember { File(ctx.filesDir, "vault").apply { mkdirs() } }

    var showPicker by remember { mutableStateOf(false) }
    if (showPicker) InAppFilePicker("Import into vault", multi = true, onDismiss = { showPicker = false }) { files ->
        showPicker = false
        scope.launch(Dispatchers.IO) {
            files.forEach { f ->
                runCatching {
                    val stored = UUID.randomUUID().toString()
                    val dst = File(dir, stored)
                    f.inputStream().use { Crypto.encryptStream(it, dst) }
                    sl.db.vaultDao().insert(VaultItem(originalName = f.name, storedName = stored, size = dst.length(), addedAt = System.currentTimeMillis()))
                }
            }
        }
    }

    suspend fun decryptTo(i: VaultItem, outDir: File): File = withContext(Dispatchers.IO) {
        outDir.mkdirs(); val out = FileOps.unique(outDir, i.originalName)
        Crypto.decryptFile(File(dir, i.storedName), out); out
    }

    Column(Modifier.fillMaxSize()) {
        Bar("Secret vault", nav) { IconButton({ showPicker = true }) { Icon(Icons.Rounded.Add, "Import") } }
        Text("Imported files are encrypted (AES-256-GCM) inside the app's private storage. Delete the originals yourself after importing.",
            Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
        if (items.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Vault is empty") }
        LazyColumn {
            items(items, key = { it.id }) { i ->
                ListItem(
                    headlineContent = { Text(i.originalName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(FileOps.formatSize(i.size)) },
                    trailingContent = {
                        Row {
                            IconButton({
                                scope.launch {
                                    runCatching { decryptTo(i, File(ctx.cacheDir, "vault_tmp")) }
                                        .onSuccess { externalOpen(ctx, it) }.onFailure { Toast.makeText(ctx, it.message, Toast.LENGTH_LONG).show() }
                                }
                            }) { Icon(Icons.Rounded.OpenInNew, "Open") }
                            IconButton({
                                scope.launch {
                                    val out = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "VaultX_Export")
                                    runCatching { decryptTo(i, out) }.onSuccess { Toast.makeText(ctx, "Exported to ${it.path}", Toast.LENGTH_LONG).show() }
                                        .onFailure { Toast.makeText(ctx, it.message, Toast.LENGTH_LONG).show() }
                                }
                            }) { Icon(Icons.Rounded.Download, "Export") }
                            IconButton({ scope.launch(Dispatchers.IO) { File(dir, i.storedName).delete(); sl.db.vaultDao().delete(i) } }) { Icon(Icons.Rounded.Delete, "Delete") }
                        }
                    })
            }
        }
    }
}

// ---------------- Storage analyzer ----------------
@Composable
fun AnalyzerScreen(nav: NavController) {
    val ctx = LocalContext.current
    val sl = remember { (ctx.applicationContext as VaultXApp).sl }
    val scope = rememberCoroutineScope()
    var mode by remember { mutableIntStateOf(0) }
    var reload by remember { mutableIntStateOf(0) }
    val root = remember { Environment.getExternalStorageDirectory() }
    var loading by remember { mutableStateOf(false) }
    // deleted rows are hidden right away, so the whole storage is not scanned again after every delete
    var removed by remember { mutableStateOf<Set<String>>(emptySet()) }

    val result by produceState(emptyList<Pair<String, File>>(), mode, reload) {
        loading = true; value = emptyList()
        value = withContext(Dispatchers.IO) {
            runCatching {
                when (mode) {
                    0 -> root.walkTopDown().onEnter { !it.name.startsWith(".VaultXTrash") }.onEach { ensureActive() }.filter { it.isFile && it.length() > 1_000_000 }
                        .sortedByDescending { it.length() }.take(50).map { FileOps.formatSize(it.length()) to it }.toList()
                    1 -> root.walkTopDown().maxDepth(2).filter { it.isDirectory && it != root }.map { ensureActive(); FileOps.size(it) to it }.toList()
                        .sortedByDescending { it.first }.take(30).map { FileOps.formatSize(it.first) to it.second }
                    2 -> root.walkTopDown().onEach { ensureActive() }.filter { it.isFile && it.length() > 100_000 }.groupBy { it.length() }.values.filter { it.size > 1 }
                        .flatMap { g -> g.groupBy { ensureActive(); FileOps.sha1(it) }.values.filter { it.size > 1 }.flatten() }
                        .map { FileOps.formatSize(it.length()) to it }
                    3 -> root.walkTopDown().onEach { ensureActive() }.filter { it.isDirectory && it != root && it.listFiles()?.isEmpty() == true }.take(300).map { "empty" to it }.toList()
                    else -> root.walkTopDown().onEach { ensureActive() }.filter {
                        (it.isFile && (it.extension.lowercase() in setOf("tmp", "log", "bak", "temp") || it.name.endsWith("~"))) ||
                            (it.isDirectory && it.name == ".thumbnails")
                    }.take(300).map { (if (it.isFile) FileOps.formatSize(it.length()) else "folder") to it }.toList()
                }
            }.getOrDefault(emptyList())
        }
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        Bar("Storage analyzer", nav)
        ScrollableTabRow(mode, edgePadding = 8.dp) {
            listOf("Largest files", "Largest folders", "Duplicates", "Empty folders", "Junk").forEachIndexed { i, t -> Tab(mode == i, { mode = i }, text = { Text(t) }) }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn {
            items(result.filter { it.second.path !in removed }, key = { it.second.path }) { (info, f) ->
                ListItem(
                    headlineContent = { Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text("$info • ${f.parent}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingContent = { IconButton({ scope.launch { runCatching { sl.trash.trash(f) }.onSuccess { removed = removed + f.path } } }) { Icon(Icons.Rounded.Delete, "Move to recycle bin") } })
            }
        }
    }
}
