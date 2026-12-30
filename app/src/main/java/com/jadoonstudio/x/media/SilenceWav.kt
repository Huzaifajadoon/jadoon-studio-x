package com.jadoonstudio.x.media

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Generates silent PCM WAV fillers so audio timelines stay continuous
 * (gaps before/between music clips). Cached per duration in cacheDir.
 */
object SilenceWav {

    private const val SAMPLE_RATE = 44100
    private const val CHANNELS = 2
    private const val BITS = 16

    fun file(context: Context, durationMs: Long): File {
        val ms = durationMs.coerceAtLeast(40L)
        val dir = File(context.cacheDir, "silence").apply { mkdirs() }
        val f = File(dir, "silence_${ms}.wav")
        if (f.exists() && f.length() > 44) return f
        val frames = (ms * SAMPLE_RATE / 1000).toInt()
        val dataBytes = frames * CHANNELS * (BITS / 8)
        FileOutputStream(f).use { out ->
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            header.put("RIFF".toByteArray(Charsets.US_ASCII))
            header.putInt(36 + dataBytes)
            header.put("WAVE".toByteArray(Charsets.US_ASCII))
            header.put("fmt ".toByteArray(Charsets.US_ASCII))
            header.putInt(16)
            header.putShort(1) // PCM
            header.putShort(CHANNELS.toShort())
            header.putInt(SAMPLE_RATE)
            header.putInt(SAMPLE_RATE * CHANNELS * BITS / 8)
            header.putShort((CHANNELS * BITS / 8).toShort())
            header.putShort(BITS.toShort())
            header.put("data".toByteArray(Charsets.US_ASCII))
            header.putInt(dataBytes)
            out.write(header.array())
            val chunk = ByteArray(64 * 1024) // zeros = silence
            var left = dataBytes
            while (left > 0) {
                val n = minOf(left, chunk.size)
                out.write(chunk, 0, n)
                left -= n
            }
        }
        return f
    }
}
