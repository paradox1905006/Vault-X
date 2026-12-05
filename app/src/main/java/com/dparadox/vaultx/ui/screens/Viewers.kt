@file:OptIn(ExperimentalMaterial3Api::class)

package com.dparadox.vaultx.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.navigation.NavController
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

@Composable
private fun ViewerBar(title: String, nav: NavController, onBack: () -> Unit = { nav.popBackStack() }, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(title = { Text(title, maxLines = 1) },
        navigationIcon = { IconButton(onBack) { Icon(Icons.Rounded.ArrowBack, "Back") } },
        actions = actions)
}

// ---------------- PDF ----------------
@Composable
fun PdfScreen(path: String, nav: NavController) {
    val ctx = LocalContext.current
    val renderer = remember(path) { runCatching { PdfRenderer(ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)) }.getOrNull() }
    DisposableEffect(renderer) { onDispose { runCatching { renderer?.close() } } }
    val mutex = remember { Mutex() }
    var night by remember { mutableStateOf(false) }
    var goto by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val invert = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f)))

    Column(Modifier.fillMaxSize()) {
        ViewerBar(File(path).name, nav) {
            IconButton({ night = !night }) { Icon(Icons.Rounded.DarkMode, "Night mode") }
        }
        if (renderer == null) { Text("Cannot open this PDF", Modifier.padding(16.dp)); return@Column }
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${list.firstVisibleItemIndex + 1} / ${renderer.pageCount}")
            Spacer(Modifier.width(12.dp))
            OutlinedTextField(goto, { goto = it.filter(Char::isDigit) }, label = { Text("Go to page") }, singleLine = true, modifier = Modifier.width(140.dp))
            TextButton({ goto.toIntOrNull()?.let { p -> scope.launch { list.animateScrollToItem((p - 1).coerceIn(0, renderer.pageCount - 1)) } } }) { Text("Go") }
        }
        LazyColumn(state = list, modifier = Modifier.fillMaxSize().background(if (night) Color.Black else Color.DarkGray), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(renderer.pageCount) { i ->
                val bmp by produceState<Bitmap?>(null, i) {
                    value = withContext(Dispatchers.IO) {
                        mutex.withLock {
                            runCatching {
                                renderer.openPage(i).use { p ->
                                    val w = 1080; val h = (w.toFloat() / p.width * p.height).toInt()
                                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
                                        b.eraseColor(AColor.WHITE); p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    }
                                }
                            }.getOrNull()
                        }
                    }
                }
                bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth(), colorFilter = if (night) invert else null) }
                    ?: Box(Modifier.fillMaxWidth().height(400.dp), Alignment.Center) { CircularProgressIndicator() }
            }
        }
    }
}

// ---------------- Text / code editor ----------------
@Composable
fun EditorScreen(path: String, nav: NavController) {
    val ctx = LocalContext.current
    val file = File(path)
    var text by remember { mutableStateOf("") }
    var loaded by remember { mutableStateOf(false) }
    var dirty by remember { mutableStateOf(false) }
    var find by remember { mutableStateOf("") }
    var repl by remember { mutableStateOf("") }
    var showFind by remember { mutableStateOf(false) }
    var wrap by remember { mutableStateOf(true) }
    var tooBig by remember { mutableStateOf(false) }

    LaunchedEffect(path) {
        if (file.length() > 2_000_000) { tooBig = true; loaded = true; return@LaunchedEffect }
        text = withContext(Dispatchers.IO) { runCatching { file.readText() }.getOrDefault("") }; loaded = true
    }
    fun save() { runCatching { file.writeText(text); dirty = false; Toast.makeText(ctx, "Saved", Toast.LENGTH_SHORT).show() }.onFailure { Toast.makeText(ctx, it.message, Toast.LENGTH_LONG).show() } }

    // leaving with unsaved changes asks first, so typing is never lost by accident
    var confirmExit by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(dirty) { confirmExit = true }
    if (confirmExit) AlertDialog(
        onDismissRequest = { confirmExit = false },
        title = { Text("Save changes?") },
        text = { Text("${file.name} has changes that are not saved.") },
        confirmButton = { TextButton({ confirmExit = false; save(); nav.popBackStack() }) { Text("Save") } },
        dismissButton = {
            Row {
                TextButton({ confirmExit = false }) { Text("Cancel") }
                TextButton({ confirmExit = false; nav.popBackStack() }) { Text("Discard") }
            }
        }
    )

    Column(Modifier.fillMaxSize()) {
        ViewerBar(file.name + if (dirty) " •" else "", nav, onBack = { if (dirty) confirmExit = true else nav.popBackStack() }) {
            IconButton({ showFind = !showFind }) { Icon(Icons.Rounded.FindReplace, "Find & replace") }
            IconButton({ wrap = !wrap }) { Icon(Icons.Rounded.WrapText, "Word wrap") }
            IconButton({ save() }, enabled = dirty) { Icon(Icons.Rounded.Save, "Save") }
        }
        if (showFind) Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(find, { find = it }, label = { Text("Find") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(repl, { repl = it }, label = { Text("Replace") }, singleLine = true, modifier = Modifier.weight(1f))
            TextButton({ if (find.isNotEmpty()) { text = text.replace(find, repl); dirty = true } }) { Text("All") }
        }
        when {
            !loaded -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            tooBig -> Text("File is larger than 2 MB; open it with another app.", Modifier.padding(16.dp))
            else -> {
                val lines = text.count { it == '\n' } + 1
                Row(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Text((1..lines).joinToString("\n"), Modifier.padding(start = 8.dp, top = 4.dp, end = 8.dp, bottom = 160.dp),
                        style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = MaterialTheme.colorScheme.outline))
                    val sm = if (wrap) Modifier.fillMaxWidth() else Modifier.horizontalScrollCompat()
                    BasicTextField(text, { text = it; dirty = true }, sm.padding(start = 4.dp, top = 4.dp, end = 4.dp, bottom = 160.dp),
                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary))
                }
            }
        }
    }
}

@Composable
private fun Modifier.horizontalScrollCompat(): Modifier = this.then(Modifier.horizontalScroll(rememberScrollState()))
