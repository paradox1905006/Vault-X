@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.dparadox.vaultx.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.dparadox.vaultx.data.files.FileKind
import com.dparadox.vaultx.data.files.FileOps
import com.dparadox.vaultx.data.files.SortMode
import com.dparadox.vaultx.ui.MainViewModel
import com.dparadox.vaultx.ui.openFile
import com.dparadox.vaultx.ui.components.*
import com.dparadox.vaultx.ui.theme.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

private sealed interface FileDialog {
    data class Rename(val f: File) : FileDialog
    data object NewFolder : FileDialog
    data object NewFile : FileDialog
    data object Compress : FileDialog
    data class Info(val f: File) : FileDialog
    data class Archive(val f: File) : FileDialog
    data class ExtractTo(val f: File) : FileDialog
}

internal val dateFmt = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())

@Composable
fun FilesScreen(nav: NavController, main: MainViewModel, vm: FilesViewModel = viewModel()) {
    val ctx = LocalContext.current
    val cur = vm.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.reload(); vm.refreshVolumes() }
    var dialog by remember { mutableStateOf<FileDialog?>(null) }
    var menu by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val sl = remember { (ctx.applicationContext as com.dparadox.vaultx.VaultXApp).sl }
    var uploadPick by remember { mutableStateOf<List<File>?>(null) }
    val selecting = vm.selected.isNotEmpty()

    // While items are selected the floating bottom bar is hidden, so the action bar never overlaps it.
    LaunchedEffect(selecting) { main.forceHideNav = selecting }
    // a new folder starts at the top of its list, so the bar must be visible again
    LaunchedEffect(cur?.path) { main.navScrolledAway = false }
    var confirmPermanent by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { main.forceHideNav = false } }

    BackHandler(enabled = cur != null || vm.selected.isNotEmpty()) {
        if (vm.selected.isNotEmpty()) vm.selected = emptySet() else vm.up()
    }
    LaunchedEffect(vm.message) { vm.message?.let { snack.showSnackbar(it); vm.message = null } }

    fun open(f: File) {
        if (f.isDirectory) { vm.go(f); return }
        vm.markOpened(f)
        if (com.dparadox.vaultx.data.files.PrivilegedAccess.shouldUse(f)) {
            // Android/data (Root / Shizuku): copy to the cache first, then open the copy
            scope.launch {
                runCatching { vm.pullToCache(f) }
                    .onSuccess { c -> if (FileOps.isArchive(c)) dialog = FileDialog.Archive(c) else openFile(ctx, nav, c) }
                    .onFailure { vm.message = it.message ?: "Cannot read this file" }
            }
            return
        }
        if (FileOps.isArchive(f)) dialog = FileDialog.Archive(f) else openFile(ctx, nav, f)
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (cur == null) {
                Dashboard(vm, nav, main) { open(it) }
            } else {
                // top bar
                TopAppBar(
                    title = {
                        if (vm.selected.isNotEmpty()) Text("${vm.selected.size} selected")
                        else if (searching) OutlinedTextField(vm.query, { vm.search(it) }, singleLine = true, placeholder = { Text("Search") }, modifier = Modifier.fillMaxWidth())
                        else Text(cur.name.ifBlank { "Storage" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    navigationIcon = { IconButton({ vm.up() }) { Icon(Icons.Rounded.ArrowBack, "Back") } },
                    actions = {
                        if (vm.selected.isNotEmpty()) {
                            IconButton({ vm.selectAll() }) { Icon(Icons.Rounded.SelectAll, "All") }
                        } else {
                            IconButton({ searching = !searching; if (!searching) vm.search("") }) { Icon(Icons.Rounded.Search, "Search") }
                            IconButton({ vm.grid = !vm.grid }) { Icon(if (vm.grid) Icons.Rounded.ViewList else Icons.Rounded.GridView, "View") }
                            Box {
                                IconButton({ sortMenu = true }) { Icon(Icons.Rounded.Sort, "Sort") }
                                DropdownMenu(sortMenu, { sortMenu = false }) {
                                    SortMode.values().forEach { m ->
                                        DropdownMenuItem(
                                            text = { Text(m.name.lowercase().replaceFirstChar { it.uppercase() }) },
                                            trailingIcon = { if (vm.sort == m) Icon(Icons.Rounded.Check, null) },
                                            onClick = { vm.sort = m; vm.reload(); sortMenu = false })
                                    }
                                    DropdownMenuItem(
                                        text = { Text(if (vm.showHidden) "Hide hidden files" else "Show hidden files") },
                                        onClick = { vm.showHidden = !vm.showHidden; vm.reload(); sortMenu = false })
                                }
                            }
                        }
                    }
                )
                Breadcrumbs(cur, vm)
                if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (vm.items.isEmpty()) {
                    Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Empty", color = MaterialTheme.colorScheme.outline) }
                } else if (vm.grid) {
                    LazyVerticalGrid(GridCells.Adaptive(104.dp), contentPadding = PaddingValues(12.dp, 4.dp, 12.dp, 120.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        gridItems(vm.items, key = { it.path }) { f -> GridCell(f, f.path in vm.selected, vm.selected.isNotEmpty(), { if (vm.selected.isNotEmpty()) vm.toggle(f) else open(f) }, { vm.toggle(f) }) }
                    }
                } else {
                    LazyColumn(contentPadding = PaddingValues(bottom = 120.dp)) {
                        items(vm.items, key = { it.path }) { f -> FileRow(f, f.path in vm.selected, vm.selected.isNotEmpty(), { if (vm.selected.isNotEmpty()) vm.toggle(f) else open(f) }, { vm.toggle(f) }) }
                    }
                }
            }
        }

        // FAB (new folder / file) + paste bar
        if (cur != null && vm.selected.isEmpty()) {
            val fabBottom by animateDpAsState(if (main.navShown) 112.dp else 16.dp, label = "fab")
            Column(Modifier.align(Alignment.BottomEnd).padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = fabBottom), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (vm.clip.isNotEmpty()) {
                    SmallFloatingActionButton(onClick = { vm.clip = emptyList() }) { Icon(Icons.Rounded.Close, "Clear clipboard") }
                    ExtendedFloatingActionButton(onClick = { vm.paste() }, icon = { Icon(Icons.Rounded.ContentPaste, null) }, text = { Text("Paste ${vm.clip.size}") })
                }
                Box {
                    FloatingActionButton(onClick = { menu = true }) { Icon(Icons.Rounded.Add, "New") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("New folder") }, onClick = { dialog = FileDialog.NewFolder; menu = false })
                        DropdownMenuItem(text = { Text("New file") }, onClick = { dialog = FileDialog.NewFile; menu = false })
                    }
                }
            }
        }

        // Selection action bar
        if (vm.selected.isNotEmpty()) {
            val sel = vm.selectedFiles()
            SelectionActionBar(
                sel,
                SelectionCallbacks(
                    onCopy = { vm.copyOrCut(false) },
                    onCut = { vm.copyOrCut(true) },
                    onDelete = { if (sel.any { com.dparadox.vaultx.data.files.PrivilegedAccess.shouldUse(it) }) confirmPermanent = true else vm.delete() },
                    onShareLink = { main.shareDraft = sel.map { it.path }; vm.selected = emptySet(); nav.navigate("newlink") },
                    onUpload = { uploadPick = sel },
                    onCompress = { dialog = FileDialog.Compress },
                    onRename = { dialog = FileDialog.Rename(it) },
                    onInfo = { dialog = FileDialog.Info(it) },
                    onFavorite = { vm.toggleFavorite(it) },
                    onExtractHere = { vm.extract(it) },
                    onExtractTo = { dialog = FileDialog.ExtractTo(it) },
                    onSendVia = { sendViaOtherApps(ctx, sel) },
                    onSelectAll = { vm.selectAll() },
                    onPaste = if (vm.clip.isNotEmpty() && sel.all { it.isDirectory }) ({ vm.paste(sel) }) else null
                ),
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp)
            )
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (selecting) 84.dp else if (main.navShown) 100.dp else 16.dp))
    }

    if (confirmPermanent) AlertDialog(
        onDismissRequest = { confirmPermanent = false },
        title = { Text("Delete permanently?") },
        text = { Text("Items inside Android/data or Android/obb cannot go to the recycle bin. They are deleted for good.") },
        confirmButton = { TextButton({ confirmPermanent = false; vm.delete() }) { Text("Delete") } },
        dismissButton = { TextButton({ confirmPermanent = false }) { Text("Cancel") } }
    )

    uploadPick?.let { picked ->
        UploadTargetDialog(sl, picked.size, onDismiss = { uploadPick = null }) { chats -> vm.upload(picked, chats); uploadPick = null }
    }

    when (val d = dialog) {
        is FileDialog.Rename -> InputDialog("Rename", d.f.name, { dialog = null }) { vm.rename(d.f, it); dialog = null }
        FileDialog.NewFolder -> InputDialog("New folder", "", { dialog = null }) { vm.newFolder(it); dialog = null }
        FileDialog.NewFile -> InputDialog("New file (e.g. notes.txt)", "", { dialog = null }) { vm.newFile(it); dialog = null }
        FileDialog.Compress -> CompressDialog({ dialog = null }) { fmt, name -> vm.compress(fmt, name); dialog = null }
        is FileDialog.Info -> InfoDialog(d.f, { dialog = null }, onExtract = { vm.extract(d.f); dialog = null })
        is FileDialog.Archive -> AlertDialog(onDismissRequest = { dialog = null }, title = { Text(d.f.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    if (d.f.extension.equals("zip", true)) TextButton({
                        dialog = null; nav.navigate("zip/" + com.dparadox.vaultx.ui.Nav.enc(d.f.path))
                    }) { Text("View contents (no extract)") }
                    TextButton({ vm.extract(d.f); dialog = null }) { Text("Extract here") }
                    TextButton({ dialog = FileDialog.ExtractTo(d.f) }) { Text("Extract to…") }
                    TextButton({ dialog = FileDialog.Info(d.f) }) { Text("Properties") }
                }
            },
            confirmButton = {}, dismissButton = { TextButton({ dialog = null }) { Text("Cancel") } })
        is FileDialog.ExtractTo -> FolderPickerDialog(d.f.parentFile ?: vm.storageRoot(), vm.storageRoot(), { dialog = null }) { dest -> vm.extractTo(d.f, dest); dialog = null }
        null -> {}
    }
}

