@file:OptIn(ExperimentalMaterial3Api::class)

package com.dparadox.vaultx.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.dparadox.vaultx.ui.MainViewModel
import com.dparadox.vaultx.ui.openFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private fun query(ctx: Context, uri: Uri): List<File> {
    val out = mutableListOf<File>()
    val proj = arrayOf(MediaStore.MediaColumns.DATA)
    ctx.contentResolver.query(uri, proj, null, null, "${MediaStore.MediaColumns.DATE_MODIFIED} DESC")?.use { c ->
        val i = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATA)
        while (c.moveToNext() && out.size < 3000) {
            val p = c.getString(i) ?: continue
            val f = File(p)
            if (f.exists()) out += f
        }
    }
    // MediaStore can list the same path twice; LazyColumn/LazyGrid keys must be unique or the app crashes.
    return out.distinctBy { it.path }
}

@Composable
fun MediaScreen(nav: NavController, main: MainViewModel) {
    val ctx = LocalContext.current
    val tab = main.mediaTab.coerceIn(0, 2)
    val uris = listOf(
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    )
    val files by produceState(emptyList<File>(), tab) { value = emptyList(); value = withContext(Dispatchers.IO) { runCatching { query(ctx, uris[tab]) }.getOrDefault(emptyList()) } }

    Column(Modifier.fillMaxSize()) {
        Text("Media", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 0.dp))
        TabRow(tab) { listOf("Videos", "Audio", "Images").forEachIndexed { i, t -> Tab(tab == i, { main.mediaTab = i }, text = { Text(t) }) } }
        if (tab == 1) {
            LazyColumn {
                items(files, key = { it.path }) { f ->
                    ListItem(modifier = Modifier.clickable { openFile(ctx, nav, f) },
                        headlineContent = { Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(f.parent.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingContent = { FileThumb(f, 44) })
                }
            }
        } else {
            LazyVerticalGrid(GridCells.Adaptive(110.dp), contentPadding = PaddingValues(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(files, key = { it.path }) { f ->
                    AsyncImage(f, null, Modifier.aspectRatio(1f).clip(RoundedCornerShape(16.dp)).clickable { openFile(ctx, nav, f) }, contentScale = ContentScale.Crop)
                }
            }
        }
    }
}
