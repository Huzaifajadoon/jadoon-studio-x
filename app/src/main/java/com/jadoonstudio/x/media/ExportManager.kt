package com.jadoonstudio.x.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.MimeTypes
import androidx.media3.common.Effect
import androidx.media3.common.OverlaySettings
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.common.util.Size
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.jadoonstudio.x.core.Catalogs
import com.jadoonstudio.x.core.Clip
import com.jadoonstudio.x.core.ClipKind
import com.jadoonstudio.x.core.Project
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Real hardware MP4 export via Media3 Transformer (v2).
 *  - Video sequence: trimmed clips in order; gaps & video-less projects filled with
 *    solid project background color (`project.bgHex`).
 *  - Multi-track audio: one sequence per visible audio track; native silence gaps;
 *    automatically renders on-device `SfxSynth` WAV files for SFX presets; applies
 *    `ClipAudioProcessor` (volume, mute, fadeIn, fadeOut, pan, 3-band EQ, presets, isolateMode).
 *  - Overlays + full Phase 2 GPU color cube + transitionIn/Out envelopes + resize.
 *
 * Phase 7 parity upgrades:
 *  - Custom GLSL ES 2.0 VideoFxShader renders blur, sharpen, vignette, grain,
 *    chroma key, and blend grading curves directly in hardware export.
 *  - Target FPS (24 / 30 / 60) applied via FrameDropEffect when requested.
 *  - Batch 3A: per-clip speed exported via Effects.createExperimentalSpeedChangingEffect (Media3 1.6.1); tiltX/tiltY uses 2D skew/foreshorten.
 */
