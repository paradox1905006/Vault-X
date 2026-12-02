package com.dparadox.vaultx.media

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import java.io.File

/** App-wide music playback (keeps playing when you leave the player screen; mini bar + notification control it). */
class MusicPlayer(private val app: Application) {
    private var player: ExoPlayer? = null

    var playlist by mutableStateOf<List<File>>(emptyList()); private set
    var index by mutableIntStateOf(-1); private set
    var isPlaying by mutableStateOf(false); private set
    var shuffle by mutableStateOf(false); private set
    var repeat by mutableIntStateOf(Player.REPEAT_MODE_OFF); private set

    val current: File? get() = playlist.getOrNull(index)

    /** Called on the main thread whenever play state, track or position jumps change (the notification card listens). */
    var onChanged: (() -> Unit)? = null

    /** Must be used from the main thread. */
    val exo: ExoPlayer
        get() = player ?: ExoPlayer.Builder(app)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .build().also { p ->
                p.addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing; onChanged?.invoke() }
                    override fun onMediaItemTransition(item: MediaItem?, reason: Int) { index = p.currentMediaItemIndex; onChanged?.invoke() }
                    override fun onPlaybackStateChanged(state: Int) { onChanged?.invoke() }
                    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) { onChanged?.invoke() }
                })
                player = p
            }

    fun play(files: List<File>, start: Int) {
        playlist = files
        index = start
        exo.setMediaItems(files.map { MediaItem.fromUri(Uri.fromFile(it)) }, start, 0L)
        exo.shuffleModeEnabled = shuffle
        exo.repeatMode = repeat
        exo.prepare()
        exo.play()
        PlaybackService.start(app)
    }

    fun toggle() { if (exo.isPlaying) exo.pause() else exo.play() }
    fun pause() { player?.pause() }
    fun resume() { if (current != null) exo.play() }
    fun next() { exo.seekToNextMediaItem() }
    /** Like most players: restart the song when it already played a few seconds, otherwise go to the previous one. */
    fun previous() { exo.seekToPrevious() }
    fun seekTo(ms: Long) { exo.seekTo(ms) }
    val positionMs: Long get() = player?.currentPosition ?: 0L
    val durationMs: Long get() = player?.duration?.takeIf { it > 0 } ?: 0L
    fun toggleShuffle() { shuffle = !shuffle; exo.shuffleModeEnabled = shuffle }
    fun cycleRepeat() {
        exo.repeatMode = when (exo.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        repeat = exo.repeatMode
    }

    fun stop() {
        player?.let { it.stop(); it.clearMediaItems() }
        playlist = emptyList(); index = -1; isPlaying = false
        PlaybackService.stop(app)
    }
}
