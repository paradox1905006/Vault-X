package com.dparadox.vaultx.ui.screens

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.navigation.NavController
import com.dparadox.vaultx.VaultXApp
import com.dparadox.vaultx.data.files.FileKind
import com.dparadox.vaultx.data.files.FileOps
import com.dparadox.vaultx.ui.ViewerQueue
import kotlinx.coroutines.delay
import java.io.File

private fun videoItem(f: File, withSubtitles: Boolean = true): MediaItem {
    val subs = if (!withSubtitles) emptyList() else listOf("srt", "vtt").map { File(f.parentFile, f.nameWithoutExtension + "." + it) }.filter { it.exists() }.map {
        MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(it))
            .setMimeType(if (it.extension == "vtt") MimeTypes.TEXT_VTT else MimeTypes.APPLICATION_SUBRIP)
            .setLanguage("und").setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()
    }
    return MediaItem.Builder().setUri(Uri.fromFile(f)).setSubtitleConfigurations(subs).build()
}

internal tailrec fun Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}

/**
 * Full-screen video player with its own controls:
 * seek bar with times, previous / play-pause / next, screen rotation, picture fit (fit / fill / zoom),
 * touch lock, speed + subtitles menu. Tap an empty spot to hide or show the controls; double-tap the
 * left or right half to jump 10 s back or forward. Previous / next play the other videos of the same folder.
 */
