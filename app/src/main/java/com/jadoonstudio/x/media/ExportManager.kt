package com.jadoonstudio.x.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Effect
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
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
 *  - Honest remaining limit: per-clip speed remapping is preview-only in Media3 1.5.1.
 */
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

    fun exportVideo(project: Project, height: Int, fps: Int) {
        if (state.value is State.Running) { onNote("Export already running"); return }
        if (project.clips.isEmpty()) { state.value = State.Error("Project is empty — import media first"); return }
        scope.launch(Dispatchers.Main.immediate) {
            state.value = State.Running(0f)
            try {
                if (project.clips.any { it.speed != 1f }) {
                    onNote("Note: clip speed is preview-only in Media3 1.5.1 — exporting at original speed")
                }
                val composition = withContext(Dispatchers.IO) { buildComposition(project, height, fps) }
                val file = File(context.cacheDir, "export_${System.currentTimeMillis()}.mp4")
                outFile = file
                val t = Transformer.Builder(context)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            scope.launch {
                                progressJob?.cancel()
                                try {
                                    val safeName = project.name.replace(Regex("[^A-Za-z0-9 _-]"), "").ifBlank { "export" }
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

    /** Partitions clips into non-overlapping lanes so overlapping clips never desync the timeline. */
    private fun partitionLanes(clips: List<Clip>): List<List<Clip>> {
        val sorted = clips.sortedWith(compareBy({ it.startMs }, { it.endMs }))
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
        val outH = even(height.coerceIn(240, 2160))
        val outW = even((outH.toFloat() * ratioW / ratioH).toInt())
        val bgHex = project.bgHex.ifBlank { "#090412" }

        val sequences = mutableListOf<EditedMediaItemSequence>()
        if (vids.isEmpty()) {
            val dur = if (project.durationMs > 0) project.durationMs else 4000L
            val videoSeq = EditedMediaItemSequence.Builder()
            videoSeq.addItem(imageItem(SolidBase.file(context, outW, outH, bgHex), dur))
            sequences.add(videoSeq.build())
        } else {
            val videoLanes = partitionLanes(vids)
            videoLanes.forEachIndexed { laneIdx, laneClips ->
                val videoSeq = EditedMediaItemSequence.Builder()
                var cursor = 0L
                for (v in laneClips) {
                    if (v.startMs > cursor) {
                        if (laneIdx == 0) {
                            videoSeq.addItem(imageItem(SolidBase.file(context, outW, outH, bgHex), v.startMs - cursor))
                        } else {
                            videoSeq.addGap((v.startMs - cursor) * 1000L)
                        }
                    }
                    val item = if (laneIdx == 0) videoItem(v) else {
                        // Secondary lane carries only non-desyncing audio; video stays single-composited in lane 0
                        val resolved = v.uri?.let { MediaProbe.uri(it) } ?: continue
                        audioItem(v, resolved)
                    }
                    videoSeq.addItem(item)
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
                if (fps in listOf(24, 25, 30, 48, 50, 60)) {
            compEffects.add(FrameDropEffect.createDefaultFrameDropEffect(fps.toFloat()))
        }
        compEffects.add(Presentation.createForWidthAndHeight(outW, outH, Presentation.LAYOUT_SCALE_TO_FIT))
        return Composition.Builder(sequences)
            .setEffects(Effects(emptyList(), compEffects))
            .build()
    }

    private fun resolveAudioUri(c: Clip): Uri? {
        if (!c.uri.isNullOrBlank()) return MediaProbe.uri(c.uri)
        if (c.sfxPreset.isNotBlank()) {
            return runCatching { Uri.fromFile(SfxSynth.render(context, c.sfxPreset)) }.getOrNull()
        }
        return null
    }

    private fun clipWindow(c: Clip, uri: Uri): MediaItem =
        MediaItem.Builder()
            .setUri(uri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(c.sourceOffsetMs)
                    .setEndPositionMs(c.sourceOffsetMs + c.durationMs)
                    .build()
            )
            .build()

    private fun videoItem(c: Clip): EditedMediaItem {
        val audioProcessors = mutableListOf<androidx.media3.common.audio.AudioProcessor>()
        val dsp = ClipAudioProcessor.fromClip(c)
        if (!dsp.isNoOp()) audioProcessors.add(dsp)
        return EditedMediaItem.Builder(clipWindow(c, MediaProbe.uri(c.uri!!)))
            .setEffects(Effects(audioProcessors, EffectsFactory.clipVideoEffects(c)))
            .setRemoveAudio(c.muted || !MediaProbe.hasAudio(context, c.uri!!))
            .build()
    }

    private fun audioItem(c: Clip, uri: Uri): EditedMediaItem {
        val audioProcessors = mutableListOf<androidx.media3.common.audio.AudioProcessor>()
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
