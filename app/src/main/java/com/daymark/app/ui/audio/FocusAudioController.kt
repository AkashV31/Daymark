package com.daymark.app.ui.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.Uri
import kotlin.math.PI
import kotlin.math.sin

/** Owns one focus sound source and guarantees its resources are released between phases. */
class FocusAudioController(context: Context) : AutoCloseable {
    private val appContext = context.applicationContext
    private var ambientTrack: AudioTrack? = null
    private var mediaPlayer: MediaPlayer? = null

    fun play(uri: Uri?) {
        stop()
        if (uri == null) playAmbient() else playFile(uri)
    }

    fun stop() {
        runCatching { ambientTrack?.pause(); ambientTrack?.flush(); ambientTrack?.release() }
        ambientTrack = null
        runCatching { mediaPlayer?.stop(); mediaPlayer?.release() }
        mediaPlayer = null
    }

    override fun close() = stop()

    private fun playFile(uri: Uri) {
        runCatching {
            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(appContext, uri)
                isLooping = true
                setVolume(FILE_VOLUME, FILE_VOLUME)
                setOnPreparedListener { it.start() }
                setOnErrorListener { player, _, _ -> player.release(); mediaPlayer = null; true }
                prepareAsync()
            }
        }
    }

    private fun playAmbient() {
        runCatching {
            val sampleRate = 22_050
            val samples = createAmbientSamples(sampleRate)
            val audio = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(samples.size * Short.SIZE_BYTES)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            audio.write(samples, 0, samples.size)
            audio.setLoopPoints(0, samples.size, LOOP_FOREVER)
            audio.setVolume(AMBIENT_VOLUME)
            audio.play()
            ambientTrack = audio
        }
    }

    private fun createAmbientSamples(sampleRate: Int): ShortArray {
        val durationSeconds = AMBIENT_LOOP_SECONDS
        return ShortArray(sampleRate * durationSeconds) { index ->
            val time = index.toDouble() / sampleRate
            val swell = .62 + .38 * sin(2.0 * PI * time / durationSeconds)
            val chord = sin(2 * PI * 110 * time) * .42 +
                sin(2 * PI * 165 * time) * .28 +
                sin(2 * PI * 220 * time) * .20 +
                sin(2 * PI * 330 * time) * .10
            (chord * swell * Short.MAX_VALUE * AMBIENT_GAIN).toInt().toShort()
        }
    }

    companion object {
        private const val AMBIENT_LOOP_SECONDS = 12
        private const val AMBIENT_GAIN = .16
        private const val AMBIENT_VOLUME = .55f
        private const val FILE_VOLUME = .45f
        private const val LOOP_FOREVER = -1
    }
}