@Composable
fun PlayerScreen(path: String, nav: NavController) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val activity = remember(ctx) { ctx.findActivity() }
    val orientation = LocalConfiguration.current.orientation
    val sl = remember { (ctx.applicationContext as VaultXApp).sl }
    val files = remember(path) { ViewerQueue.listFor(path) ?: FileOps.siblings(File(path), FileKind.VIDEO) }
    val start = files.indexOfFirst { it.path == path }.coerceAtLeast(0)
    val prefs = remember { ctx.getSharedPreferences("resume", Context.MODE_PRIVATE) }

    var title by remember { mutableStateOf(File(path).name) }
    var controls by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(true) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf(false) }
    var fit by remember { mutableIntStateOf(0) }          // 0 = fit, 1 = fill, 2 = zoom
    var speed by remember { mutableFloatStateOf(1f) }
    var subtitles by remember { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }
    // Set the moment the user leaves: the video surface is removed and playback stopped *before* the screen
    // animates out, otherwise the last frame / controls flash for a split second as a small popup.
    var closing by remember { mutableStateOf(false) }

    val exo = remember {
        sl.music.pause()
        ExoPlayer.Builder(ctx).build().apply {
            // Subtitle files are only looked up near the start item, so a long library list opens quickly.
            setMediaItems(files.mapIndexed { i, f -> videoItem(f, kotlin.math.abs(i - start) <= 20) }, start, prefs.getLong(path, 0L))
            prepare(); playWhenReady = true
        }
    }
    DisposableEffect(exo) {
        val l = object : Player.Listener {
            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                title = files.getOrNull(exo.currentMediaItemIndex)?.name ?: title
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
        }
        exo.addListener(l)
        onDispose {
            exo.removeListener(l)
            val cur = files.getOrNull(exo.currentMediaItemIndex)?.path ?: path
            val p = exo.currentPosition
            prefs.edit().putLong(cur, if (exo.duration > 0 && p > exo.duration - 5000) 0L else p).apply()
            exo.release()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { exo.pause() }

    // position for the seek bar
    LaunchedEffect(exo) {
        while (true) {
            if (!dragging) { pos = exo.currentPosition; dur = exo.duration.coerceAtLeast(0L) }
            delay(250)
        }
    }
    // controls hide by themselves while playing
    LaunchedEffect(controls, playing, dragging, menu, hint) {
        if (controls && playing && !dragging && !menu) { delay(3500); controls = false }
    }
    LaunchedEffect(hint) { if (hint != null) { delay(800); hint = null } }
    // status / navigation bars follow the controls (immersive when hidden)
    LaunchedEffect(controls) {
        val w = activity?.window ?: return@LaunchedEffect
        val c = WindowCompat.getInsetsController(w, view)
        if (controls) c.show(WindowInsetsCompat.Type.systemBars()) else c.hide(WindowInsetsCompat.Type.systemBars())
    }
    DisposableEffect(Unit) {
        onDispose {
            activity?.let { a ->
                a.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                WindowCompat.getInsetsController(a.window, view).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    val leave: () -> Unit = {
        if (!closing) {
            closing = true
            exo.pause()
            nav.popBackStack()
        }
    }
    BackHandler(enabled = !closing) { leave() }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (!closing) AndroidView(
            factory = { c ->
                PlayerView(c).apply {
                    player = exo
                    useController = false
                    keepScreenOn = true
                }
            },
            // 0 = fit, 3 = fill, 4 = zoom (AspectRatioFrameLayout resize modes)
            update = { it.resizeMode = when (fit) { 1 -> 3; 2 -> 4; else -> 0 } },
            modifier = Modifier.fillMaxSize()
        )

        // Tap on an empty spot hides / shows the controls; double tap seeks.
        Box(
            Modifier.fillMaxSize().pointerInput(locked) {
                detectTapGestures(
                    onTap = { controls = !controls },
                    onDoubleTap = { o ->
                        if (!locked) {
                            if (o.x < size.width / 2f) {
                                exo.seekTo((exo.currentPosition - 10_000L).coerceAtLeast(0L)); hint = "−10 s"
                            } else {
                                val end = if (exo.duration > 0) exo.duration else Long.MAX_VALUE
                                exo.seekTo((exo.currentPosition + 10_000L).coerceAtMost(end)); hint = "+10 s"
                            }
                        }
                    }
                )
            }
        )

        hint?.let {
            Text(it, color = Color.White, style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.55f), MaterialTheme.shapes.medium).padding(horizontal = 18.dp, vertical = 10.dp))
        }

        // Locked: only an unlock button is shown (after a tap).
        AnimatedVisibility(controls && locked && !closing, Modifier.align(Alignment.CenterEnd), enter = fadeIn(), exit = fadeOut()) {
            FilledTonalIconButton({ locked = false; controls = true }, Modifier.padding(end = 16.dp).size(52.dp)) {
                Icon(Icons.Rounded.LockOpen, "Unlock")
            }
        }

        AnimatedVisibility(controls && !locked && !closing, Modifier.fillMaxSize(), enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize()) {
                // top bar
                Row(
                    Modifier.align(Alignment.TopStart).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent)))
                        .statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton({ leave() }) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Color.White) }
                    Text(title, Modifier.weight(1f), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    Box {
                        IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "More", tint = Color.White) }
                        DropdownMenu(menu, { menu = false }) {
                            listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { sp ->
                                DropdownMenuItem(
                                    text = { Text("Speed ${if (sp == 1f) "normal" else "${sp}x"}${if (speed == sp) "  ✓" else ""}") },
                                    leadingIcon = { Icon(Icons.Rounded.Speed, null) },
                                    onClick = { speed = sp; exo.setPlaybackSpeed(sp); menu = false }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(if (subtitles) "Subtitles: on" else "Subtitles: off") },
                                leadingIcon = { Icon(if (subtitles) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionDisabled, null) },
                                onClick = {
                                    subtitles = !subtitles
                                    exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subtitles).build()
                                    menu = false
                                }
                            )
                        }
                    }
                }

                // side buttons: lock + picture fit
                Column(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalIconButton({ locked = true; controls = false }) { Icon(Icons.Rounded.Lock, "Lock controls") }
                    FilledTonalIconButton({
                        fit = (fit + 1) % 3
                        hint = when (fit) { 1 -> "Fill"; 2 -> "Zoom"; else -> "Fit" }
                    }) { Icon(Icons.Rounded.AspectRatio, "Picture size") }
                }

                // bottom: seek bar + transport
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
                        .navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(clock(pos), color = Color.White, style = MaterialTheme.typography.labelMedium)
                        val range = maxOf(dur, 1L).toFloat()
                        Slider(
                            value = pos.toFloat().coerceIn(0f, range),
                            onValueChange = { pos = it.toLong(); dragging = true },
                            onValueChangeFinished = { exo.seekTo(pos); dragging = false },
                            valueRange = 0f..range,
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White, activeTrackColor = Color.White,
                                inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                            )
                        )
                        Text(clock(dur), color = Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        IconButton({
                            fit = (fit + 1) % 3
                            hint = when (fit) { 1 -> "Fill"; 2 -> "Zoom"; else -> "Fit" }
                        }) { Icon(Icons.Rounded.FitScreen, "Fit / fill / zoom", tint = Color.White) }
                        IconButton({ exo.seekToPrevious() }) { Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(34.dp)) }
                        FilledIconButton(
                            { if (exo.isPlaying) exo.pause() else exo.play() }, Modifier.size(64.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = Color.Black)
                        ) { Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play / pause", modifier = Modifier.size(38.dp)) }
                        IconButton({ exo.seekToNextMediaItem() }) { Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(34.dp)) }
                        IconButton({
                            activity?.requestedOrientation =
                                if (orientation == Configuration.ORIENTATION_LANDSCAPE) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                                else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        }) { Icon(Icons.Rounded.ScreenRotation, "Rotate screen", tint = Color.White) }
                    }
                }
            }
        }
    }
}
