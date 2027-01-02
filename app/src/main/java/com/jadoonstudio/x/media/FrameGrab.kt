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
        val active = project.videoSequence().firstOrNull { ms >= it.startMs && ms < it.endMs && project.track(it.trackId)?.visible != false }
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
                val fx = applySpatialFx(graded, active)
                drawVideo(canvas, fx, active, w, h)
                if (fx != graded) graded.recycle()
                if (graded != frame) frame.recycle()
                fx.recycle()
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
                canvas.scale(xf.scale * (if (clip.flipH) -1f else 1f), xf.scale * (if (clip.flipV) -1f else 1f))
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

    private fun applySpatialFx(src: Bitmap, clip: com.jadoonstudio.x.core.Clip): Bitmap {
        val hasBlur = clip.blur > 0.05f
        val hasSharpen = clip.sharpen > 0.5f
        val hasVignette = clip.vignette > 0.5f
        val hasGrain = clip.grain > 0.5f
        val hasChroma = clip.chromaEnabled
        val mode = clip.blendMode.lowercase().trim()
        val hasBlend = mode.isNotBlank() && mode != "normal" && mode != "none" && mode != "source-over"
        if (!hasBlur && !hasSharpen && !hasVignette && !hasGrain && !hasChroma && !hasBlend) return src

        var work = if (src.config == Bitmap.Config.ARGB_8888 && src.isMutable) src else src.copy(Bitmap.Config.ARGB_8888, true)
        val w = work.width
        val h = work.height

        if (hasBlur) {
            val div = (1f + (clip.blur / 20f) * 14f).coerceIn(1.5f, 16f)
            val bw = (w / div).roundToInt().coerceAtLeast(2)
            val bh = (h / div).roundToInt().coerceAtLeast(2)
            val small = Bitmap.createScaledBitmap(work, bw, bh, true)
            val blurred = Bitmap.createScaledBitmap(small, w, h, true)
            small.recycle()
            if (work != src) work.recycle()
            work = blurred
        }

        if (hasSharpen) {
            val amount = (clip.sharpen / 100f).coerceIn(0f, 1f) * 1.4f
            val base = IntArray(w * h)
            work.getPixels(base, 0, w, 0, 0, w, h)
            val outPx = base.copyOf()
            for (y in 1 until h - 1) {
                val row = y * w
                for (x in 1 until w - 1) {
                    val i = row + x
                    val c = base[i]
                    val n = base[i - w]
                    val s = base[i + w]
                    val l = base[i - 1]
                    val r = base[i + 1]
                    val avgR = (Color.red(n) + Color.red(s) + Color.red(l) + Color.red(r)) * 0.25f
                    val avgG = (Color.green(n) + Color.green(s) + Color.green(l) + Color.green(r)) * 0.25f
                    val avgB = (Color.blue(n) + Color.blue(s) + Color.blue(l) + Color.blue(r)) * 0.25f
                    val nr = (Color.red(c) + (Color.red(c) - avgR) * amount).roundToInt().coerceIn(0, 255)
                    val ng = (Color.green(c) + (Color.green(c) - avgG) * amount).roundToInt().coerceIn(0, 255)
                    val nb = (Color.blue(c) + (Color.blue(c) - avgB) * amount).roundToInt().coerceIn(0, 255)
                    outPx[i] = Color.argb(Color.alpha(c), nr, ng, nb)
                }
            }
            val sharpened = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            sharpened.setPixels(outPx, 0, w, 0, 0, w, h)
            if (work != src) work.recycle()
            work = sharpened
        }

        if (hasChroma || hasBlend || hasVignette || hasGrain) {
            val px = IntArray(w * h)
            work.getPixels(px, 0, w, 0, 0, w, h)
            val keyColor = if (hasChroma) runCatching { Color.parseColor(clip.chromaHex.ifBlank { "#00FF00" }) }.getOrDefault(Color.GREEN) else 0
            val kr = Color.red(keyColor) / 255f
            val kg = Color.green(keyColor) / 255f
            val kb = Color.blue(keyColor) / 255f
            val thr = (clip.chromaTolerance.coerceIn(1f, 100f) / 100f) * 0.8f
            val feather = (clip.chromaFeather.coerceIn(0f, 50f) / 100f).coerceAtLeast(0.01f)
            val vig = (clip.vignette / 100f).coerceIn(0f, 1f)
            val grn = (clip.grain / 100f).coerceIn(0f, 1f) * 28f
            val invW = 1f / w.coerceAtLeast(1)
            val invH = 1f / h.coerceAtLeast(1)
            for (y in 0 until h) {
                val dy = (y * invH - 0.5f) * 2f
                val row = y * w
                for (x in 0 until w) {
                    val i = row + x
                    val c = px[i]
                    var a = Color.alpha(c)
                    var r = Color.red(c) / 255f
                    var g = Color.green(c) / 255f
                    var b = Color.blue(c) / 255f

                    if (hasChroma) {
                        val dr = r - kr
                        val dg = g - kg
                        val db = b - kb
                        val dist = kotlin.math.sqrt(dr * dr + dg * dg + db * db)
                        if (dist < thr + feather) {
                            val k = ((dist - thr) / feather).coerceIn(0f, 1f)
                            a = (k * a).roundToInt().coerceIn(0, 255)
                        }
                    }

                    if (hasBlend) {
                        r = applyBlendCurve(r, mode)
                        g = applyBlendCurve(g, mode)
                        b = applyBlendCurve(b, mode)
                    }

                    if (hasVignette) {
                        val dx = (x * invW - 0.5f) * 2f
                        val dist2 = dx * dx + dy * dy
                        val shade = (1f - vig * (dist2 * 0.45f)).coerceIn(0.18f, 1f)
                        r *= shade; g *= shade; b *= shade
                    }

                    if (hasGrain) {
                        val hVal = ((i * 1103515245 + 12345) ushr 16) and 0xFF
                        val noise = (hVal / 255f - 0.5f) * (grn / 255f)
                        r += noise; g += noise; b += noise
                    }

                    px[i] = Color.argb(
                        a,
                        (r * 255f).roundToInt().coerceIn(0, 255),
                        (g * 255f).roundToInt().coerceIn(0, 255),
                        (b * 255f).roundToInt().coerceIn(0, 255)
                    )
                }
            }
            val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            result.setPixels(px, 0, w, 0, 0, w, h)
            if (work != src) work.recycle()
            work = result
        }
        return work
    }

    private fun applyBlendCurve(v: Float, mode: String): Float = when (mode) {
        "multiply" -> (v * v).coerceIn(0f, 1f)
        "screen" -> (1f - (1f - v) * (1f - v)).coerceIn(0f, 1f)
        "overlay" -> if (v < 0.5f) (2f * v * v) else (1f - 2f * (1f - v) * (1f - v))
        "soft-light", "soft light" -> (1f - 2f * v) * v * v + 2f * v * v
        "hard-light", "hard light" -> if (v < 0.5f) (2f * v * v) else (1f - 2f * (1f - v) * (1f - v))
        "darken" -> (v * 0.9f).coerceIn(0f, 1f)
        "lighten" -> (v + (1f - v) * 0.12f).coerceIn(0f, 1f)
        else -> v
    }.coerceIn(0f, 1f)
}
