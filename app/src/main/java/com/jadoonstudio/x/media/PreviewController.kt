package com.jadoonstudio.x.media

import android.content.Context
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
 * Virtual playhead: a 33 ms clock owns the truth. Video and music players
 * are slaves that are re-cued / drift-corrected against it, so gaps,
 * per-clip speed (PlaybackParameters) and multi-clip timelines stay in sync.
 *
 * Preview plays the first active audio clip; export mixes ALL audio tracks.
 * All methods must be called from the main thread.
 */
class PreviewController(
    context: Context,
    private val engine: Engine,
    private val scope: CoroutineScope
) {
    val videoPlayer: ExoPlayer = ExoPlayer.Builder(context).build()
    val audioPlayer: ExoPlayer = ExoPlayer.Builder(context).build()

    private var tickJob: Job? = null
    private var lastTick = 0L
    private var videoClipId: String? = null
    private var videoFxKey = ""
    private var videoSpeed = 1f
    private var audioClipId: String? = null
    private var audioSpeed = 1f

    init {
        videoPlayer.playWhenReady = false
        audioPlayer.playWhenReady = false
    }

    fun setPlaying(playing: Boolean) {
        engine.setPlayingFlag(playing)
        if (playing) startTicker() else stopTicker()
        refresh()
    }

    /** Re-cue both players at [ms] (called on seeks and state changes). */
    fun seek(ms: Long) {
        syncVideo(ms)
        syncAudio(ms)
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
        videoPlayer.playWhenReady = state.playing
    }

    private fun syncAudio(ms: Long) {
        val state = engine.state
        val active = state.project.clips
            .filter { it.kind == ClipKind.AUDIO && it.uri != null && visible(state, it.trackId) }
            .sortedBy { it.startMs }
            .firstOrNull { ms >= it.startMs && ms < it.endMs }
        if (active == null || active.uri == null) {
            audioPlayer.playWhenReady = false
            audioClipId = null
            return
        }
        val sourceMs = active.sourceOffsetMs + ((ms - active.startMs) * active.speed).toLong()
        if (active.id != audioClipId) {
            audioPlayer.setMediaItem(MediaItem.fromUri(MediaProbe.uri(active.uri)), sourceMs)
            audioPlayer.playbackParameters = PlaybackParameters(active.speed)
            audioPlayer.prepare()
            audioClipId = active.id
            audioSpeed = active.speed
        } else {
            if (active.speed != audioSpeed) {
                audioPlayer.playbackParameters = PlaybackParameters(active.speed)
                audioSpeed = active.speed
            }
            if (abs(audioPlayer.currentPosition - sourceMs) > 200) audioPlayer.seekTo(sourceMs)
        }
        audioPlayer.volume = if (active.muted) 0f else active.volume.coerceIn(0f, 2f)
        audioPlayer.playWhenReady = state.playing
    }

    private fun fxKey(c: Clip): String =
        "${c.lut}|${c.brightness}|${c.contrast}|${c.saturation}|${c.cropT}|${c.cropB}|${c.cropL}|${c.cropR}|${c.scale}|${c.rotation}|${c.flipH}|${c.flipV}"

    fun release() {
        stopTicker()
        videoPlayer.release()
        audioPlayer.release()
    }
}
