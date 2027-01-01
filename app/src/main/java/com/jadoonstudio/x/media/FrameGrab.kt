package com.jadoonstudio.x.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import com.jadoonstudio.x.core.ClipKind
import com.jadoonstudio.x.core.Project
import com.jadoonstudio.x.core.interpolate
import kotlin.math.roundToInt

/**
 * Current-frame PNG export: real decoded frame + the same procedural grade
 * + Canvas-composited overlays. Uses the nearest sync frame (fast, honest).
 */
object FrameGrab {

    fun grab(context: Context, project: Project, ms: Long, targetHeight: Int = 1080): Bitmap {
        val active = project.videoSequence().firstOrNull { ms >= it.startMs && ms < it.endMs }
        val srcSize = active?.uri?.let { MediaProbe.videoSize(context, it) }
        val w: Int
        val h: Int
        if (srcSize != null) {
            val scale = targetHeight.toFloat() / srcSize.second
            w = (srcSize.first * scale).roundToInt().coerceAtLeast(2)
            h = targetHeight
        } else {
            h = targetHeight
            w = (h * project.ratioW.toFloat() / project.ratioH).roundToInt().coerceAtLeast(2)
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.BLACK)

        if (active?.uri != null) {
            val frame = decodeFrame(context, active.uri, active.sourceOffsetMs + ((ms - active.startMs) * active.speed).toLong())
            if (frame != null) {
                                val graded = LutBitmap.applyToBitmap(frame, active.lut, active.brightness, active.contrast, active.saturation, active.hue, active.temperature, active.tint, active.fxPreset)
                drawVideo(canvas, graded, active, w, h)
                if (graded != frame) frame.recycle()
                graded.recycle()
            }
        }

        val order = project.tracks.withIndex().associate { (i, t) -> t.id to i }
        project.clips
            .filter {
                it.kind in setOf(ClipKind.TEXT, ClipKind.SHAPE, ClipKind.IMAGE) &&
                    ms >= it.startMs && ms < it.endMs && project.track(it.trackId)?.visible != false
            }
            .sortedWith(compareBy({ order[it.trackId] ?: 0 }, { it.startMs }))
            .forEach { clip ->
                val bmp = OverlayBitmaps.render(context, clip, w, h) ?: return@forEach
                val xf = interpolate(clip, (ms - clip.startMs) / 1000f)
                canvas.save()
                canvas.translate(w / 2f + xf.x * w, h / 2f + xf.y * h)
                canvas.rotate(xf.rotation)
                canvas.scale(xf.scale, xf.scale)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                paint.alpha = (xf.opacity.coerceIn(0f, 1f) * 255).roundToInt()
                canvas.drawBitmap(bmp, -bmp.width / 2f, -bmp.height / 2f, paint)
                canvas.restore()
            }
        return out
    }

    private fun decodeFrame(context: Context, uri: String, sourceMs: Long): Bitmap? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, MediaProbe.uri(uri))
            r.getFrameAtTime(sourceMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } catch (e: Exception) {
            null
        } finally {
            runCatching { r.release() }
        }
    }

    private fun drawVideo(canvas: Canvas, frame: Bitmap, clip: com.jadoonstudio.x.core.Clip, w: Int, h: Int) {
        // Cover-fit the frame into the stage, then crop + transform.
        val scale = maxOf(w.toFloat() / frame.width, h.toFloat() / frame.height)
        val fw = frame.width * scale
        val fh = frame.height * scale
        val sx = (clip.cropL / 100f * fw)
        val sy = (clip.cropT / 100f * fh)
        val sw = fw * (1f - (clip.cropL + clip.cropR) / 100f)
        val sh = fh * (1f - (clip.cropT + clip.cropB) / 100f)
        canvas.save()
        canvas.translate(w / 2f + clip.offsetX * w, h / 2f + clip.offsetY * h)
        canvas.rotate(clip.rotation)
        canvas.scale(clip.scale * (if (clip.flipH) -1f else 1f), clip.scale * (if (clip.flipV) -1f else 1f))
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        paint.alpha = (clip.opacity.coerceIn(0f, 1f) * 255).roundToInt()
        val src = android.graphics.Rect(
            (sx / scale).roundToInt().coerceIn(0, frame.width - 1),
            (sy / scale).roundToInt().coerceIn(0, frame.height - 1),
            ((sx + sw) / scale).roundToInt().coerceIn(1, frame.width),
            ((sy + sh) / scale).roundToInt().coerceIn(1, frame.height)
        )
        val dst = android.graphics.RectF(-sw / 2f, -sh / 2f, sw / 2f, sh / 2f)
        canvas.drawBitmap(frame, src, dst, paint)
        canvas.restore()
    }
}