@Composable
private fun Dashboard(vm: FilesViewModel, nav: NavController, main: MainViewModel, open: (File) -> Unit) {
    val favs by vm.favorites.collectAsState()
    val recents by vm.recents.collectAsState()
    val ctx = LocalContext.current
    val priv by remember { (ctx.applicationContext as com.dparadox.vaultx.VaultXApp).sl.settings.privMode }.collectAsState("off")
    LazyColumn(contentPadding = PaddingValues(bottom = 132.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            VxTopAppBar(
                subtitle = "Your Files. Your Cloud.",
                onSettings = { nav.navigate("settings") }
            )
        }
        items(vm.volumes) { v ->
            Box(Modifier.padding(horizontal = VxSpace.screen)) {
                StorageCard(v, onBrowse = { vm.go(v.root) }, onCloud = { main.tab = 1 }, onShare = { main.tab = 2 })
            }
        }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = VxSpace.screen), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { AssistChip({ nav.navigate("trash") }, { Text("Recycle bin") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }) }
                item { AssistChip({ nav.navigate("analyzer") }, { Text("Storage analyzer") }, leadingIcon = { Icon(Icons.Rounded.PieChart, null) }) }
                item { AssistChip({ nav.navigate("vault") }, { Text("Secret vault") }, leadingIcon = { Icon(Icons.Rounded.Lock, null) }) }
                item { AssistChip({ main.tab = 2 }, { Text("Share link") }, leadingIcon = { Icon(Icons.Rounded.Share, null) }) }
                if (priv != "off") {
                    val root = vm.storageRoot()
                    item { AssistChip({ vm.go(File(root, "Android/data")) }, { Text("Android/data") }, leadingIcon = { Icon(Icons.Rounded.AdminPanelSettings, null) }) }
                    item { AssistChip({ vm.go(File(root, "Android/obb")) }, { Text("Android/obb") }, leadingIcon = { Icon(Icons.Rounded.AdminPanelSettings, null) }) }
                }
            }
        }
        item { Box(Modifier.padding(horizontal = VxSpace.screen)) { QuickAccess(vm, nav) } }
        val favFiles = favs.map { File(it.path) }.filter { it.exists() }
        if (favFiles.isNotEmpty()) {
            item { VxSectionLabel("Favorites", Modifier.padding(horizontal = VxSpace.screen)) }
            items(favFiles, key = { "f" + it.path }) { f -> FileRow(f, false, false, { open(f) }, {}) }
        }
        val recFiles = recents.map { File(it.path) }.filter { it.exists() }
        if (recFiles.isNotEmpty()) {
            item { VxSectionLabel("Recent", Modifier.padding(horizontal = VxSpace.screen)) }
            items(recFiles, key = { "r" + it.path }) { f -> FileRow(f, false, false, { open(f) }, {}) }
        }
    }
}

