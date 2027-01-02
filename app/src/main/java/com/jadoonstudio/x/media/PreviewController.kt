package com.jadoonstudio.x.media

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import com.jadoonstudio.x.core.Clip
import com.jadoonstudio.x.core.ClipKind
import com.jadoonstudio.x.core.Engine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Virtual playhead (v2): a 33 ms clock owns the truth.
 *  - Video player drives the active visual clip with FULL Phase 2 color effects
 *    (LUT, brightness, contrast, saturation, hue, temperature, tint, fxPreset, crop, transform).
 *  - Multi-track audio pool (up to [MAX_AUDIO_PLAYERS] concurrent tracks) mixes
 *    music, voiceover, AND on-device synthesized SfxSynth WAV clips simultaneously,
 *    with live fade-in/fade-out envelopes.
 *
 * All methods must be called from the main thread.
 */
@OptIn(UnstableApi::class)
class PreviewController(
    private val context: Context,
    private val engine: Engine,
    private val scope: CoroutineScope
) {
    private val videoAudioDsp = LiveAudioDspProcessor()
    val videoPlayer: ExoPlayer = buildDspPlayer(videoAudioDsp)

    // Keep public primary audioPlayer reference for backward compatibility
    private val audioDsps: List<LiveAudioDspProcessor> = List(MAX_AUDIO_PLAYERS) { LiveAudioDspProcessor() }
    private val audioPool: List<ExoPlayer> = List(MAX_AUDIO_PLAYERS) { i ->
        buildDspPlayer(audioDsps[i]).apply { playWhenReady = false }
    }
    val audioPlayer: ExoPlayer get() = audioPool.first()

    private fun buildDspPlayer(dsp: LiveAudioDspProcessor): ExoPlayer {
        val rf = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(arrayOf(dsp))
                .build()
        }
        return ExoPlayer.Builder(context, rf).build()
    }

    private val slotClipId = arrayOfNulls<String>(MAX_AUDIO_PLAYERS)
    private val slotSpeed = FloatArray(MAX_AUDIO_PLAYERS) { 1f }

    private var tickJob: Job? = null
    private var lastTick = 0L
    private var videoClipId: String? = null
    private var videoFxKey = ""
    private var videoSpeed = 1f
    private var prefetchedClipId: String? = null

    init {
        videoPlayer.playWhenReady = false
    }

    fun setPlaying(playing: Boolean) {
        engine.setPlayingFlag(playing)
        if (playing) startTicker() else stopTicker()
        refresh()
    }

    /** Re-cue video and all active audio/SFX players at [ms]. */
    fun seek(ms: Long) {
        syncVideo(ms)
        syncAudioTracks(ms)
    }

    /** Cheap idempotent sync at the current playhead; safe on every emit. */
    fun refresh() = seek(engine.state.playheadMs)

    private fun startTicker() {
        if (tickJob?.isActive == true) return
        lastTick = SystemClock.elapsedRealtime()
        tickJob = scope.launch(Dispatchers.Main.immediate) {
            while (isActive && engine.state.playing) {
                val now = SystemClock.elapsedRealtime()
                val delta = now - lastTick
                lastTick = now
                val duration = engine.state.project.durationMs
                val next = engine.state.playheadMs + delta
                if (duration > 0 && next >= duration) {
                    engine.setPlayhead(duration)
                    setPlaying(false)
                    break
                }
                engine.setPlayhead(next)
                delay(33)
            }
        }
    }

    private fun stopTicker() {
        tickJob?.cancel()
        tickJob = null
    }

    private fun visible(state: com.jadoonstudio.x.core.EditorState, trackId: String): Boolean =
        state.project.track(trackId)?.visible != false

    private fun syncVideo(ms: Long) {
        val state = engine.state
        val active = state.project.videoSequence()
            .firstOrNull { ms >= it.startMs && ms < it.endMs && visible(state, it.trackId) }
        if (active == null || active.uri == null) {
            videoPlayer.playWhenReady = false
            videoClipId = null
            return
        }
        val sourceMs = active.sourceOffsetMs + ((ms - active.startMs) * active.speed).toLong()
        if (active.id != videoClipId) {
            videoPlayer.setMediaItem(MediaItem.fromUri(previewUri(active)), sourceMs)
            videoPlayer.setVideoEffects(EffectsFactory.clipVideoEffects(active))
            videoPlayer.playbackParameters = PlaybackParameters(active.speed)
            videoPlayer.prepare()
            videoClipId = active.id
            videoFxKey = fxKey(active)
            videoSpeed = active.speed
        } else {
            val key = fxKey(active)
            if (key != videoFxKey) {
                videoPlayer.setVideoEffects(EffectsFactory.clipVideoEffects(active))
                videoFxKey = key
            }
            if (active.speed != videoSpeed) {
                videoPlayer.playbackParameters = PlaybackParameters(active.speed)
                videoSpeed = active.speed
            }
            val driftThresholdMs = if (state.playing) 180L else 60L
            if (abs(videoPlayer.currentPosition - sourceMs) > driftThresholdMs) videoPlayer.seekTo(sourceMs)
        }
        // Warm up the next visible video clip's URI on IO when approaching a cut
        if (active.endMs - ms in 1L..1500L) {
            val next = state.project.videoSequence()
                .firstOrNull { it.startMs >= active.endMs && it.uri != null && visible(state, it.trackId) }
            if (next != null && next.id != prefetchedClipId) {
                prefetchedClipId = next.id
                val nextClip = next
                scope.launch(Dispatchers.IO) {
                    runCatching { previewUri(nextClip) }
                }
            }
        }
        // Live audio DSP + envelope on video clip itself
        videoAudioDsp.updateFrom(active)
        videoPlayer.volume = computePreviewVolume(active, ms)
        videoPlayer.playWhenReady = state.playing
    }

    private val sfxUriCache = java.util.concurrent.ConcurrentHashMap<String, Uri>()
    private val sfxPending = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    private fun previewUri(clip: Clip): Uri {
        val proxy = clip.proxyUri?.trim()
        if (!proxy.isNullOrBlank()) {
            val f = java.io.File(proxy.removePrefix("file://"))
            if (proxy.startsWith("file://") || proxy.startsWith("/")) {
                if (f.exists() && f.length() > 0L) return MediaProbe.uri(proxy)
            } else {
                return MediaProbe.uri(proxy)
            }
        }
        return MediaProbe.uri(clip.uri!!)
    }

    private fun resolveAudioUri(clip: Clip): Uri? {
        if (!clip.uri.isNullOrBlank()) return MediaProbe.uri(clip.uri)
        val preset = clip.sfxPreset
        if (preset.isNotBlank()) {
            sfxUriCache[preset]?.let { return it }
            if (sfxPending.add(preset)) {
                scope.launch(Dispatchers.IO) {
                    val uri = runCatching { Uri.fromFile(SfxSynth.render(context, preset)) }.getOrNull()
                    if (uri != null) sfxUriCache[preset] = uri
                    sfxPending.remove(preset)
                    if (uri != null) {
                        scope.launch(Dispatchers.Main.immediate) { refresh() }
                    }
                }
            }
        }
        return null
    }

    private val _audioOverflowFlow = MutableStateFlow(0)
    val audioOverflowFlow: StateFlow<Int> = _audioOverflowFlow
    @Volatile var audioOverflowCount: Int = 0
        private set
    private var lastOverflowLogMs: Long = 0L

    private fun isSpeechClip(state: com.jadoonstudio.x.core.EditorState, c: Clip): Boolean {
        if (c.muted) return false
        if (c.isolateMode.equals("voice", ignoreCase = true)) return true
        val trackName = state.project.track(c.trackId)?.name?.lowercase().orEmpty()
        return listOf("voice", "vo", "dialog", "speech", "mic", "narrat").any { trackName.contains(it) }
    }

    private fun syncAudioTracks(ms: Long) {
        val state = engine.state
        val allActive = state.project.clips
            .filter {
                it.kind == ClipKind.AUDIO &&
                    (!it.uri.isNullOrBlank() || it.sfxPreset.isNotBlank()) &&
                    visible(state, it.trackId) &&
                    ms >= it.startMs && ms < it.endMs
            }
            .sortedWith(compareByDescending<Clip> { it.id == state.selectedClipId }.thenByDescending { it.volume }.thenBy { it.startMs })
        val overflow = (allActive.size - MAX_AUDIO_PLAYERS).coerceAtLeast(0)
        audioOverflowCount = overflow
        _audioOverflowFlow.value = overflow
        if (overflow > 0 && ms - lastOverflowLogMs > 2000L) {
            lastOverflowLogMs = ms
            android.util.Log.w("PreviewController", "Audio preview cap ($MAX_AUDIO_PLAYERS) reached: $overflow extra clip(s) skipped")
        }
        val activeClips = allActive.take(MAX_AUDIO_PLAYERS)
        val speechActive = state.project.clips.any {
            (it.kind == ClipKind.AUDIO || it.kind == ClipKind.VIDEO) &&
                visible(state, it.trackId) &&
                ms >= it.startMs && ms < it.endMs &&
                isSpeechClip(state, it)
        }

        // Reuse slots already bound to the same clip to avoid re-preparing
        val assigned = arrayOfNulls<Clip>(MAX_AUDIO_PLAYERS)
        val remaining = mutableListOf<Clip>()
        for (clip in activeClips) {
            val existingIdx = slotClipId.indexOfFirst { it == clip.id }
            if (existingIdx in assigned.indices && assigned[existingIdx] == null) {
                assigned[existingIdx] = clip
            } else {
                remaining.add(clip)
            }
        }
        for (clip in remaining) {
            val freeIdx = assigned.indexOfFirst { it == null }
            if (freeIdx != -1) assigned[freeIdx] = clip
        }

        for (i in audioPool.indices) {
            val player = audioPool[i]
            val clip = assigned[i]
            if (clip == null) {
                player.playWhenReady = false
                slotClipId[i] = null
                continue
            }
            val uri = resolveAudioUri(clip)
            if (uri == null) {
                player.playWhenReady = false
                slotClipId[i] = null
                continue
            }
            val sourceMs = clip.sourceOffsetMs + ((ms - clip.startMs) * clip.speed).toLong()
            if (clip.id != slotClipId[i]) {
                player.setMediaItem(MediaItem.fromUri(uri), sourceMs)
                player.playbackParameters = PlaybackParameters(clip.speed)
                player.prepare()
                slotClipId[i] = clip.id
                slotSpeed[i] = clip.speed
            } else {
                if (clip.speed != slotSpeed[i]) {
                    player.playbackParameters = PlaybackParameters(clip.speed)
                    slotSpeed[i] = clip.speed
                }
                if (abs(player.currentPosition - sourceMs) > 200) player.seekTo(sourceMs)
            }
            audioDsps[i].updateFrom(clip)
            val duckFactor = if (speechActive && clip.sfxPreset.isBlank() && !isSpeechClip(state, clip)) 0.38f else 1f
            player.volume = computePreviewVolume(clip, ms, duckFactor)
            player.playWhenReady = state.playing
        }
    }

    private fun computePreviewVolume(clip: Clip, ms: Long, duckFactor: Float = 1f): Float {
        if (clip.muted) return 0f
        var env = 1f
        val localMs = (ms - clip.startMs).coerceAtLeast(0L)
        val remMs = (clip.endMs - ms).coerceAtLeast(0L)
        if (clip.fadeInMs > 0L && localMs < clip.fadeInMs) {
            env *= (localMs.toFloat() / clip.fadeInMs.toFloat()).coerceIn(0f, 1f)
        }
        if (clip.fadeOutMs > 0L && remMs < clip.fadeOutMs) {
            env *= (remMs.toFloat() / clip.fadeOutMs.toFloat()).coerceIn(0f, 1f)
        }
        return (clip.volume * env * duckFactor).coerceIn(0f, 2f)
    }

    private fun fxKey(c: Clip): String =
        "${c.lut}|${c.brightness}|${c.contrast}|${c.saturation}|${c.hue}|${c.temperature}|${c.tint}|" +
            "${c.fxPreset}|${c.blur}|${c.vignette}|${c.sharpen}|${c.grain}|" +
            "${c.chromaEnabled}|${c.chromaHex}|${c.chromaTolerance}|${c.chromaFeather}|${c.chromaSpill}|" +
            "${c.blendMode}|${c.cropT}|${c.cropB}|${c.cropL}|${c.cropR}|${c.scale}|${c.rotation}|${c.flipH}|${c.flipV}|" +
            "${c.tiltX}|${c.tiltY}|${c.transitionIn}|${c.transitionOut}|${c.transitionDurMs}|${c.durationMs}|${c.offsetX}|${c.offsetY}|${c.opacity}"

    fun release() {
        stopTicker()
        videoPlayer.release()
        audioPool.forEach { it.release() }
    }

    companion object {
        const val MAX_AUDIO_PLAYERS = 8
    }
}

