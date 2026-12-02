@file:OptIn(ExperimentalMaterial3Api::class)

package com.dparadox.vaultx.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.navigation.NavController
import com.dparadox.vaultx.VaultXApp
import kotlinx.coroutines.delay

private fun fmt(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return "%02d:%02d".format(s / 60, s % 60) }

/** Full music player: cover art (blurred) as background, or a dark-gray note when the song has no cover. */
@Composable
fun MusicScreen(nav: NavController) {
    val ctx = LocalContext.current
    val mp = remember { (ctx.applicationContext as VaultXApp).sl.music }
    val cur = mp.current
    if (cur == null) { LaunchedEffect(Unit) { nav.popBackStack() }; return }
    val art by produceState<Bitmap?>(null, cur.path) { value = albumArt(cur, 900) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(cur.path) {
        while (true) {
            if (!dragging) { pos = mp.exo.currentPosition; dur = mp.exo.duration.coerceAtLeast(0L) }
            delay(300)
        }
    }
    val white = Color.White

    Box(Modifier.fillMaxSize().background(Color(0xFF111111))) {
        val bmp = art
        if (bmp != null) {
            Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize().blur(28.dp), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
            Image(
                bmp.asImageBitmap(), null,
                Modifier.align(Alignment.Center).padding(32.dp).fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(24.dp)),
                contentScale = ContentScale.Crop
            )
        } else {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1E1E1E), Color(0xFF0A0A0A)))))
            Icon(Icons.Rounded.MusicNote, null, Modifier.align(Alignment.Center).size(340.dp), tint = Color(0xFF3A3A3A))
        }

        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ nav.popBackStack() }) { Icon(Icons.Rounded.ArrowBack, "Back", tint = white) }
            Text("${mp.index + 1} of ${mp.playlist.size}", color = white, style = MaterialTheme.typography.titleMedium)
        }

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(cur.name, color = white, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(20.dp))
            val range = maxOf(dur, 1L).toFloat()
            Slider(
                value = pos.toFloat().coerceIn(0f, range),
                onValueChange = { pos = it.toLong(); dragging = true },
                onValueChangeFinished = { mp.exo.seekTo(pos); dragging = false },
                valueRange = 0f..range
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(fmt(pos), color = white.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium)
                Text(fmt(dur), color = white.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium)
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton({ mp.toggleShuffle() }) { Icon(Icons.Rounded.Shuffle, "Shuffle", tint = if (mp.shuffle) MaterialTheme.colorScheme.primary else white.copy(alpha = 0.55f)) }
                IconButton({ mp.previous() }) { Icon(Icons.Rounded.SkipPrevious, "Previous", tint = white, modifier = Modifier.size(36.dp)) }
                FilledIconButton({ mp.toggle() }, Modifier.size(68.dp)) {
                    Icon(if (mp.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause", modifier = Modifier.size(40.dp))
                }
                IconButton({ mp.next() }) { Icon(Icons.Rounded.SkipNext, "Next", tint = white, modifier = Modifier.size(36.dp)) }
                IconButton({ mp.cycleRepeat() }) {
                    Icon(
                        if (mp.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repeat",
                        tint = if (mp.repeat != Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary else white.copy(alpha = 0.55f)
                    )
                }
            }
        }
    }
}

/** Slim "now playing" bar shown above the bottom navigation while music is loaded. */
@Composable
fun MiniPlayer(nav: NavController) {
    val ctx = LocalContext.current
    val mp = remember { (ctx.applicationContext as VaultXApp).sl.music }
    val cur = mp.current ?: return
    val art by produceState<Bitmap?>(null, cur.path) { value = albumArt(cur, 120) }
    var progress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(cur.path) {
        while (true) {
            val d = mp.exo.duration
            progress = if (d > 0) (mp.exo.currentPosition.toFloat() / d).coerceIn(0f, 1f) else 0f
            delay(500)
        }
    }
    Surface(color = Color(0xFF1C1C1E), modifier = Modifier.fillMaxWidth().clickable { nav.navigate("music") }) {
        Column {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(2.dp))
            Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                val bmp = art
                if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.size(42.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                else Box(Modifier.size(42.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF0E8F76)), Alignment.Center) { Icon(Icons.Rounded.MusicNote, null, tint = Color.White) }
                Spacer(Modifier.width(10.dp))
                Text(cur.name, Modifier.weight(1f), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                IconButton({ mp.toggle() }) { Icon(if (mp.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause", tint = Color.White) }
                IconButton({ mp.stop() }) { Icon(Icons.Rounded.Stop, "Stop", tint = Color.White) }
            }
        }
    }
}
