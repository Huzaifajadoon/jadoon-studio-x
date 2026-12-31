package com.jadoonstudio.x.media

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import com.jadoonstudio.x.core.Clip
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * Lightweight, allocation-free 16-bit PCM audio processor for Media3 Transformer export.
 * Applies: gain (volume), fade-in, fade-out, stereo pan, 3-band shelving EQ,
 * and voice/music isolation hints — all in a single pass with zero native deps.
 */
class ClipAudioProcessor(
    private val gain: Float,
    private val pan: Float = 0f,
    private val fadeInMs: Long = 0L,
    private val fadeOutMs: Long = 0L,
    private val durationMs: Long = 0L,
    private val eqLowDb: Float = 0f,
    private val eqMidDb: Float = 0f,
    private val eqHighDb: Float = 0f,
    private val audioPreset: String = "flat",
    private val isolateMode: String = "flat"
) : BaseAudioProcessor() {

    private var sampleRate = 44100
    private var channels = 2
    private var frameIndex = 0L
    private var totalFrames = 0L
    private var fadeInFrames = 0L
    private var fadeOutFrames = 0L

    // Simple 1-pole filter state per channel (max 8 channels)
    private val lpState = FloatArray(8)
    private val hpPrevIn = FloatArray(8)
    private val hpPrevOut = FloatArray(8)

    private var lowGain = 1f
    private var midGain = 1f
    private var highGain = 1f
    private var leftPan = 1f
    private var rightPan = 1f

    private fun dbToLin(db: Float): Float = 10f.pow(db.coerceIn(-18f, 18f) / 20f)

    fun isNoOp(): Boolean =
        gain == 1f &&
            pan == 0f &&
            fadeInMs <= 0L &&
            fadeOutMs <= 0L &&
            eqLowDb == 0f &&
            eqMidDb == 0f &&
            eqHighDb == 0f &&
            (audioPreset.isBlank() || audioPreset == "flat") &&
            (isolateMode.isBlank() || isolateMode == "flat")

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (isNoOp() || inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount < 1) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8000)
        channels = inputAudioFormat.channelCount.coerceIn(1, 8)
        totalFrames = (durationMs.coerceAtLeast(0L) * sampleRate) / 1000L
        fadeInFrames = (fadeInMs.coerceAtLeast(0L) * sampleRate) / 1000L
        fadeOutFrames = (fadeOutMs.coerceAtLeast(0L) * sampleRate) / 1000L

        var low = eqLowDb
        var mid = eqMidDb
        var high = eqHighDb
        when (audioPreset.lowercase()) {
            "podcast", "voice" -> { low -= 3f; mid += 3f; high += 2f }
            "bass", "punch" -> { low += 6f; mid -= 1f }
            "bright", "crisp" -> { high += 5f; mid += 1f }
            "warm" -> { low += 3f; mid += 1f; high -= 2f }
            "radio" -> { low -= 9f; mid += 5f; high -= 6f }
        }
        when (isolateMode.lowercase()) {
            "voice" -> { low -= 6f; mid += 3f; high -= 2f }
            "music" -> { mid -= 3f; low += 2f; high += 2f }
        }
        lowGain = dbToLin(low)
        midGain = dbToLin(mid)
        highGain = dbToLin(high)

        // Constant-power pan curve (-100 = left, 0 = center, +100 = right)
        val p = (pan.coerceIn(-100f, 100f) + 100f) / 200f // 0..1
        val angle = p * (PI / 2.0)
        leftPan = (cos(angle) * 1.4142135).toFloat().coerceIn(0f, 1.42f)
        rightPan = (sin(angle) * 1.4142135).toFloat().coerceIn(0f, 1.42f)

        frameIndex = 0L
        lpState.fill(0f)
        hpPrevIn.fill(0f)
        hpPrevOut.fill(0f)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        inputBuffer.order(ByteOrder.nativeOrder())
        val out = replaceOutputBuffer(remaining)
        val frameBytes = channels * 2
        val hasEq = lowGain != 1f || midGain != 1f || highGain != 1f

        while (inputBuffer.remaining() >= frameBytes) {
            var env = gain
            if (fadeInFrames > 0 && frameIndex < fadeInFrames) {
                env *= frameIndex.toFloat() / fadeInFrames.toFloat()
            }
            if (fadeOutFrames > 0 && totalFrames > 0) {
                val rem = totalFrames - frameIndex
                if (rem <= fadeOutFrames) {
                    env *= (rem.coerceAtLeast(0L).toFloat() / fadeOutFrames.toFloat())
                }
            }

            for (ch in 0 until channels) {
                var sample = inputBuffer.short.toFloat()
                if (hasEq) {
                    // Simple 3-band split: lpState ~ 300Hz, hp ~ 3kHz
                    val lp = lpState[ch] + 0.045f * (sample - lpState[ch])
                    lpState[ch] = lp
                    val hp = 0.72f * (hpPrevOut[ch] + sample - hpPrevIn[ch])
                    hpPrevIn[ch] = sample
                    hpPrevOut[ch] = hp
                    val mid = sample - lp - hp
                    sample = lp * lowGain + mid * midGain + hp * highGain
                }
                if (channels >= 2 && pan != 0f) {
                    sample *= if (ch == 0) leftPan else if (ch == 1) rightPan else 1f
                }
                val scaled = (sample * env).toInt().coerceIn(-32768, 32767)
                out.putShort(scaled.toShort())
            }
            frameIndex++
        }
        out.flip()
    }

    override fun onFlush() {
        frameIndex = 0L
        lpState.fill(0f)
        hpPrevIn.fill(0f)
        hpPrevOut.fill(0f)
    }

    override fun onReset() {
        onFlush()
    }

    companion object {
        fun fromClip(c: Clip): ClipAudioProcessor = ClipAudioProcessor(
            gain = if (c.muted) 0f else c.volume.coerceIn(0f, 3f),
            pan = c.pan,
            fadeInMs = c.fadeInMs,
            fadeOutMs = c.fadeOutMs,
            durationMs = c.durationMs,
            eqLowDb = c.eqLow,
            eqMidDb = c.eqMid,
            eqHighDb = c.eqHigh,
            audioPreset = c.audioPreset,
            isolateMode = c.isolateMode
        )
    }
}