@Composable
private fun StorageCard(v: FileOps.Volume, onBrowse: () -> Unit, onCloud: () -> Unit, onShare: () -> Unit) {
    val used = ((v.total - v.free).toFloat() / v.total.coerceAtLeast(1)).coerceIn(0f, 1f)
    val anim by animateFloatAsState(used, tween(900), label = "storage")
    VxHeroCard(modifier = Modifier.clickable(onClick = onBrowse)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(92.dp), Alignment.Center) {
                Canvas(Modifier.fillMaxSize().padding(6.dp)) {
                    val stroke = Stroke(10.dp.toPx(), cap = StrokeCap.Round)
                    drawArc(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.22f), 0f, 360f, false, style = stroke, size = Size(size.width, size.height))
                    drawArc(
                        brush = androidx.compose.ui.graphics.Brush.sweepGradient(
                            listOf(androidx.compose.ui.graphics.Color.White, androidx.compose.ui.graphics.Color(0xFF7CCBFF), androidx.compose.ui.graphics.Color.White)
                        ),
                        startAngle = -90f, sweepAngle = 360f * anim, useCenter = false, style = stroke, size = Size(size.width, size.height)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${(anim * 100).toInt()}%", style = MaterialTheme.typography.titleMedium, color = androidx.compose.ui.graphics.Color.White)
                    Text("used", style = MaterialTheme.typography.labelSmall, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.78f))
                }
            }
            Spacer(Modifier.width(VxSpace.lg))
            Column(Modifier.weight(1f)) {
                Text(v.name.uppercase(), style = VxOverline, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.78f))
                Text(FileOps.formatSize(v.total - v.free), style = MaterialTheme.typography.headlineMedium, color = androidx.compose.ui.graphics.Color.White, maxLines = 1)
                Text("${FileOps.formatSize(v.free)} free of ${FileOps.formatSize(v.total)}", style = MaterialTheme.typography.bodySmall, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.80f))
            }
        }
        Spacer(Modifier.height(VxSpace.lg))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(VxSpace.sm)) {
            VxHeroSolidButton("Browse", Icons.Rounded.FolderOpen, onBrowse, Modifier.weight(1f), stacked = true)
            VxHeroGlassButton("Cloud", Icons.Rounded.CloudUpload, onCloud, Modifier.weight(1f), stacked = true)
            VxHeroGlassButton("Share", Icons.Rounded.Share, onShare, Modifier.weight(1f), stacked = true)
        }
    }
}

