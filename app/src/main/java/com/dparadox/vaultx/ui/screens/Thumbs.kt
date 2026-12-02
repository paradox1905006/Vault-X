package com.dparadox.vaultx.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AColor
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import coil.compose.AsyncImage
import com.dparadox.vaultx.data.files.FileKind
import com.dparadox.vaultx.data.files.FileOps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

object ThumbCache {
    // Limited by bytes (24 MB), not by entry count: a few 900 px cover arts could otherwise eat the whole heap.
    private val lru = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    fun get(k: String): Bitmap? = lru.get(k)
    fun put(k: String, b: Bitmap) { lru.put(k, b) }
    val pdfMutex = Mutex()
}

private fun decodeSampled(bytes: ByteArray, target: Int): Bitmap? {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
    var sample = 1
    while (o.outWidth / (sample * 2) >= target && o.outHeight / (sample * 2) >= target) sample *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
}

/** Embedded cover art of an audio file, or null. */
suspend fun albumArt(f: File, target: Int): Bitmap? = withContext(Dispatchers.IO) {
    val key = "art:$target:${f.path}:${f.lastModified()}"
    ThumbCache.get(key)?.let { return@withContext it }
    runCatching {
        val r = MediaMetadataRetriever()
        try { r.setDataSource(f.path); r.embeddedPicture?.let { decodeSampled(it, target) } } finally { r.release() }
    }.getOrNull()?.also { ThumbCache.put(key, it) }
}

private suspend fun apkIcon(ctx: Context, f: File): Bitmap? = withContext(Dispatchers.IO) {
    val key = "apk:${f.path}:${f.lastModified()}"
    ThumbCache.get(key)?.let { return@withContext it }
    runCatching {
        val pm = ctx.packageManager
        val ai = pm.getPackageArchiveInfo(f.path, 0)?.applicationInfo ?: return@runCatching null
        ai.sourceDir = f.path; ai.publicSourceDir = f.path
        ai.loadIcon(pm).toBitmap(96, 96)
    }.getOrNull()?.also { ThumbCache.put(key, it) }
}

private suspend fun pdfThumb(f: File): Bitmap? = withContext(Dispatchers.IO) {
    val key = "pdf:${f.path}:${f.lastModified()}"
    ThumbCache.get(key)?.let { return@withContext it }
    ThumbCache.pdfMutex.withLock {
        runCatching {
            PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)).use { r ->
                r.openPage(0).use { p ->
                    val w = 160; val h = (w.toFloat() / p.width * p.height).toInt().coerceAtLeast(1)
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
                        b.eraseColor(AColor.WHITE); p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }
        }.getOrNull()?.also { ThumbCache.put(key, it) }
    }
}

@Composable
private fun Tile(icon: ImageVector, bg: Color, m: Modifier, sizeDp: Int) {
    Box(m.background(bg), Alignment.Center) { Icon(icon, null, tint = Color.White, modifier = Modifier.size((sizeDp * 0.55f).dp)) }
}

/** Thumbnail by file type: image/video frame, APK app icon, audio cover (or teal note), PDF first page, zip/doc tiles. */
@Composable
fun FileThumb(f: File, size: Int) {
    val ctx = LocalContext.current
    val kind = FileOps.kind(f)
    val m = Modifier.size(size.dp).clip(RoundedCornerShape(12.dp))
    when (kind) {
        FileKind.IMAGE, FileKind.VIDEO -> AsyncImage(f, null, m, contentScale = ContentScale.Crop)
        FileKind.APK -> {
            val bmp by produceState<ImageBitmap?>(null, f.path) { value = apkIcon(ctx, f)?.asImageBitmap() }
            bmp?.let { Image(it, null, Modifier.size(size.dp)) } ?: Tile(Icons.Rounded.Android, Color(0xFF3DDC84), m, size)
        }
        FileKind.AUDIO -> {
            val bmp by produceState<ImageBitmap?>(null, f.path) { value = albumArt(f, size * 3)?.asImageBitmap() }
            bmp?.let { Image(it, null, m, contentScale = ContentScale.Crop) } ?: Tile(Icons.Rounded.MusicNote, Color(0xFF0E8F76), m, size)
        }
        FileKind.PDF -> {
            val bmp by produceState<ImageBitmap?>(null, f.path) { value = pdfThumb(f)?.asImageBitmap() }
            bmp?.let { Image(it, null, m, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter) } ?: Tile(Icons.Rounded.PictureAsPdf, Color(0xFFD93025), m, size)
        }
        FileKind.ARCHIVE -> Tile(Icons.Rounded.FolderZip, Color(0xFF55706A), m, size)
        FileKind.TEXT -> Tile(Icons.Rounded.Description, Color(0xFF5C6BC0), m, size)
        FileKind.DIR -> Box(m, Alignment.Center) { Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size((size * 0.8f).dp)) }
        else -> Tile(Icons.Rounded.InsertDriveFile, Color(0xFF78909C), m, size)
    }
}