@OptIn(UnstableApi::class)
class ExportManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onNote: (String) -> Unit
) {
    sealed class State {
        data object Idle : State()
        data class Running(val progress: Float) : State()
        data class Done(val uri: String, val path: String) : State()
        data class Error(val message: String) : State()
        data object Cancelled : State()
    }

    val state = MutableStateFlow<State>(State.Idle)
    private var transformer: Transformer? = null
    private var progressJob: Job? = null
    private var outFile: File? = null

        fun exportVideo(
        project: Project,
        height: Int,
        fps: Int,
        customName: String = "",
        bitrateMbps: Int = 0,
        rangeStartMs: Long = 0L,
        rangeEndMs: Long = 0L
    ) {
        if (state.value is State.Running) { onNote("Export already running"); return }
        if (project.clips.isEmpty()) { state.value = State.Error("Project is empty — import media first"); return }
        val rStart = rangeStartMs.coerceAtLeast(0L)
        val rEnd = if (rangeEndMs > rStart) rangeEndMs else 0L
        val effectiveProject = if (rStart == 0L && rEnd == 0L) project else {
            val trimmed = project.clips.mapNotNull { c ->
                val cs = c.startMs
                val ce = c.endMs
                val ws = maxOf(cs, rStart)
                val we = if (rEnd > 0L) minOf(ce, rEnd) else ce
                if (we <= ws) null else {
                    val cutStart = ws - cs
                    c.copy(
                        startMs = ws - rStart,
                        durationMs = we - ws,
                        sourceOffsetMs = c.sourceOffsetMs + (cutStart * c.speed).toLong()
                    )
                }
            }
            if (trimmed.isEmpty()) {
                state.value = State.Error("Selected range has no clips")
                return
            }
            project.copy(clips = trimmed)
        }
        scope.launch(Dispatchers.Main.immediate) {
            state.value = State.Running(0f)
            try {
                if (effectiveProject.clips.any { kotlin.math.abs(it.tiltX) > 0.5f || kotlin.math.abs(it.tiltY) > 0.5f }) {
                    onNote("Note: tiltX/tiltY exports as a 2D skew/foreshorten matrix approximation")
                }
                val composition = withContext(Dispatchers.IO) { buildComposition(effectiveProject, height, fps) }
                val file = File(context.cacheDir, "export_${System.currentTimeMillis()}.mp4")
                outFile = file
                val tb = Transformer.Builder(context)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                if (bitrateMbps > 0) {
                    tb.setEncoderFactory(
                        DefaultEncoderFactory.Builder(context)
                            .setRequestedVideoEncoderSettings(
                                VideoEncoderSettings.Builder()
                                    .setBitrate(bitrateMbps * 1_000_000)
                                    .build()
                            )
                            .build()
                    )
                }
                val t = tb
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            scope.launch {
                                progressJob?.cancel()
                                try {
                                    val base = customName.ifBlank { project.name }
                                    val safeName = base.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifBlank { "export" }
                                    val saved = withContext(Dispatchers.IO) {
                                        MediaSaver.saveVideo(context, file, "JadoonX_$safeName.mp4")
                                    }

                                    state.value = State.Done(saved.uri.toString(), saved.displayPath)
                                    onNote("Exported ✓ ${saved.displayPath}")
                                } finally {
                                    file.delete()
                                    if (outFile == file) outFile = null
                                }
                            }
                        }

                        override fun onError(composition: Composition, exportResult: ExportResult, e: ExportException) {
                            progressJob?.cancel()
                            file.delete()
                            if (outFile == file) outFile = null
                            state.value = State.Error(e.message ?: "export failed (${e.errorCode})")
                            onNote("Export failed: ${e.message?.take(160)}")
                        }
                    })
                    .build()
                transformer = t
                t.start(composition, file.absolutePath)
                progressJob = launch {
                    val holder = ProgressHolder()
                    while (isActive) {
                        val s = t.getProgress(holder)
                        if (s == Transformer.PROGRESS_STATE_AVAILABLE) {
                            state.value = State.Running(holder.progress / 100f)
                        }
                        delay(400)
                    }
                }
            } catch (e: Exception) {
                state.value = State.Error(e.message ?: "export could not start")
                onNote("Export failed: ${e.message?.take(160)}")
            }
        }
    }

    fun cancel() {
        transformer?.cancel()
        progressJob?.cancel()
        outFile?.delete()
        outFile = null
        transformer = null
        state.value = State.Cancelled
        onNote("Export cancelled")
    }

    /** Partitions clips into non-overlapping lanes, respecting track order when provided. */
    private fun partitionLanes(clips: List<Clip>, trackOrder: Map<String, Int> = emptyMap()): List<List<Clip>> {
        val sorted = if (trackOrder.isEmpty()) {
            clips.sortedWith(compareBy({ it.startMs }, { it.endMs }))
        } else {
            clips.sortedWith(compareBy({ trackOrder[it.trackId] ?: 0 }, { it.startMs }, { it.endMs }))
        }
        val lanes = mutableListOf<MutableList<Clip>>()
        val laneEnds = mutableListOf<Long>()
        for (clip in sorted) {
            val idx = laneEnds.indexOfFirst { it <= clip.startMs }
            if (idx >= 0) {
                lanes[idx].add(clip)
                laneEnds[idx] = clip.endMs
            } else {
                lanes.add(mutableListOf(clip))
                laneEnds.add(clip.endMs)
            }
        }
        return lanes
    }

    private fun even(v: Int): Int = (v.coerceAtLeast(2)).let { if (it % 2 == 0) it else it + 1 }

    private fun buildComposition(project: Project, height: Int, fps: Int): Composition {
        val visible = project.tracks.filter { it.visible }.map { it.id }.toSet()
        val vids = project.videoSequence().filter { it.trackId in visible }
        val ratioW = project.ratioW.coerceAtLeast(1)
        val ratioH = project.ratioH.coerceAtLeast(1)
        val baseDim = even(height.coerceIn(240, 2160))
        val outW = if (ratioH > ratioW) baseDim else even((baseDim.toFloat() * ratioW / ratioH).toInt())
        val outH = if (ratioH > ratioW) even((baseDim.toFloat() * ratioH / ratioW).toInt()) else baseDim
        val bgHex = project.bgHex.ifBlank { "#090412" }

        val trackOrder = project.tracks.withIndex().associate { (i, t) -> t.id to i }
        val videoLanes = if (vids.isEmpty()) emptyList() else partitionLanes(vids, trackOrder)
        val sequences = mutableListOf<EditedMediaItemSequence>()
        if (videoLanes.isEmpty()) {
            val dur = if (project.durationMs > 0) project.durationMs else 4000L
            val videoSeq = EditedMediaItemSequence.Builder()
            videoSeq.addItem(imageItem(SolidBase.file(context, outW, outH, bgHex), dur))
            sequences.add(videoSeq.build())
        } else {
            // Register PiP overlay lanes first (drawn on top), base lane last (drawn underneath)
            videoLanes.asReversed().forEachIndexed { revIdx, laneClips ->
                val isBase = revIdx == videoLanes.lastIndex
                val videoSeq = EditedMediaItemSequence.Builder()
                var cursor = 0L
                for (v in laneClips) {
                    if (v.startMs > cursor) {
                        if (isBase) {
                            videoSeq.addItem(imageItem(SolidBase.file(context, outW, outH, bgHex), v.startMs - cursor))
                        } else {
                            videoSeq.addGap((v.startMs - cursor) * 1000L)
                        }
                    }
                    videoSeq.addItem(videoItem(v))
                    cursor = v.endMs
                }
                sequences.add(videoSeq.build())
            }
        }

        project.tracks.filter { it.isAudio && it.visible }.forEach { track ->
            val clips = project.clipsOn(track.id)
                .filter { it.kind == ClipKind.AUDIO && (!it.uri.isNullOrBlank() || it.sfxPreset.isNotBlank()) }
            if (clips.isEmpty()) return@forEach
            partitionLanes(clips).forEach { laneClips ->
                val seq = EditedMediaItemSequence.Builder()
                var cursor = 0L
                for (c in laneClips) {
                    val resolved = resolveAudioUri(c) ?: continue
                    if (c.startMs > cursor) seq.addGap((c.startMs - cursor) * 1000L)
                    seq.addItem(audioItem(c, resolved))
                    cursor = c.endMs
                }
                sequences.add(seq.build())
            }
        }

        val overlays = EffectsFactory.overlayEffects(context, project, outW, outH)
        val compEffects = mutableListOf<Effect>()
        compEffects.addAll(overlays)
                        if (fps in Catalogs.FPS_LIST) {
            compEffects.add(FrameDropEffect.createDefaultFrameDropEffect(fps.toFloat()))
        }
        compEffects.add(Presentation.createForWidthAndHeight(outW, outH, Presentation.LAYOUT_SCALE_TO_FIT))
        val pipLanes = if (videoLanes.size > 1) videoLanes.drop(1).asReversed() else emptyList()
        val cb = Composition.Builder(sequences)
            .setEffects(Effects(emptyList(), compEffects))
        if (pipLanes.isNotEmpty()) {
            cb.setVideoCompositorSettings(object : VideoCompositorSettings {
                override fun getOutputSize(inputSizes: List<Size>): Size = Size(outW, outH)
                override fun getOverlaySettings(inputId: Int, presentationTimeUs: Long): OverlaySettings {
                    val lane = pipLanes.getOrNull(inputId) ?: return StaticOverlaySettings.Builder().build()
                    val ms = presentationTimeUs / 1000L
                    val active = lane.firstOrNull { ms >= it.startMs && ms < it.endMs }
                        ?: return StaticOverlaySettings.Builder().setAlphaScale(0f).build()
                    val xf = com.jadoonstudio.x.core.interpolate(active, ((ms - active.startMs).coerceAtLeast(0L)) / 1000f)
                    val sc = xf.scale.coerceIn(0.05f, 4f)
                    return StaticOverlaySettings.Builder()
                        .setAlphaScale(xf.opacity.coerceIn(0f, 1f))
                        .setScale(sc, sc)
                        .setOverlayFrameAnchor(0f, 0f)
                        .setBackgroundFrameAnchor((xf.x * 2f).coerceIn(-1f, 1f), (-xf.y * 2f).coerceIn(-1f, 1f))
                        .setRotationDegrees(-xf.rotation)
                        .build()
                }
            })
        }
        return cb.build()
    }

    private fun resolveAudioUri(c: Clip): Uri? {
        if (!c.uri.isNullOrBlank()) return MediaProbe.uri(c.uri)
        if (c.sfxPreset.isNotBlank()) {
            return runCatching { Uri.fromFile(SfxSynth.render(context, c.sfxPreset)) }.getOrNull()
        }
        return null
    }

    private fun constSpeedProvider(speed: Float): SpeedProvider {
        val safe = speed.coerceIn(0.1f, 8f)
        return object : SpeedProvider {
            override fun getSpeed(timeUs: Long): Float = safe
            override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
        }
    }

    private fun clipWindow(c: Clip, uri: Uri): MediaItem {
        val safeSpeed = c.speed.coerceIn(0.1f, 8f)
        val srcSpanMs = (c.durationMs * safeSpeed).toLong().coerceAtLeast(1L)
        return MediaItem.Builder()
            .setUri(uri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(c.sourceOffsetMs)
                    .setEndPositionMs(c.sourceOffsetMs + srcSpanMs)
                    .build()
            )
            .build()
    }

    private fun videoItem(c: Clip): EditedMediaItem {
        val audioProcessors = mutableListOf<androidx.media3.common.audio.AudioProcessor>()
        val videoEffects = mutableListOf<Effect>()
        if (kotlin.math.abs(c.speed - 1f) > 0.01f) {
            val speedFx = Effects.createExperimentalSpeedChangingEffect(constSpeedProvider(c.speed))
            audioProcessors.add(speedFx.first)
            videoEffects.add(speedFx.second)
        }
        val dsp = ClipAudioProcessor.fromClip(c)
        if (!dsp.isNoOp()) audioProcessors.add(dsp)
        videoEffects.addAll(EffectsFactory.clipVideoEffects(c))
        return EditedMediaItem.Builder(clipWindow(c, MediaProbe.uri(c.uri!!)))
            .setEffects(Effects(audioProcessors, videoEffects))
            .setRemoveAudio(c.muted || !MediaProbe.hasAudio(context, c.uri!!))
            .build()
    }

    private fun audioItem(c: Clip, uri: Uri): EditedMediaItem {
        val audioProcessors = mutableListOf<androidx.media3.common.audio.AudioProcessor>()
        if (kotlin.math.abs(c.speed - 1f) > 0.01f) {
            val speedFx = Effects.createExperimentalSpeedChangingEffect(constSpeedProvider(c.speed))
            audioProcessors.add(speedFx.first)
        }
        val dsp = ClipAudioProcessor.fromClip(c)
        if (!dsp.isNoOp()) audioProcessors.add(dsp)
        return EditedMediaItem.Builder(clipWindow(c, uri))
            .setEffects(Effects(audioProcessors, emptyList()))
            .setRemoveAudio(c.muted)
            .setRemoveVideo(true)
            .build()
    }

    private fun imageItem(file: File, durationMs: Long): EditedMediaItem =
        EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(file)))
            .setDurationUs(durationMs * 1000L)
            .setRemoveAudio(true)
            .build()
}

/** Solid color PNG base for gaps and video-less projects (cached per size + hex). */
private object SolidBase {
    fun file(context: Context, w: Int, h: Int, hex: String): File {
        val safeHex = hex.trim().ifBlank { "#090412" }
        val key = safeHex.replace("#", "")
        val dir = File(context.cacheDir, "base").apply { mkdirs() }
        val f = File(dir, "bg_${w}x${h}_$key.png")
        if (!f.exists()) {
            val color = runCatching { Color.parseColor(safeHex) }.getOrDefault(Color.parseColor("#090412"))
            val bmp = Bitmap.createBitmap(w.coerceAtLeast(2), h.coerceAtLeast(2), Bitmap.Config.ARGB_8888)
            Canvas(bmp).drawColor(color)
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
        }
        return f
    }
}
