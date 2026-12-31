package com.jadoonstudio.x.media

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.ExoPlayer
import com.jadoonstudio.x.core.Clip
import com.jadoonstudio.x.core.ClipKind
import com.jadoonstudio.x.core.Engine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
class PreviewController(
    private val context: Context,
    private val engine: Engine,
    private val scope: CoroutineScope
) {
    val videoPlayer: ExoPlayer = ExoPlayer.Builder(context).build()

    // Keep public primary audioPlayer reference for backward compatibility
    private val audioPool: List<ExoPlayer> = List(MAX_AUDIO_PLAYERS) {
        ExoPlayer.Builder(context).build().apply { playWhenReady = false }
    }
    val audioPlayer: ExoPlayer get() = audioPool.first()

    private val slotClipId = arrayOfNulls<String>(MAX_AUDIO_PLAYERS)
    private val slotSpeed = FloatArray(MAX_AUDIO_PLAYERS) { 1f }

    private var tickJob: Job? = null
    private var lastTick = 0L
    private var videoClipId: String? = null
    private var videoFxKey = ""
    private var videoSpeed = 1f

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
            videoPlayer.setMediaItem(MediaItem.fromUri(MediaProbe.uri(active.uri)), sourceMs)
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
            if (abs(videoPlayer.currentPosition - sourceMs) > 150) videoPlayer.seekTo(sourceMs)
        }
        // Live audio envelope on video clip itself
        videoPlayer.volume = computePreviewVolume(active, ms)
        videoPlayer.playWhenReady = state.playing
    }

    private fun resolveAudioUri(clip: Clip): Uri? {
        if (!clip.uri.isNullOrBlank()) return MediaProbe.uri(clip.uri)
        if (clip.sfxPreset.isNotBlank()) {
            return runCatching { Uri.fromFile(SfxSynth.render(context, clip.sfxPreset)) }.getOrNull()
        }
        return null
    }

    private fun syncAudioTracks(ms: Long) {
        val state = engine.state
        val activeClips = state.project.clips
            .filter {
                it.kind == ClipKind.AUDIO &&
                    (!it.uri.isNullOrBlank() || it.sfxPreset.isNotBlank()) &&
                    visible(state, it.trackId) &&
                    ms >= it.startMs && ms < it.endMs
            }
            .sortedBy { it.startMs }
            .take(MAX_AUDIO_PLAYERS)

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
            player.volume = computePreviewVolume(clip, ms)
            player.playWhenReady = state.playing
        }
    }

    private fun computePreviewVolume(clip: Clip, ms: Long): Float {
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
        return (clip.volume * env).coerceIn(0f, 2f)
    }

    private fun fxKey(c: Clip): String =
        "${c.lut}|${c.brightness}|${c.contrast}|${c.saturation}|${c.hue}|${c.temperature}|${c.tint}|" +
            "${c.fxPreset}|${c.cropT}|${c.cropB}|${c.cropL}|${c.cropR}|${c.scale}|${c.rotation}|${c.flipH}|${c.flipV}"

    fun release() {
        stopTicker()
        videoPlayer.release()
        audioPool.forEach { it.release() }
    }

    companion object {
        const val MAX_AUDIO_PLAYERS = 4
    }
}

