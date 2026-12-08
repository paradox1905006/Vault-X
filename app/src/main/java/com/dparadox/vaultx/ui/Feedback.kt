package com.dparadox.vaultx.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.random.Random

/**
 * Small haptic / sound cues: a light tick when a file is selected, a "crunch" sound + a double buzz when something
 * is deleted, and a firm buzz when the app is about to close. No sound files are needed: the delete sound is
 * generated (a short burst of decaying noise) so it works offline and adds nothing to the APK.
 */
object Feedback {
    private fun vibrator(ctx: Context): Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= 31) (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        else @Suppress("DEPRECATION") ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }.getOrNull()

    private fun buzz(ctx: Context, effect: VibrationEffect) {
        runCatching { vibrator(ctx)?.takeIf { it.hasVibrator() }?.vibrate(effect) }
    }

    /** Light tick: a file / folder was selected. */
    fun select(ctx: Context) = buzz(ctx, VibrationEffect.createOneShot(18, 90))

    /** Firm buzz: the exit confirmation appeared / the app is closing. */
    fun exit(ctx: Context) = buzz(ctx, VibrationEffect.createOneShot(60, 200))

    /** Double buzz + random crunch sound: a file was deleted. */
    fun delete(ctx: Context) {
        buzz(ctx, VibrationEffect.createWaveform(longArrayOf(0, 45, 60, 80), intArrayOf(0, 220, 0, 255), -1))
        Thread { runCatching { crunch() } }.start()
    }

    /** A short noise burst with a random length / pitch, so every delete sounds a little different. */
    private fun crunch() {
        val rate = 22050
        val ms = Random.nextInt(140, 260)
        val n = rate * ms / 1000
        val pcm = ShortArray(n)
        var lp = 0f
        val smooth = Random.nextFloat() * 0.5f + 0.35f   // low-pass amount: lower = brighter crackle
        for (i in 0 until n) {
            val env = (1f - i / n.toFloat()).let { it * it }
            val noise = Random.nextFloat() * 2f - 1f
            lp += (noise - lp) * smooth
            pcm[i] = (lp * env * 0.55f * Short.MAX_VALUE).toInt().toShort()
        }
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(n * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        track.write(pcm, 0, n)
        track.play()
        Thread.sleep(ms + 80L)
        track.release()
    }
}
