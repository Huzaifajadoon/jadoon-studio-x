package com.jadoonstudio.x.media

import android.content.Context
import com.jadoonstudio.x.core.Catalogs
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pure on-device PCM WAV synthesizer for all 100 SFX presets — zero network,
 * zero bundled assets, tiny APK footprint.
 */
object SfxSynth {
    private const val SAMPLE_RATE = 22050

    fun render(context: Context, presetId: String): File {
        val dir = File(context.cacheDir, "sfx").apply { mkdirs() }
        val preset = Catalogs.findSfx(presetId) ?: Catalogs.SFX_PRESETS.first()
        val out = File(dir, "${preset.id}.wav")
        if (out.exists() && out.length() > 44) return out

        val totalSamples = (SAMPLE_RATE * preset.durationSec.coerceIn(0.08f, 2.5f)).toInt()
        val pcm = ShortArray(totalSamples)
        val rng = Random(preset.id.hashCode())
        val isNoise = preset.id.startsWith("whoosh") || preset.id.startsWith("swoosh") ||
            preset.id.startsWith("swish") || preset.id.startsWith("swipe") || preset.id.startsWith("shutter")
        val isRiser = preset.id.startsWith("riser")
        val isDrop = preset.id.startsWith("sub-drop") || preset.id.startsWith("boom") || preset.id.startsWith("impact")

        for (i in 0 until totalSamples) {
            val t = i.toFloat() / SAMPLE_RATE
            val p = i.toFloat() / totalSamples
            val env = when {
                isRiser -> p * p
                isNoise -> sin(p * PI).toFloat()
                else -> exp(-p * 5.0).toFloat()
            }
            val freq = when {
                isRiser -> preset.freqHz * (0.4f + p * 2.2f)
                isDrop -> preset.freqHz * (1.6f - p * 1.25f)
                else -> preset.freqHz
            }
            val sample = if (isNoise) {
                (rng.nextFloat() * 2f - 1f) * 0.65f + sin(2f * PI * freq * t).toFloat() * 0.2f
            } else {
                val ph = (t * freq) % 1f
                when (preset.wave) {
                    "square" -> if (ph < 0.5f) 0.7f else -0.7f
                    "sawtooth" -> (ph * 2f - 1f) * 0.75f
                    "triangle" -> (kotlin.math.abs(ph * 4f - 2f) - 1f) * 0.85f
                    else -> sin(2f * PI * freq * t).toFloat()
                }
            }
            pcm[i] = (sample * env * 24000f).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        writeWav(out, pcm)
        return out
    }

    private fun writeWav(file: File, pcm: ShortArray) {
        val dataBytes = pcm.size * 2
        val totalSize = 36 + dataBytes
        RandomAccessFile(file, "rw").use { raf ->
            raf.setLength(0)
            raf.writeBytes("RIFF")
            raf.writeInt(Integer.reverseBytes(totalSize))
            raf.writeBytes("WAVEfmt ")
            raf.writeInt(Integer.reverseBytes(16))
            raf.writeShort(java.lang.Short.reverseBytes(1.toShort()).toInt())
            raf.writeShort(java.lang.Short.reverseBytes(1.toShort()).toInt())
            raf.writeInt(Integer.reverseBytes(SAMPLE_RATE))
            raf.writeInt(Integer.reverseBytes(SAMPLE_RATE * 2))
            raf.writeShort(java.lang.Short.reverseBytes(2.toShort()).toInt())
            raf.writeShort(java.lang.Short.reverseBytes(16.toShort()).toInt())
            raf.writeBytes("data")
            raf.writeInt(Integer.reverseBytes(dataBytes))
            val bytes = ByteArray(dataBytes)
            for (i in pcm.indices) {
                val s = pcm[i].toInt()
                bytes[i * 2] = (s and 0xFF).toByte()
                bytes[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
            }
            raf.write(bytes)
        }
    }
}