/**
 * Live zero-reprepare 16-bit PCM DSP processor matching ClipAudioProcessor
 * for real-time EQ, stereo pan, audioPreset, and isolateMode in ExoPlayer preview.
 */
@OptIn(UnstableApi::class)
private class LiveAudioDspProcessor : BaseAudioProcessor() {
    @Volatile private var lowGain = 1f
    @Volatile private var midGain = 1f
    @Volatile private var highGain = 1f
    @Volatile private var leftPan = 1f
    @Volatile private var rightPan = 1f
    @Volatile private var bypass = true

    private val lpState = FloatArray(8)
    private val hpPrevIn = FloatArray(8)
    private val hpPrevOut = FloatArray(8)
    private var sampleRate = 44100
    private var channels = 2

    private fun dbToLin(db: Float): Float = 10f.pow(db.coerceIn(-18f, 18f) / 20f)

    fun updateFrom(c: Clip) {
        val noOp = c.pan == 0f && c.eqLow == 0f && c.eqMid == 0f && c.eqHigh == 0f
        bypass = noOp
        if (noOp) return

        // Single source of truth: EngineExtraPro bakes preset/isolate offsets into clip.eqLow/Mid/High.
        lowGain = dbToLin(c.eqLow)
        midGain = dbToLin(c.eqMid)
        highGain = dbToLin(c.eqHigh)

        val p = (c.pan.coerceIn(-100f, 100f) + 100f) / 200f
        val angle = p * (PI / 2.0)
        leftPan = (cos(angle) * 1.4142135).toFloat().coerceIn(0f, 1.42f)
        rightPan = (sin(angle) * 1.4142135).toFloat().coerceIn(0f, 1.42f)
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount < 1) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8000)
        channels = inputAudioFormat.channelCount.coerceIn(1, 8)
        lpState.fill(0f)
        hpPrevIn.fill(0f)
        hpPrevOut.fill(0f)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val out = replaceOutputBuffer(remaining).order(ByteOrder.LITTLE_ENDIAN)
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        if (bypass) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        val frameCount = remaining / (channels * 2)
        val lpAlpha = (2.0 * PI * 280.0 / sampleRate).toFloat().coerceIn(0.01f, 0.4f)
        val hpAlpha = (1.0 / (1.0 + 2.0 * PI * 3200.0 / sampleRate)).toFloat().coerceIn(0.5f, 0.99f)
        val lg = lowGain
        val mg = midGain
        val hg = highGain
        val lPan = leftPan
        val rPan = rightPan

        for (f in 0 until frameCount) {
            for (ch in 0 until channels) {
                val raw = inputBuffer.short.toFloat() / 32768f
                val lp = lpState[ch] + lpAlpha * (raw - lpState[ch])
                lpState[ch] = lp
                val hp = hpAlpha * (hpPrevOut[ch] + raw - hpPrevIn[ch])
                hpPrevIn[ch] = raw
                hpPrevOut[ch] = hp
                val mid = raw - lp - hp
                var s = lp * lg + mid * mg + hp * hg
                if (channels == 2) s *= if (ch == 0) lPan else rPan
                out.putShort((s.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
            }
        }
        out.flip()
    }
}
