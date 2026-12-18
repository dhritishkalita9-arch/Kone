package com.brutal.vlc.core.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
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
 * Zero-asset procedural PCM synthesizer preloaded once into a low-latency SoundPool
 * (~5KB total footprint). Reusing preloaded SoundPool streams prevents AudioFlinger
 * AudioTrack churn while LibVLC is adjusting playback speed or time-stretching.
 */
class NeoSoundEngine(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "NeoSoundThread").apply { isDaemon = true }
    }

    @Volatile
    var isEnabled: Boolean = true

    private val sampleRate = 44_100
    private val soundIds = ConcurrentHashMap<NeoSound, Int>()
    private val loadedIds = ConcurrentHashMap.newKeySet<Int>()
    private val lastTickPlayedMs = AtomicLong(0L)

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(2)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()
        .apply {
            setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0) {
                    loadedIds.add(sampleId)
                }
            }
        }

    init {
        executor.execute {
            preloadAllSounds()
        }
    }

    fun play(sound: NeoSound) {
        if (!isEnabled) return
        if (audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        if (sound == NeoSound.TICK) {
            val now = System.currentTimeMillis()
            val prev = lastTickPlayedMs.get()
            if (now - prev < 55L || !lastTickPlayedMs.compareAndSet(prev, now)) {
                return
            }
        }
        val id = soundIds[sound] ?: return
        if (!loadedIds.contains(id)) return
        runCatching {
            soundPool.play(id, 0.85f, 0.85f, 0, 0, 1.0f)
        }
    }

    private fun preloadAllSounds() {
        runCatching {
            val dir = File(appContext.cacheDir, "neo_sounds").apply { mkdirs() }
            val buffers = mapOf(
                NeoSound.TAP to synthTapPop(),
                NeoSound.TICK to synthTinyTick(),
                NeoSound.POSITIVE to synthChime(f1 = 523.25, f2 = 783.99, durMs = 58), // C5 -> G5 warm bloop
                NeoSound.SOFT_DOWN to synthChime(f1 = 659.25, f2 = 440.0, durMs = 46), // E5 -> A4 soft pop
            )
            buffers.forEach { (sound, samples) ->
                val wavFile = File(dir, "${sound.name.lowercase()}.wav")
                writeMonoPcm16Wav(wavFile, samples, sampleRate)
                val loaded = soundPool.load(wavFile.absolutePath, 1)
                if (loaded > 0) {
                    soundIds[sound] = loaded
                }
            }
        }
    }

    private fun writeMonoPcm16Wav(file: File, samples: ShortArray, sampleRateHz: Int) {
        val dataSize = samples.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + dataSize)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16) // PCM subchunk size
            putShort(1) // PCM format
            putShort(1) // Mono
            putInt(sampleRateHz)
            putInt(sampleRateHz * 2) // Byte rate
            putShort(2) // Block align
            putShort(16) // Bits per sample
            put("data".toByteArray())
            putInt(dataSize)
        }.array()

        val pcmBytes = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            samples.forEach { putShort(it) }
        }.array()

        FileOutputStream(file).use { out ->
            out.write(header)
            out.write(pcmBytes)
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
