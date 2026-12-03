@file:OptIn(ExperimentalMaterial3Api::class)

package com.dparadox.vaultx.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.dparadox.vaultx.VaultXApp
import com.dparadox.vaultx.data.drive.DriveClient
import com.dparadox.vaultx.data.drive.DriveFile
import com.dparadox.vaultx.data.drive.DriveStorage
import com.dparadox.vaultx.data.files.FileOps
import com.dparadox.vaultx.ui.openWithChooser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private suspend fun copyToCache(ctx: Context, uri: Uri): File = withContext(Dispatchers.IO) {
    val name = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: "file_${System.currentTimeMillis()}"
    val dir = File(ctx.cacheDir, "drive_upload").apply { mkdirs() }
    val f = File(dir, name.replace('/', '_'))
    ctx.contentResolver.openInputStream(uri)?.use { i -> f.outputStream().use { o -> i.copyTo(o) } } ?: throw IOException("Cannot read $name")
    f
}

private suspend fun downloadTree(drive: DriveClient, folder: DriveFile, dest: File, onFile: (String) -> Unit): Int {
    dest.mkdirs()
    var n = 0
    for (c in drive.list(folder.id)) {
        if (c.isFolder) {
            n += downloadTree(drive, c, File(dest, c.name.replace('/', '_')), onFile)
        } else {
            onFile(c.name)
            drive.download(c, FileOps.unique(dest, drive.localName(c)))
            n++
        }
    }
    return n
}

