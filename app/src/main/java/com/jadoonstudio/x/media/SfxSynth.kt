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
    private const val SAMPLE_RATE = 44100

    fun render(context: Context, presetId: String): File {
        val dir = File(context.cacheDir, "sfx").apply { mkdirs() }
        val preset = Catalogs.findSfx(presetId) ?: Catalogs.SFX_PRESETS.first()
        val out = File(dir, "${preset.id}_v2.wav")
        if (out.exists() && out.length() > 44) return out

        val totalSamples = (SAMPLE_RATE * preset.durationSec.coerceIn(0.08f, 2.5f)).toInt()
        val pcm = ShortArray(totalSamples)
        val rng = Random(preset.id.hashCode())
        val isNoise = preset.id.startsWith("whoosh") || preset.id.startsWith("swoosh") ||
            preset.id.startsWith("swish") || preset.id.startsWith("swipe") || preset.id.startsWith("shutter")
        val isRiser = preset.id.startsWith("riser")
        val isDrop = preset.id.startsWith("sub-drop") || preset.id.startsWith("boom") || preset.id.startsWith("impact")
        val fadeEdge = (SAMPLE_RATE * 0.005f).toInt().coerceAtLeast(16)
        var lpState = 0f
        var phaseAcc = 0f

        for (i in 0 until totalSamples) {
            val t = i.toFloat() / SAMPLE_RATE
            val p = i.toFloat() / totalSamples
            val baseEnv = when {
                isRiser -> p * p * (0.35f + 0.65f * p)
                isNoise -> sin(p * PI).toFloat()
                isDrop -> exp(-p * 3.8).toFloat()
                else -> exp(-p * 4.5).toFloat()
            }
            val edgeEnv = when {
                i < fadeEdge -> i.toFloat() / fadeEdge
                i > totalSamples - fadeEdge -> ((totalSamples - i).toFloat() / fadeEdge).coerceAtLeast(0f)
                else -> 1f
            }
            val env = baseEnv * edgeEnv
            val freq = when {
                isRiser -> preset.freqHz * (0.35f + p * 2.6f)
                isDrop -> preset.freqHz * (1.8f - p * 1.35f).coerceAtLeast(0.28f)
                isNoise -> preset.freqHz * (0.7f + 0.6f * sin(p * PI).toFloat())
                else -> preset.freqHz
            }
            phaseAcc += freq / SAMPLE_RATE
            val ph = phaseAcc % 1f
            val white = rng.nextFloat() * 2f - 1f
            val cutoff = (0.04f + 0.45f * (if (isRiser) p else sin(p * PI).toFloat())).coerceIn(0.03f, 0.7f)
            lpState += cutoff * (white - lpState)

            val raw = when {
                isNoise -> lpState * 0.75f + sin(2f * PI * phaseAcc).toFloat() * 0.18f + white * 0.08f
                isRiser -> {
                    val osc1 = sin(2f * PI * phaseAcc).toFloat()
                    val osc2 = sin(2f * PI * phaseAcc * 1.006f).toFloat()
                    (osc1 * 0.45f + osc2 * 0.35f + lpState * 0.35f)
                }
                isDrop -> {
                    val sub = sin(2f * PI * phaseAcc).toFloat()
                    val punch = if (p < 0.08f) (1f - p / 0.08f) * lpState * 0.5f else 0f
                    kotlin.math.tanh(((sub * 0.9f + punch) * 1.25f).toDouble()).toFloat()
                }
                else -> {
                    val osc = when (preset.wave) {
                        "square" -> if (ph < 0.5f) 0.65f else -0.65f
                        "sawtooth" -> (ph * 2f - 1f) * 0.7f
                        "triangle" -> (kotlin.math.abs(ph * 4f - 2f) - 1f) * 0.8f
                        else -> sin(2f * PI * phaseAcc).toFloat()
                    }
                    val harmonic = sin(2f * PI * phaseAcc * 2f).toFloat() * 0.2f
                    osc * 0.82f + harmonic
                }
            }
            pcm[i] = (raw * env * 25500f).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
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

