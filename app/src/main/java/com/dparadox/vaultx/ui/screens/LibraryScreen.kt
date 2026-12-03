@file:OptIn(ExperimentalMaterial3Api::class)

package com.dparadox.vaultx.ui.screens

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.dparadox.vaultx.data.files.FileOps
import com.dparadox.vaultx.ui.openFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * What a library screen shows. [kind] is images, video, audio, apk, docs or custom (custom = [exts] only).
 * Route key formats: "images", "video", "audio", "apk", "docs" or "ext:pdf,epub|My label".
 */
internal class LibSpec(val title: String, val icon: ImageVector, val kind: String, val exts: Set<String>) {
    val grid get() = kind == "images" || kind == "video"
}

private val IMG = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif")
private val VID = setOf("mp4", "mkv", "webm", "avi", "mov", "3gp", "m4v", "flv", "wmv", "ts")
private val AUD = setOf("mp3", "m4a", "aac", "wav", "ogg", "flac", "opus", "amr", "wma")
private val APK = setOf("apk", "apks", "xapk", "apkm")
private val DOCS = setOf(
    "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "rtf", "txt", "md", "csv",
    "html", "htm", "xml", "json", "epub", "zip", "rar", "7z", "tar", "gz", "tgz"
)

internal fun libSpec(key: String): LibSpec = when {
    key == "images" -> LibSpec("Images", Icons.Rounded.Image, "images", IMG)
    key == "video" -> LibSpec("Videos", Icons.Rounded.VideoLibrary, "video", VID)
    key == "audio" -> LibSpec("Audio", Icons.Rounded.LibraryMusic, "audio", AUD)
    key == "apk" -> LibSpec("APK files", Icons.Rounded.Android, "apk", APK)
    key == "docs" -> LibSpec("Documents", Icons.Rounded.Description, "docs", DOCS)
    key == "recent" -> LibSpec("New files", Icons.Rounded.History, "recent", emptySet())
    key.startsWith("ext:") -> {
        val label = key.substringAfter('|', "Files")
        val exts = key.substringAfter("ext:").substringBefore('|').split(',')
            .map { it.trim().trimStart('.').lowercase() }.filter { it.isNotEmpty() }.toSet()
        LibSpec(label, Icons.Rounded.Category, "custom", exts)
    }
    else -> LibSpec("Files", Icons.Rounded.InsertDriveFile, "custom", emptySet())
}

private fun queryStore(ctx: Context, uri: Uri): List<File> {
    val out = ArrayList<File>()
    val proj = arrayOf(MediaStore.MediaColumns.DATA)
    ctx.contentResolver.query(uri, proj, null, null, "${MediaStore.MediaColumns.DATE_MODIFIED} DESC")?.use { c ->
        val i = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATA)
        while (c.moveToNext() && out.size < 50_000) {
            val p = c.getString(i) ?: continue
            if (p.contains("/.") || p.contains("/Android/data/") || p.contains("/Android/obb/")) continue
            val f = File(p)
            if (f.exists()) out += f
        }
    }
    return out
}

private fun walk(exts: Set<String>): List<File> {
    val root = Environment.getExternalStorageDirectory()
    val androidDir = File(root, "Android")
    val out = ArrayList<File>()
    root.walkTopDown()
        .onEnter { d ->
            val hidden = d != root && d.name.startsWith(".")
            val appPrivate = d.parentFile == androidDir && (d.name == "data" || d.name == "obb")
            !hidden && !appPrivate
        }
        .forEach { f ->
            if (out.size < 50_000 && f.isFile && !f.name.startsWith(".") && f.extension.lowercase() in exts) out += f
        }
    return out
}

/** Files of any type that were added or changed in the last [days] days, newest first. */
private fun walkRecent(days: Int = 7): List<File> {
    val root = Environment.getExternalStorageDirectory()
    val androidDir = File(root, "Android")
    val since = System.currentTimeMillis() - days * 86_400_000L
    val out = ArrayList<File>()
    root.walkTopDown()
        .onEnter { d ->
            val hidden = d != root && d.name.startsWith(".")
            val appPrivate = d.parentFile == androidDir && (d.name == "data" || d.name == "obb")
            !hidden && !appPrivate
        }
        .forEach { f ->
            if (out.size < 20_000 && f.isFile && !f.name.startsWith(".") && f.lastModified() >= since) out += f
        }
    return out.sortedByDescending { it.lastModified() }
}

