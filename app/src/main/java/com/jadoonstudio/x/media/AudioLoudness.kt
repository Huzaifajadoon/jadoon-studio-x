package com.jadoonstudio.x.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Offline 16-bit PCM loudness analyzer using MediaExtractor + MediaCodec.
 * Applies a lightweight ITU-R BS.1770-style high-pass gate (~60 Hz) before
 * computing RMS dBFS (integrated LUFS approximation) and true sample peak.
 *
 * Must be called on Dispatchers.IO.
 */
object AudioLoudness {

    data class Report(
        val lufsApprox: Float,
        val peakDb: Float,
        val sampleCount: Long
    ) {
        /** Recommended linear gain multiplier to hit [targetLufs] safely without clipping. */
        fun recommendedGain(targetLufs: Float = -14f): Float {
            val deltaDb = (targetLufs.coerceIn(-30f, -1f) - lufsApprox).coerceIn(-18f, 18f)
            val linear = 10.0.pow(deltaDb / 20.0).toFloat()
            val peakLinear = 10.0.pow(peakDb / 20.0).toFloat().coerceAtLeast(1e-4f)
            val safeMax = (0.98f / peakLinear).coerceIn(0.25f, 3.0f)
            return linear.coerceIn(0.1f, safeMax)
        }
    }

    fun analyze(
        context: Context,
        uriStr: String,
        offsetMs: Long = 0L,
        durMs: Long = 0L
    ): Report? {
        val ext = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            ext.setDataSource(context, Uri.parse(uriStr), null)
            var trackIdx = -1
            var mime = ""
            var sampleRate = 48000
            for (i in 0 until ext.trackCount) {
                val fmt = ext.getTrackFormat(i)
                val m = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (m.startsWith("audio/")) {
                    trackIdx = i
                    mime = m
                    if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                    }
                    break
                }
            }
            if (trackIdx < 0) return null
            ext.selectTrack(trackIdx)
            if (offsetMs > 0L) ext.seekTo(offsetMs * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(ext.getTrackFormat(trackIdx), null, null, 0)
                start()
            }

            val endUs = if (durMs > 0L) (offsetMs + durMs) * 1000L else Long.MAX_VALUE
            val info = MediaCodec.BufferInfo()
            val hpAlpha = (1.0 / (1.0 + 2.0 * Math.PI * 60.0 / sampleRate)).toFloat()
            var prevIn = 0f
            var prevOut = 0f
            var sumSq = 0.0
            var peak = 0f
            var samples = 0L
            var inputDone = false
            var outputDone = false
            var guard = 0

            while (!outputDone && guard++ < 4000) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(3_000L)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)!!
                        val read = ext.readSampleData(buf, 0)
                        val pts = ext.sampleTime
                        if (read < 0 || pts > endUs) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, read, pts, 0)
                            ext.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 3_000L)
                if (outIdx >= 0) {
                    if (info.size > 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)!!
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        val sBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        while (sBuf.hasRemaining()) {
                            val raw = sBuf.get().toFloat() / 32768f
                            val a = abs(raw)
                            if (a > peak) peak = a
                            val w = hpAlpha * (prevOut + raw - prevIn)
                            prevIn = raw
                            prevOut = w
                            sumSq += (w * w).toDouble()
                            samples++
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                }
            }
            if (samples == 0L) return null
            val rms = sqrt(sumSq / samples).coerceAtLeast(1e-6)
            val lufsApprox = (-0.691 + 20.0 * log10(rms)).toFloat().coerceIn(-70f, 0f)
            val peakDb = (20.0 * log10(peak.coerceAtLeast(1e-6f).toDouble())).toFloat().coerceIn(-70f, 0f)
            Report(lufsApprox = lufsApprox, peakDb = peakDb, sampleCount = samples)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { ext.release() }
        }
    }
}
