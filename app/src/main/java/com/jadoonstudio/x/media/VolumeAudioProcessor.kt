package com.jadoonstudio.x.media

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Per-clip gain for export. Scales 16-bit PCM samples; passthrough when
 * gain == 1 or the input is not 16-bit PCM (honest fallback: untouched).
 */
class VolumeAudioProcessor(private val gain: Float) : BaseAudioProcessor() {

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (gain == 1f || inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) AudioProcessor.AudioFormat.NOT_SET
        else inputAudioFormat

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        inputBuffer.order(ByteOrder.nativeOrder())
        val out = replaceOutputBuffer(remaining)
        while (inputBuffer.hasRemaining()) {
            val scaled = (inputBuffer.short * gain).toInt()
            out.putShort(scaled.coerceIn(-32768, 32767).toShort())
        }
        out.flip()
    }

    override fun onFlush() {
        // Base class discards pending output; nothing extra to release.
    }

    override fun onReset() {
        // Gain is immutable; no state to clear.
    }
}
