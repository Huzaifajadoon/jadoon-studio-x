package com.jadoonstudio.x.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.LruCache
import com.jadoonstudio.x.core.Clip
import com.jadoonstudio.x.core.ClipKind
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Renders TEXT / SHAPE / IMAGE clips into bitmaps for export overlays and
 * frame capture. Design rule: fontSizeSp is "design pixels at 720p", so a
 * 26sp title looks proportionally identical on any export resolution.
 */
object OverlayBitmaps {

    const val DESIGN_HEIGHT = 720f

    private val cache = LruCache<String, Bitmap>(16)

    fun parseColor(hex: String, fallback: Int): Int =
        if (hex.isBlank()) fallback else runCatching { Color.parseColor(hex) }.getOrDefault(fallback)

    fun transparent(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

    fun render(context: Context, clip: Clip, videoW: Int, videoH: Int): Bitmap? = when (clip.kind) {
        ClipKind.TEXT -> text(clip, videoH)
        ClipKind.SHAPE -> shape(clip, videoW, videoH)
        ClipKind.IMAGE -> image(context, clip, videoW, videoH)
        else -> null
    }

    fun text(clip: Clip, videoH: Int): Bitmap {
        val fontPx = clip.fontSizeSp * videoH / DESIGN_HEIGHT
        val key = "t|${clip.text}|${clip.textColorHex}|${clip.bgColorHex}|$fontPx|${clip.bold}|$videoH"
        cache.get(key)?.let { return it }
        val lines = clip.text.ifBlank { " " }.split("\n")
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = fontPx
            color = parseColor(clip.textColorHex, Color.WHITE)
            typeface = if (clip.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        val fm = paint.fontMetrics
        val lineH = fm.descent - fm.ascent + fm.leading
        val pad = fontPx * 0.35f
        val textW = lines.maxOf { paint.measureText(it) }
        val hasBg = clip.bgColorHex.isNotBlank()
        val w = max(1, (textW + if (hasBg) pad * 2 else 2f).roundToInt())
        val h = max(1, (lineH * lines.size + if (hasBg) pad * 2 else 2f).roundToInt())
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (hasBg) {
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = parseColor(clip.bgColorHex, Color.BLACK) }
            c.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), fontPx * 0.25f, fontPx * 0.25f, bg)
        }
        var y = (if (hasBg) pad else 1f) - fm.ascent
        for (line in lines) {
            val x = (w - paint.measureText(line)) / 2f
            c.drawText(line, x, y, paint)
            y += lineH
        }
        cache.put(key, bmp)
        return bmp
    }

    fun shape(clip: Clip, videoW: Int, videoH: Int): Bitmap {
        val w = max(2, (videoW * 0.4f).roundToInt())
        val h = max(2, (videoH * 0.22f).roundToInt())
        val key = "s|${clip.shapeColorHex}|$w|$h"
        cache.get(key)?.let { return it }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = parseColor(clip.shapeColorHex, Color.CYAN) }
        val r = min(w, h) * 0.08f
        c.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, p)
        cache.put(key, bmp)
        return bmp
    }

    fun image(context: Context, clip: Clip, videoW: Int, videoH: Int): Bitmap? {
        val uri = clip.uri ?: return null
        val targetW = (videoW * 0.5f).roundToInt().coerceAtLeast(2)
        val key = "i|$uri|$targetW"
        cache.get(key)?.let { return it }
        return try {
            val parsed = MediaProbe.uri(uri)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(parsed)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            if (bounds.outWidth <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= targetW) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = context.contentResolver.openInputStream(parsed)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return null
            val scale = targetW.toFloat() / decoded.width
            val out = Bitmap.createScaledBitmap(
                decoded, targetW, max(1, (decoded.height * scale).roundToInt()), true
            )
            if (out != decoded) decoded.recycle()
            cache.put(key, out)
            out
        } catch (e: Exception) {
            null
        }
    }
}
