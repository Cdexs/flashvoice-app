package com.flashvoice.ime

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * 标准手机输入按键音播放器：
 * 使用内存合成的超短阻尼脉冲 WAV 经 SoundPool 低延迟播放，
 * 绕开系统全局「触摸提示音」关闭导致的 playSoundEffect 静音问题。
 */
class KeySoundPlayer(context: Context) {

    private val appContext = context.applicationContext
    private val poolLock = Any()
    private var soundPool: SoundPool? = null
    private var tapSoundId = 0
    private var funcSoundId = 0
    @Volatile
    private var tapLoaded = false
    @Volatile
    private var funcLoaded = false
    @Volatile
    private var initialized = false

    private fun ensureInitLocked() {
        if (initialized) return
        initialized = true
        try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val pool = SoundPool.Builder()
                .setMaxStreams(6)
                .setAudioAttributes(attrs)
                .build()
            pool.setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0) {
                    if (sampleId == tapSoundId) tapLoaded = true
                    if (sampleId == funcSoundId) funcLoaded = true
                }
            }
            val tapFile = ensureWavFile("fv_key_tap_v1.wav", isFunc = false)
            val funcFile = ensureWavFile("fv_key_func_v1.wav", isFunc = true)
            tapSoundId = pool.load(tapFile.absolutePath, 1)
            funcSoundId = pool.load(funcFile.absolutePath, 1)
            soundPool = pool
        } catch (_: Throwable) {
            soundPool = null
        }
    }

    fun preload() {
        HapticFeedbackHelper.postFeedback {
            synchronized(poolLock) { ensureInitLocked() }
        }
    }

    fun playClick(isFuncKey: Boolean = false) {
        HapticFeedbackHelper.postFeedback {
            synchronized(poolLock) {
                ensureInitLocked()
                val pool = soundPool ?: return@synchronized
                val id = if (isFuncKey && funcLoaded) funcSoundId else tapSoundId
                val ready = if (isFuncKey && funcLoaded) true else tapLoaded
                if (ready && id != 0) {
                    try {
                        pool.play(id, 0.72f, 0.72f, 1, 0, 1.0f)
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }

    fun release() {
        HapticFeedbackHelper.postFeedback {
            synchronized(poolLock) {
                try {
                    soundPool?.release()
                } catch (_: Throwable) {
                }
                soundPool = null
                tapLoaded = false
                funcLoaded = false
                initialized = false
            }
        }
    }

    private fun ensureWavFile(name: String, isFunc: Boolean): File {
        val file = File(appContext.cacheDir, name)
        if (file.exists() && file.length() > 44L) return file
        val pcm = synthesizeKeyClickPcm(isFunc)
        val wav = wrapWav(pcm, SAMPLE_RATE)
        FileOutputStream(file).use { it.write(wav) }
        return file
    }

    /** 合成标准清脆手机端按键短音（普通键清亮、功能键微沉） */
    private fun synthesizeKeyClickPcm(isFunc: Boolean): ShortArray {
        val durationMs = if (isFunc) 13 else 11
        val count = SAMPLE_RATE * durationMs / 1000
        val out = ShortArray(count)
        val startFreq = if (isFunc) 1320.0 else 1880.0
        val endFreq = if (isFunc) 280.0 else 390.0
        var phase = 0.0
        var seed = if (isFunc) 0x51A7B3 else 0x1F3D9B

        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val progress = i.toDouble() / count
            val freq = endFreq + (startFreq - endFreq) * exp(-t * 380.0)
            phase += 2.0 * PI * freq / SAMPLE_RATE

            // 线性伪随机微噪声模拟按键瞬间起振冲击
            seed = seed * 1664525 + 1013904223
            val noise = ((seed ushr 16) and 0xFFFF) / 32768.0 - 1.0
            val transientNoise = noise * 0.22 * exp(-t * 950.0)

            val tone = sin(phase) * exp(-t * 420.0) + 0.35 * sin(phase * 1.9) * exp(-t * 620.0)
            val tailFade = if (progress > 0.78) (1.0 - (progress - 0.78) / 0.22) else 1.0
            val sample = ((tone + transientNoise) * tailFade * 0.56).coerceIn(-0.98, 0.98)
            out[i] = (sample * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun wrapWav(samples: ShortArray, sampleRate: Int): ByteArray {
        val dataSize = samples.size * 2
        val totalDataLen = dataSize + 36
        val byteRate = sampleRate * 2
        val baos = ByteArrayOutputStream(44 + dataSize)

        fun writeAscii(s: String) = baos.write(s.toByteArray(Charsets.US_ASCII))
        fun writeIntLE(v: Int) {
            baos.write(v and 0xFF)
            baos.write((v ushr 8) and 0xFF)
            baos.write((v ushr 16) and 0xFF)
            baos.write((v ushr 24) and 0xFF)
        }
        fun writeShortLE(v: Int) {
            baos.write(v and 0xFF)
            baos.write((v ushr 8) and 0xFF)
        }

        writeAscii("RIFF")
        writeIntLE(totalDataLen)
        writeAscii("WAVE")
        writeAscii("fmt ")
        writeIntLE(16) // PCM chunk size
        writeShortLE(1) // PCM format
        writeShortLE(1) // mono
        writeIntLE(sampleRate)
        writeIntLE(byteRate)
        writeShortLE(2) // block align
        writeShortLE(16) // bits per sample
        writeAscii("data")
        writeIntLE(dataSize)
        for (s in samples) {
            writeShortLE(s.toInt())
        }
        return baos.toByteArray()
    }

    private companion object {
        const val SAMPLE_RATE = 44100
    }
}
