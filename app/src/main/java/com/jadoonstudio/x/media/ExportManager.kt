package com.jadoonstudio.x.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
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
 * Real hardware MP4 export via Media3 Transformer.
 *  - video sequence: trimmed clips in order; gaps filled with solid PNG items
 *    (Media3 gaps are audio-only, so black image items are the honest filler)
 *  - one audio sequence per sound track; native silence gaps; all mixed
 *  - overlays + resize as composition effects (same bitmaps as frame export)
 *
 * Honest v1 limits (surfaced to the user, documented in README):
 *  - per-clip speed is preview-only; export keeps timeline durations at 1x
 *  - frame rate follows the source/encoder default (no Transformer API)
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
                    onNote("Note: clip speed is preview-only in v1 export — exporting at original speed")
                }
                val composition = withContext(Dispatchers.IO) { buildComposition(project, height) }
                val file = File(context.cacheDir, "export_${System.currentTimeMillis()}.mp4")
                outFile = file
                val t = Transformer.Builder(context)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            scope.launch {
                                progressJob?.cancel()
                                val saved = withContext(Dispatchers.IO) {
                                    MediaSaver.saveVideo(context, file, "JadoonX_${project.name.replace(Regex("[^A-Za-z0-9 _-]"), "").ifBlank { "export" }}.mp4")
                                }
                                state.value = State.Done(saved.uri.toString(), saved.displayPath)
                                onNote("Exported ✓ ${saved.displayPath}")
                            }
                        }

                        override fun onError(composition: Composition, exportResult: ExportResult, e: ExportException) {
                            progressJob?.cancel()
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
        transformer = null
        state.value = State.Cancelled
        onNote("Export cancelled")
    }

    private fun buildComposition(project: Project, height: Int): Composition {
        val visible = project.tracks.filter { it.visible }.map { it.id }.toSet()
        val vids = project.videoSequence().filter { it.trackId in visible }
        val firstSize = vids.firstOrNull()?.uri?.let { MediaProbe.videoSize(context, it) }
        val srcW = firstSize?.first ?: 1280
        val srcH = firstSize?.second ?: (1280f * project.ratioH / project.ratioW).toInt().coerceAtLeast(2)

        val videoSeq = EditedMediaItemSequence.Builder()
        if (vids.isEmpty()) {
            val dur = if (project.durationMs > 0) project.durationMs else 4000L
            videoSeq.addItem(imageItem(SolidBase.file(context, srcW, srcH), dur))
        } else {
            var cursor = 0L
            for (v in vids) {
                if (v.startMs > cursor) videoSeq.addItem(imageItem(SolidBase.file(context, srcW, srcH), v.startMs - cursor))
                videoSeq.addItem(videoItem(v))
                cursor = v.endMs
            }
        }

        val sequences = mutableListOf(videoSeq.build())
        project.tracks.filter { it.isAudio && it.visible }.forEach { track ->
            val clips = project.clipsOn(track.id).filter { it.kind == ClipKind.AUDIO && it.uri != null }
            if (clips.isEmpty()) return@forEach
            val seq = EditedMediaItemSequence.Builder()
            var cursor = 0L
            for (c in clips) {
                if (c.startMs > cursor) seq.addGap((c.startMs - cursor) * 1000L)
                seq.addItem(audioItem(c))
                cursor = c.endMs
            }
            sequences.add(seq.build())
        }

        val overlays = EffectsFactory.overlayEffects(context, project, srcW, srcH)
        return Composition.Builder(sequences)
            .setEffects(Effects(emptyList(), overlays + Presentation.createForHeight(height.coerceIn(240, 2160))))
            .build()
    }

    private fun clipWindow(c: Clip): MediaItem =
        MediaItem.Builder()
            .setUri(MediaProbe.uri(c.uri!!))
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(c.sourceOffsetMs)
                    .setEndPositionMs(c.sourceOffsetMs + c.durationMs)
                    .build()
            )
            .build()

    private fun videoItem(c: Clip): EditedMediaItem {
        val audio = mutableListOf<androidx.media3.common.audio.AudioProcessor>()
        val gain = if (c.muted) 0f else c.volume
        if (gain != 1f) audio.add(VolumeAudioProcessor(gain))
        return EditedMediaItem.Builder(clipWindow(c))
            .setEffects(Effects(audio, EffectsFactory.clipVideoEffects(c)))
            .setRemoveAudio(c.muted || !MediaProbe.hasAudio(context, c.uri!!))
            .build()
    }

    private fun audioItem(c: Clip): EditedMediaItem {
        val audio = mutableListOf<androidx.media3.common.audio.AudioProcessor>()
        val gain = if (c.muted) 0f else c.volume
        if (gain != 1f) audio.add(VolumeAudioProcessor(gain))
        return EditedMediaItem.Builder(clipWindow(c))
            .setEffects(Effects(audio, emptyList()))
            .setRemoveAudio(c.muted)
            .setRemoveVideo(true)
            .build()
    }

    private fun imageItem(file: File, durationMs: Long): EditedMediaItem =
        EditedMediaItem.Builder(MediaItem.fromUri(android.net.Uri.fromFile(file)))
            .setDurationUs(durationMs * 1000L)
            .setRemoveAudio(true)
            .build()
}

/** Solid black PNG base for gaps and video-less projects (cached per size). */
private object SolidBase {
    fun file(context: Context, w: Int, h: Int): File {
        val dir = File(context.cacheDir, "base").apply { mkdirs() }
        val f = File(dir, "black_${w}x$h.png")
        if (!f.exists()) {
            val bmp = Bitmap.createBitmap(w.coerceAtLeast(2), h.coerceAtLeast(2), Bitmap.Config.ARGB_8888)
            Canvas(bmp).drawColor(Color.BLACK)
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
        }
        return f
    }
}
