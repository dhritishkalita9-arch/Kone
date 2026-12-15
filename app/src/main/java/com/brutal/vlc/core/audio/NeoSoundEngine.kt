package com.brutal.vlc.core.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

enum class NeoSound {
    TAP,
    TICK,
    POSITIVE,
    SOFT_DOWN,
}

/**
 * Zero-asset procedural PCM synthesizer producing subtle, crisp tactile UI sounds
 * (~5KB total footprint) paired with Neo-Brutalist press haptics.
 * Automatically respects Android silent/vibrate mode and user preference.
 */
class NeoSoundEngine(context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "NeoSoundThread").apply { isDaemon = true }
    }

    @Volatile
    var isEnabled: Boolean = true

    private val sampleRate = 44_100
    private val pcmBuffers: Map<NeoSound, ShortArray> by lazy {
        mapOf(
            NeoSound.TAP to synthTapPop(),
            NeoSound.TICK to synthTinyTick(),
            NeoSound.POSITIVE to synthChime(f1 = 523.25, f2 = 783.99, durMs = 58), // C5 -> G5 warm bloop
            NeoSound.SOFT_DOWN to synthChime(f1 = 659.25, f2 = 440.0, durMs = 46), // E5 -> A4 soft pop
        )
    }

    private var activeTrack: AudioTrack? = null

    fun play(sound: NeoSound) {
        if (!isEnabled) return
        if (audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL) return

        val samples = pcmBuffers[sound] ?: return
        executor.execute {
            runCatching {
                activeTrack?.let { prev ->
                    runCatching { prev.pause() }
                    runCatching { prev.flush() }
                    runCatching { prev.release() }
                }
                val byteSize = samples.size * 2
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build(),
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(byteSize)
                    .build()

                track.write(samples, 0, samples.size)
                track.play()
                activeTrack = track
            }
        }
    }

    // Soft marimba-style pitch-drop mechanical switch pop (18ms)
    private fun synthTapPop(): ShortArray {
        val count = (sampleRate * 18) / 1000
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val freq = 860.0 - 460.0 * t
            phase += 2.0 * PI * freq / sampleRate
            val env = sin(PI * t) * exp(-4.5 * t)
            val sample = (sin(phase) * env * 0.28 * Short.MAX_VALUE).toInt()
            out[i] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    // Feather-light high woodblock tick for sliders & speed nudges (9ms)
    private fun synthTinyTick(): ShortArray {
        val count = (sampleRate * 9) / 1000
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val freq = 1420.0 - 280.0 * t
            phase += 2.0 * PI * freq / sampleRate
            val env = sin(PI * t) * exp(-5.0 * t)
            val sample = (sin(phase) * env * 0.22 * Short.MAX_VALUE).toInt()
            out[i] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    // Cute rounded 2-note micro-bell chime
    private fun synthChime(f1: Double, f2: Double, durMs: Int): ShortArray {
        val count = (sampleRate * durMs) / 1000
        val half = count / 2
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val isSecond = i >= half
            val localN = if (isSecond) (i - half).toDouble() / half else i.toDouble() / half
            val freq = if (isSecond) f2 else f1
            phase += 2.0 * PI * freq / sampleRate
            val env = sin(PI * localN.coerceIn(0.0, 1.0)) * exp(-2.4 * localN)
            val harmonic = sin(phase) + 0.18 * sin(phase * 2.0)
            val sample = (harmonic * env * 0.21 * Short.MAX_VALUE).toInt()
            out[i] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }
}