private suspend fun scan(ctx: Context, spec: LibSpec): List<File> = withContext(Dispatchers.IO) {
    if (spec.kind == "recent") return@withContext runCatching { walkRecent() }.getOrDefault(emptyList())
    val uri = when (spec.kind) {
        "images" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        "video" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        "audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        else -> null
    }
    var list: List<File> = if (uri != null) runCatching { queryStore(ctx, uri) }.getOrDefault(emptyList()) else emptyList()
    if (list.isEmpty() && spec.exts.isNotEmpty()) list = runCatching { walk(spec.exts) }.getOrDefault(emptyList())
    list.distinctBy { it.path }.sortedByDescending { it.lastModified() }
}

private class FolderGroup(val path: String, val files: List<File>) {
    val name: String get() = File(path).name.ifBlank { path }
}

@Composable
fun LibraryScreen(key: String, nav: NavController) {
    val ctx = LocalContext.current
    val spec = remember(key) { libSpec(key) }
    var tick by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var tab by rememberSaveable(key) { mutableStateOf(if (key == "recent") 1 else 0) }
    var openFolder by rememberSaveable(key) { mutableStateOf<String?>(null) }

    val files by produceState(emptyList<File>(), key, tick) {
        loading = true
        value = scan(ctx, spec)
        loading = false
    }
    val folders = remember(files) {
        files.groupBy { it.parentFile?.path ?: "" }.map { FolderGroup(it.key, it.value) }
            .sortedBy { it.name.lowercase() }
    }

    BackHandler(enabled = openFolder != null) { openFolder = null }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(openFolder?.let { File(it).name } ?: spec.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = {
                IconButton({ if (openFolder != null) openFolder = null else nav.popBackStack() }) { Icon(Icons.Rounded.ArrowBack, "Back") }
            },
            actions = { IconButton({ tick++ }) { Icon(Icons.Rounded.Refresh, "Refresh") } }
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (openFolder == null) {
                TabRow(tab) {
                    Tab(tab == 0, { tab = 0 }, text = { Text("Folders (${folders.size})") })
                    Tab(tab == 1, { tab = 1 }, text = { Text("All (${files.size})") })
                }
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            val open: (File) -> Unit = { openFile(ctx, nav, it, files) }
            val folderPath = openFolder
            when {
                folderPath != null -> FileCollection(files.filter { (it.parentFile?.path ?: "") == folderPath }, spec, loading, open)
                tab == 0 -> FolderList(folders, loading) { openFolder = it.path }
                else -> FileCollection(files, spec, loading, open)
            }
        }
    }
}

@Composable
private fun FolderList(folders: List<FolderGroup>, loading: Boolean, onOpen: (FolderGroup) -> Unit) {
    if (folders.isEmpty()) { EmptyHint(loading); return }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        items(folders, key = { it.path }) { g ->
            ListItem(
                modifier = Modifier.clickable { onOpen(g) },
                headlineContent = { Text(g.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text("${g.files.size} item(s) • ${g.path}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingContent = { FileThumb(g.files.first(), 44) }
            )
        }
    }
}

@Composable
private fun FileCollection(files: List<File>, spec: LibSpec, loading: Boolean, onOpen: (File) -> Unit) {
    if (files.isEmpty()) { EmptyHint(loading); return }
    if (spec.grid) {
        LazyVerticalGrid(
            GridCells.Adaptive(104.dp), contentPadding = PaddingValues(8.dp, 8.dp, 8.dp, 24.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            gridItems(files, key = { it.path }) { f ->
                Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(14.dp)).clickable { onOpen(f) }) {
                    AsyncImage(f, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    if (spec.kind == "video") Icon(
                        Icons.Rounded.PlayCircle, null, Modifier.align(Alignment.Center).size(28.dp),
                        tint = androidx.compose.ui.graphics.Color.White
                    )
                }
            }
        }
    } else {
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            items(files, key = { it.path }) { f ->
                ListItem(
                    modifier = Modifier.clickable { onOpen(f) },
                    headlineContent = { Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text("${FileOps.formatSize(f.length())} • ${f.parent.orEmpty()}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingContent = { FileThumb(f, 44) }
                )
            }
        }
    }
}

@Composable
private fun EmptyHint(loading: Boolean) {
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        Text(if (loading) "Scanning…" else "Nothing found", color = MaterialTheme.colorScheme.outline)
    }
}