/** Google Drive inside Vault X: sign in through the browser, then browse, open, edit, download and upload. */
@Composable
fun DriveScreen(nav: NavController) {
    val ctx = LocalContext.current
    val sl = remember { (ctx.applicationContext as VaultXApp).sl }
    val drive = sl.drive
    val s = sl.settings
    val scope = rememberCoroutineScope()

    val accounts by s.gdAccounts.collectAsState(null)
    val activeSaved by s.gdActive.collectAsState("")
    val email = (accounts?.firstOrNull { it.email == activeSaved } ?: accounts?.firstOrNull())?.email.orEmpty()
    val savedId by s.gdClientId.collectAsState("")
    val savedSecret by s.gdSecret.collectAsState("")
    val status by drive.status.collectAsState()

    var idText by remember(savedId) { mutableStateOf(savedId) }
    var secretText by remember(savedSecret) { mutableStateOf(savedSecret) }

    val path = remember { mutableStateListOf(DriveFile("root", "My Drive", DriveFile.FOLDER, 0L, 0L, "")) }
    var entries by remember { mutableStateOf<List<DriveFile>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var topMenu by remember { mutableStateOf(false) }
    var newFolder by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf<DriveFile?>(null) }
    var trashAsk by remember { mutableStateOf<DriveFile?>(null) }
    var editing by remember { mutableStateOf<Pair<DriveFile, String>?>(null) }
    var storage by remember { mutableStateOf<DriveStorage?>(null) }
    var accMenu by remember { mutableStateOf(false) }
    var trashMode by remember { mutableStateOf(false) }
    var trashItems by remember { mutableStateOf<List<DriveFile>>(emptyList()) }
    var emptyAsk by remember { mutableStateOf(false) }
    var foreverAsk by remember { mutableStateOf<DriveFile?>(null) }

    val signedIn = accounts?.isNotEmpty() == true

    fun toast(t: String) = Toast.makeText(ctx, t, Toast.LENGTH_LONG).show()

    fun load() {
        scope.launch {
            loading = true; error = null
            val q = if (searching && search.isNotBlank()) search.trim() else null
            runCatching { drive.list(path.last().id, q) }
                .onSuccess { entries = it }
                .onFailure { error = it.message ?: "Could not load" }
            loading = false
        }
    }

    fun refreshStorage() {
        scope.launch { storage = runCatching { drive.storage() }.getOrNull() }
    }

    fun loadTrash() {
        scope.launch {
            loading = true; error = null
            runCatching { drive.listTrash() }
                .onSuccess { trashItems = it }
                .onFailure { error = it.message ?: "Could not load the trash" }
            loading = false
        }
    }

    // a different account: start at My Drive again
    LaunchedEffect(email) {
        if (path.size > 1) path.removeRange(1, path.size)
        trashMode = false; entries = emptyList(); error = null
        if (signedIn) refreshStorage()
    }
    LaunchedEffect(signedIn, path.size, email) { if (signedIn) { searching = false; search = ""; load() } }

    BackHandler(signedIn && (trashMode || path.size > 1)) { if (trashMode) trashMode = false else path.removeAt(path.size - 1) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            var ok = 0
            for ((i, uri) in uris.withIndex()) {
                runCatching {
                    busy = "Uploading ${i + 1} of ${uris.size}…"; progress = 0f
                    val f = copyToCache(ctx, uri)
                    drive.upload(f, path.last().id) { sent -> progress = if (f.length() > 0) sent.toFloat() / f.length() else null }
                    f.delete()
                }.onSuccess { ok++ }.onFailure { toast("Upload failed: ${it.message}") }
            }
            busy = null; progress = null
            toast("Uploaded $ok of ${uris.size}")
            load(); refreshStorage()
        }
    }

    fun downloadFile(f: DriveFile) {
        scope.launch {
            busy = "Downloading ${f.name}…"; progress = 0f
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "VaultX_Drive")
            runCatching {
                dir.mkdirs()
                drive.download(f, FileOps.unique(dir, drive.localName(f))) { done, total -> progress = if (total > 0) done.toFloat() / total else null }
            }.onSuccess { toast("Saved in Download/VaultX_Drive") }.onFailure { toast("Download failed: ${it.message}") }
            busy = null; progress = null
        }
    }

    fun downloadFolder(f: DriveFile) {
        scope.launch {
            progress = null
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "VaultX_Drive/${f.name.replace('/', '_')}")
            runCatching { downloadTree(drive, f, dir) { name -> busy = "Downloading $name…" } }
                .onSuccess { toast("Saved $it file(s) in Download/VaultX_Drive/${f.name}") }
                .onFailure { toast("Download failed: ${it.message}") }
            busy = null
        }
    }

    fun openWith(f: DriveFile) {
        scope.launch {
            busy = "Opening ${f.name}…"; progress = 0f
            val dir = File(ctx.cacheDir, "drive").apply { mkdirs() }
            val target = File(dir, "${f.id}_${drive.localName(f)}")
            runCatching {
                if (!(target.exists() && f.size > 0 && target.length() == f.size)) {
                    target.delete()
                    drive.download(f, target) { done, total -> progress = if (total > 0) done.toFloat() / total else null }
                }
            }.onSuccess { openWithChooser(ctx, target) }.onFailure { toast("Cannot open: ${it.message}") }
            busy = null; progress = null
        }
    }

    fun edit(f: DriveFile) {
        scope.launch {
            busy = "Loading ${f.name}…"; progress = null
            runCatching { String(drive.downloadBytes(f), Charsets.UTF_8) }
                .onSuccess { editing = f to it }.onFailure { toast("Cannot load: ${it.message}") }
            busy = null
        }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (trashMode) "Trash" else if (signedIn && email.isNotBlank()) email else "Google Drive", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = {
                IconButton({
                    if (trashMode) trashMode = false
                    else if (signedIn && path.size > 1) path.removeAt(path.size - 1) else nav.popBackStack()
                }) { Icon(Icons.Rounded.ArrowBack, "Back") }
            },
            actions = {
                if (signedIn) {
                    IconButton({ if (trashMode) loadTrash() else { load(); refreshStorage() } }) { Icon(Icons.Rounded.Refresh, "Refresh") }
                    Box {
                        IconButton({ accMenu = true }) { Icon(Icons.Rounded.AccountCircle, "Accounts") }
                        DropdownMenu(accMenu, { accMenu = false }) {
                            accounts?.forEach { a ->
                                DropdownMenuItem(
                                    text = { Text(a.email, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    leadingIcon = { Icon(if (a.email == email) Icons.Rounded.CheckCircle else Icons.Rounded.AccountCircle, null) },
                                    onClick = {
                                        accMenu = false
                                        if (busy != null) toast("Wait until the transfer is finished") else scope.launch { drive.switchTo(a.email) }
                                    }
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(text = { Text("Add another account") }, leadingIcon = { Icon(Icons.Rounded.PersonAdd, null) },
                                onClick = { accMenu = false; scope.launch { drive.signIn(ctx).onSuccess { toast("Account added") } } })
                            DropdownMenuItem(text = { Text("Sign out of this account") }, leadingIcon = { Icon(Icons.Rounded.Logout, null) },
                                onClick = { accMenu = false; scope.launch { drive.signOut(email) } })
                        }
                    }
                    Box {
                        IconButton({ topMenu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                        DropdownMenu(topMenu, { topMenu = false }) {
                            DropdownMenuItem(text = { Text("Upload files here") }, leadingIcon = { Icon(Icons.Rounded.CloudUpload, null) },
                                onClick = { topMenu = false; trashMode = false; picker.launch(arrayOf("*/*")) })
                            DropdownMenuItem(text = { Text("New folder") }, leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) },
                                onClick = { topMenu = false; trashMode = false; newFolder = true })
                            DropdownMenuItem(text = { Text("Trash") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                                onClick = { topMenu = false; trashMode = true; loadTrash() })
                        }
                    }
                }
            }
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            when {
                accounts == null -> {}
                !signedIn -> SignInCard(
                    idText, { idText = it }, secretText, { secretText = it }, status,
                    onSignIn = {
                        scope.launch {
                            s.setGdClientId(idText); s.setGdSecret(secretText)
                            drive.signIn(ctx).onSuccess { toast("Google Drive connected") }
                        }
                    },
                    onCancel = { drive.cancelSignIn() }
                )
                else -> {
                    busy?.let { b ->
                        Column(Modifier.fillMaxWidth().padding(16.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(b, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                            val p = progress
                            if (p != null) LinearProgressIndicator(progress = { p.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                            else LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                    }
                    if (status.isNotBlank()) {
                        Row(Modifier.fillMaxWidth().padding(16.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(status, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            if (status.startsWith("Waiting") || status.startsWith("Finishing")) TextButton({ drive.cancelSignIn() }) { Text("Cancel") }
                        }
                    }
                    storage?.let { StorageCard(it) }
                    if (trashMode) {
                        TrashList(
                            trashItems, loading, error,
                            onEmpty = { emptyAsk = true },
                            onRestore = { f -> scope.launch { runCatching { drive.restore(f.id) }.onFailure { toast("Failed: ${it.message}") }; loadTrash(); refreshStorage() } },
                            onForever = { f -> foreverAsk = f }
                        )
                        return@Column
                    }
                    OutlinedTextField(
                        search, { search = it; if (it.isBlank() && searching) { searching = false; load() } }, singleLine = true,
                        placeholder = { Text("Search in Drive") }, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { if (search.isNotBlank()) { searching = true; load() } })
                    )
                    if (!searching) {
                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            path.forEachIndexed { i, p ->
                                if (i > 0) Text(" › ")
                                TextButton({ while (path.size > i + 1) path.removeAt(path.size - 1) }) { Text(p.name, maxLines = 1) }
                            }
                        }
                    } else Text("Search results", Modifier.padding(16.dp, 8.dp), style = MaterialTheme.typography.labelLarge)
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    error?.let { Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
                    LazyColumn(Modifier.weight(1f)) {
                        if (!loading && entries.isEmpty() && error == null) item { Text("This folder is empty.", Modifier.padding(16.dp)) }
                        items(entries, key = { it.id }) { f ->
                            var menu by remember { mutableStateOf(false) }
                            ListItem(
                                modifier = Modifier.clickable { if (f.isFolder) { searching = false; path.add(f) } else openWith(f) },
                                leadingContent = { Icon(if (f.isFolder) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile, null) },
                                headlineContent = { Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = {
                                    Text(
                                        (if (f.isFolder) "" else (if (f.isGoogleDoc) "Google document" else FileOps.formatSize(f.size)) + " • ") +
                                            if (f.modified > 0) SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(f.modified)) else "",
                                        maxLines = 1
                                    )
                                },
                                trailingContent = {
                                    Box {
                                        IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                                        DropdownMenu(menu, { menu = false }) {
                                            if (f.isFolder) {
                                                DropdownMenuItem(text = { Text("Open") }, leadingIcon = { Icon(Icons.Rounded.FolderOpen, null) },
                                                    onClick = { menu = false; if (searching) searching = false; path.add(f) })
                                                DropdownMenuItem(text = { Text("Download folder") }, leadingIcon = { Icon(Icons.Rounded.Download, null) },
                                                    onClick = { menu = false; downloadFolder(f) })
                                            } else {
                                                DropdownMenuItem(text = { Text("Open with…") }, leadingIcon = { Icon(Icons.Rounded.OpenInNew, null) },
                                                    onClick = { menu = false; openWith(f) })
                                                DropdownMenuItem(text = { Text("Download") }, leadingIcon = { Icon(Icons.Rounded.Download, null) },
                                                    onClick = { menu = false; downloadFile(f) })
                                                if (f.isTextEditable) DropdownMenuItem(text = { Text("Edit text") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                                                    onClick = { menu = false; edit(f) })
                                                if (f.isGoogleDoc && f.webLink.isNotBlank()) DropdownMenuItem(text = { Text("Open in browser") }, leadingIcon = { Icon(Icons.Rounded.Language, null) },
                                                    onClick = { menu = false; runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(f.webLink)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } })
                                            }
                                            DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) },
                                                onClick = { menu = false; rename = f })
                                            DropdownMenuItem(text = { Text("Move to trash") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                                                onClick = { menu = false; trashAsk = f })
                                        }
                                    }
                                }
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }

    if (newFolder) InputDialog("New folder", "", { newFolder = false }) { name ->
        newFolder = false
        scope.launch {
            runCatching { drive.createFolder(name, path.last().id) }.onFailure { toast("Failed: ${it.message}") }
            load()
        }
    }
    rename?.let { f ->
        InputDialog("Rename", f.name, { rename = null }) { name ->
            rename = null
            scope.launch { runCatching { drive.rename(f.id, name) }.onFailure { toast("Failed: ${it.message}") }; load() }
        }
    }
    trashAsk?.let { f ->
        AlertDialog(
            onDismissRequest = { trashAsk = null }, title = { Text("Move to Drive trash?") }, text = { Text(f.name) },
            confirmButton = {
                TextButton({
                    trashAsk = null
                    scope.launch { runCatching { drive.trash(f.id) }.onFailure { toast("Failed: ${it.message}") }; load(); refreshStorage() }
                }) { Text("Move to trash") }
            },
            dismissButton = { TextButton({ trashAsk = null }) { Text("Cancel") } }
        )
    }
    if (emptyAsk) {
        AlertDialog(
            onDismissRequest = { emptyAsk = false }, title = { Text("Empty the trash?") },
            text = { Text("All ${trashItems.size} item(s) are deleted for good. This cannot be undone.") },
            confirmButton = {
                TextButton({
                    emptyAsk = false
                    scope.launch {
                        busy = "Emptying the trash…"; progress = null
                        runCatching { drive.emptyTrash() }.onSuccess { toast("Trash emptied") }.onFailure { toast("Failed: ${it.message}") }
                        busy = null
                        loadTrash(); refreshStorage()
                    }
                }) { Text("Empty trash") }
            },
            dismissButton = { TextButton({ emptyAsk = false }) { Text("Cancel") } }
        )
    }
    foreverAsk?.let { f ->
        AlertDialog(
            onDismissRequest = { foreverAsk = null }, title = { Text("Delete forever?") }, text = { Text(f.name) },
            confirmButton = {
                TextButton({
                    foreverAsk = null
                    scope.launch { runCatching { drive.deleteForever(f.id) }.onFailure { toast("Failed: ${it.message}") }; loadTrash(); refreshStorage() }
                }) { Text("Delete forever") }
            },
            dismissButton = { TextButton({ foreverAsk = null }) { Text("Cancel") } }
        )
    }
    editing?.let { (f, original) ->
        var text by remember(f.id) { mutableStateOf(original) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = { OutlinedTextField(text, { text = it }, modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp, max = 420.dp)) },
            confirmButton = {
                TextButton({
                    editing = null
                    scope.launch {
                        busy = "Saving ${f.name}…"; progress = null
                        runCatching { drive.updateBytes(f.id, text.toByteArray(Charsets.UTF_8), f.mime) }
                            .onSuccess { toast("Saved to Drive") }.onFailure { toast("Save failed: ${it.message}") }
                        busy = null
                        load()
                    }
                }) { Text("Save to Drive") }
            },
            dismissButton = { TextButton({ editing = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SignInCard(
    id: String, onId: (String) -> Unit, secret: String, onSecret: (String) -> Unit, status: String,
    onSignIn: () -> Unit, onCancel: () -> Unit
) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Connect Google Drive", style = MaterialTheme.typography.titleLarge)
        Text(
            "Vault X opens Google's sign-in page in your browser. After you allow access, the browser sends you back here and Vault X can list, open, edit, download and upload your Drive files. " +
                "It works without Google Play services.",
            style = MaterialTheme.typography.bodyMedium
        )
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("One-time setup (free)", style = MaterialTheme.typography.titleSmall)
                Text("1. Open console.cloud.google.com, create a project and enable “Google Drive API”.", style = MaterialTheme.typography.bodySmall)
                Text("2. OAuth consent screen: User type External, add your Google account as a test user, then press “Publish app” (In production). Otherwise the sign-in stops working every 7 days.", style = MaterialTheme.typography.bodySmall)
                Text("3. Credentials → Create credentials → OAuth client ID → Application type “Desktop app”. Copy the client ID and client secret below.", style = MaterialTheme.typography.bodySmall)
                Text("Google will show “unverified app” because it is your own project: tap Advanced → Continue.", style = MaterialTheme.typography.bodySmall)
            }
        }
        OutlinedTextField(id, onId, label = { Text("OAuth client ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            secret, onSecret, label = { Text("OAuth client secret") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
        )
        val waiting = status.startsWith("Waiting") || status.startsWith("Finishing")
        Button(onSignIn, enabled = id.isNotBlank() && secret.isNotBlank() && !waiting, modifier = Modifier.fillMaxWidth()) { Text("Sign in with Google") }
        if (status.isNotBlank()) Text(status, color = if (waiting) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
        if (waiting) OutlinedButton(onCancel, Modifier.fillMaxWidth()) { Text("Cancel") }
        Text(
            "Keep Vault X open in the recent apps while you sign in. The client secret and tokens are stored encrypted on this phone only.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline
        )
    }
}

@Composable
private fun StorageCard(st: DriveStorage) {
    Card(Modifier.fillMaxWidth().padding(12.dp, 4.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (st.limit > 0) {
                val free = (st.limit - st.used).coerceAtLeast(0L)
                Text("${FileOps.formatSize(st.used)} used of ${FileOps.formatSize(st.limit)} · ${FileOps.formatSize(free)} free", style = MaterialTheme.typography.titleSmall)
                LinearProgressIndicator(progress = { (st.used.toFloat() / st.limit).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            } else {
                Text("${FileOps.formatSize(st.used)} used (unlimited storage)", style = MaterialTheme.typography.titleSmall)
            }
            if (st.trash > 0) Text("In trash: ${FileOps.formatSize(st.trash)}", style = MaterialTheme.typography.labelMedium)
            Text("Storage is shared with Gmail and Google Photos.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
private fun TrashList(
    items: List<DriveFile>, loading: Boolean, error: String?,
    onEmpty: () -> Unit, onRestore: (DriveFile) -> Unit, onForever: (DriveFile) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${items.size} item(s) in the trash", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Button(onEmpty, enabled = items.isNotEmpty()) { Icon(Icons.Rounded.DeleteForever, null); Spacer(Modifier.width(6.dp)); Text("Empty trash") }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
        LazyColumn(Modifier.weight(1f)) {
            if (!loading && items.isEmpty() && error == null) item { Text("The trash is empty.", Modifier.padding(16.dp)) }
            items(items, key = { it.id }) { f ->
                var menu by remember { mutableStateOf(false) }
                ListItem(
                    leadingContent = { Icon(if (f.isFolder) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile, null) },
                    headlineContent = { Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        Text(
                            (if (f.isFolder) "Folder" else FileOps.formatSize(f.size)) +
                                if (f.modified > 0) " • " + SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(f.modified)) else "",
                            maxLines = 1
                        )
                    },
                    trailingContent = {
                        Box {
                            IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem(text = { Text("Restore") }, leadingIcon = { Icon(Icons.Rounded.Restore, null) }, onClick = { menu = false; onRestore(f) })
                                DropdownMenuItem(text = { Text("Delete forever") }, leadingIcon = { Icon(Icons.Rounded.DeleteForever, null) }, onClick = { menu = false; onForever(f) })
                            }
                        }
                    }
                )
                HorizontalDivider()
            }
        }
    }
}