@Composable
private fun Breadcrumbs(cur: File, vm: FilesViewModel) {
    val parts = remember(cur) {
        val l = mutableListOf<File>(); var f: File? = cur
        while (f != null) { l.add(0, f); f = f.parent?.let { File(it) } }
        l.takeLast(6)
    }
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        items(parts) { f ->
            TextButton({ vm.go(f) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text((f.name.ifBlank { "/" }) + " ›", maxLines = 1) }
        }
    }
}

@Composable
fun FileRow(f: File, selected: Boolean, selecting: Boolean, onClick: () -> Unit, onLong: () -> Unit) {
    ListItem(
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onLong),
        headlineContent = { Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            val d = dateFmt.format(Date(f.lastModified()))
            Text(if (f.isDirectory) d else "${FileOps.formatSize(f.length())} • $d")
        },
        leadingContent = { FileThumb(f, 44) },
        trailingContent = { if (selecting) Checkbox(selected, null) },
        colors = ListItemDefaults.colors(containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
    )
}

@Composable
private fun GridCell(f: File, selected: Boolean, selecting: Boolean, onClick: () -> Unit, onLong: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(16.dp)).combinedClickable(onClick = onClick, onLongClick = onLong)
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        FileThumb(f, 84)
        Text(f.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
fun InputDialog(title: String, initial: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var t by remember { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = { OutlinedTextField(t, { t = it }, singleLine = true) },
        confirmButton = { TextButton({ if (t.isNotBlank()) onOk(t.trim()) }) { Text("OK") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}

@Composable
internal fun CompressDialog(onDismiss: () -> Unit, onOk: (String, String) -> Unit) {
    var name by remember { mutableStateOf("archive") }
    var fmt by remember { mutableStateOf("zip") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Compress") },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
                    listOf("zip", "7z", "tar.gz").forEach { FilterChip(fmt == it, { fmt = it }, { Text(it) }) }
                }
            }
        },
        confirmButton = { TextButton({ if (name.isNotBlank()) onOk(fmt, name.trim()) }) { Text("Compress") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}

@Composable
internal fun InfoDialog(f: File, onDismiss: () -> Unit, onExtract: () -> Unit) {
    var size by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(f) { size = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { FileOps.size(f) } }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(f.name) },
        text = {
            Column {
                Text("Path: ${f.parent}")
                Text("Size: ${size?.let { FileOps.formatSize(it) } ?: "calculating…"}")
                Text("Modified: ${dateFmt.format(Date(f.lastModified()))}")
                Text("Type: ${if (f.isDirectory) "Folder" else FileOps.mime(f)}")
            }
        },
        confirmButton = { if (FileOps.isArchive(f)) TextButton(onExtract) { Text("Extract here") } else TextButton(onDismiss) { Text("Close") } },
        dismissButton = { if (FileOps.isArchive(f)) TextButton(onDismiss) { Text("Close") } })
}

private data class Quick(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val route: String)

/** A user-made shortcut stored in settings as "createdAt|type|value|label"; type is dir (folder) or ext (file types). */
private data class Custom(val raw: String, val at: Long, val type: String, val value: String, val label: String)

private fun parseCustom(raw: String): Custom? {
    val p = raw.split('|', limit = 4)
    if (p.size < 4) return null
    return Custom(raw, p[0].toLongOrNull() ?: 0L, p[1], p[2], p[3])
}

@Composable
private fun QuickTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: androidx.compose.ui.graphics.Color,
                      modifier: Modifier, onClick: () -> Unit, onLong: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(VxRadius.Tile)
    Column(
        modifier = modifier
            .liquidGlassSurface(shape = shape)
            .combinedClickable(onClick = onClick, onLongClick = onLong)
            .padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        VxIconTile(icon = icon, tint = tint, size = 40.dp)
        Spacer(Modifier.height(8.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun QuickAccess(vm: FilesViewModel, nav: NavController) {
    val ctx = LocalContext.current
    val sl = remember { (ctx.applicationContext as com.dparadox.vaultx.VaultXApp).sl }
    val scope = rememberCoroutineScope()
    val stored by sl.settings.shortcuts.collectAsState(emptySet())
    val customs = remember(stored) { stored.mapNotNull { parseCustom(it) }.sortedBy { it.at } }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Custom?>(null) }
    val primary = MaterialTheme.colorScheme.primary

    fun goLibrary(key: String) = nav.navigate("library/" + com.dparadox.vaultx.ui.Nav.enc(key))

    val media = listOf(
        Quick("Images", Icons.Rounded.Image, "images"),
        Quick("Videos", Icons.Rounded.VideoLibrary, "video"),
        Quick("Audio", Icons.Rounded.LibraryMusic, "audio")
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Quick access", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            media.forEach { q -> QuickTile(q.icon, q.label, primary, Modifier.weight(1f), { goLibrary(q.route) }) }
        }
        Text("Categories", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp))

        // APK, Documents, then custom shortcuts, then the + tile.
        val tiles = buildList<@Composable (Modifier) -> Unit> {
            add { m -> QuickTile(Icons.Rounded.History, "New files", primary, m, { goLibrary("recent") }) }
            add { m -> QuickTile(Icons.Rounded.Android, "APK", primary, m, { goLibrary("apk") }) }
            add { m -> QuickTile(Icons.Rounded.Description, "Documents", primary, m, { goLibrary("docs") }) }
            customs.forEach { c ->
                add { m ->
                    QuickTile(if (c.type == "dir") Icons.Rounded.Folder else Icons.Rounded.Category, c.label, primary, m,
                        onClick = {
                            if (c.type == "dir") {
                                val d = File(c.value)
                                if (d.isDirectory) vm.go(d) else vm.message = "Folder no longer exists"
                            } else goLibrary("ext:${c.value}|${c.label}")
                        },
                        onLong = { deleting = c })
                }
            }
            add { m -> QuickTile(Icons.Rounded.Add, "Add", MaterialTheme.colorScheme.secondary, m, { adding = true }) }
        }
        tiles.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { t -> t(Modifier.weight(1f)) }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (customs.isNotEmpty()) Text("Long-press a custom shortcut to delete it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
    }

    if (adding) AddShortcutDialog(vm.storageRoot(), { adding = false }) { type, value, label ->
        scope.launch {
            val clean = label.replace('|', ' ').trim().ifBlank { "Shortcut" }
            sl.settings.setShortcuts(stored + "${System.currentTimeMillis()}|$type|${value.replace('|', ' ')}|$clean")
        }
        adding = false
    }
    deleting?.let { c ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete shortcut?") },
            text = { Text(c.label) },
            confirmButton = { TextButton({ scope.launch { sl.settings.setShortcuts(stored - c.raw) }; deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } })
    }
}

@Composable
private fun AddShortcutDialog(root: File, onDismiss: () -> Unit, onOk: (type: String, value: String, label: String) -> Unit) {
    var label by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("dir") }
    var folder by remember { mutableStateOf<File?>(null) }
    var exts by remember { mutableStateOf("") }
    var picking by remember { mutableStateOf(false) }
    val valid = if (type == "dir") folder != null else exts.split(',', ' ').any { it.isNotBlank() }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("New shortcut") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(label, { label = it }, singleLine = true, label = { Text("Name") })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(type == "dir", { type = "dir" }, { Text("Folder") })
                    FilterChip(type == "ext", { type = "ext" }, { Text("File types") })
                }
                if (type == "dir") {
                    OutlinedButton({ picking = true }) { Text(folder?.path ?: "Choose folder") }
                } else {
                    OutlinedTextField(exts, { exts = it }, singleLine = true, label = { Text("Extensions, e.g. pdf, epub") })
                }
            }
        },
        confirmButton = {
            TextButton({
                val value = if (type == "dir") folder!!.path
                else exts.split(',', ' ').map { it.trim().trimStart('.').lowercase() }.filter { it.isNotEmpty() }.joinToString(",")
                val name = label.ifBlank { if (type == "dir") folder!!.name.ifBlank { "Folder" } else value.replace(",", " ") }
                onOk(type, value, name)
            }, enabled = valid) { Text("Add") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
    if (picking) FolderPickerDialog(folder ?: root, root, { picking = false }) { folder = it; picking = false }
}

@Composable
fun FolderPickerDialog(start: File, root: File, onDismiss: () -> Unit, onPick: (File) -> Unit) {
    var cur by remember { mutableStateOf(if (start.isDirectory) start else root) }
    val dirs = remember(cur) {
        cur.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }?.sortedBy { it.name.lowercase() } ?: emptyList()
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(cur.path, style = MaterialTheme.typography.titleSmall, maxLines = 2) },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                if (cur != root) item {
                    ListItem(modifier = Modifier.clickable { cur.parentFile?.let { cur = it } },
                        headlineContent = { Text("..  (up)") }, leadingContent = { Icon(Icons.Rounded.ArrowUpward, null) })
                }
                items(dirs, key = { it.path }) { d ->
                    ListItem(modifier = Modifier.clickable { cur = d },
                        headlineContent = { Text(d.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingContent = { Icon(Icons.Rounded.Folder, null) })
                }
                if (dirs.isEmpty()) item { Text("No sub-folders", Modifier.padding(12.dp), color = MaterialTheme.colorScheme.outline) }
            }
        },
        confirmButton = { TextButton({ onPick(cur) }) { Text("Select this folder") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}
