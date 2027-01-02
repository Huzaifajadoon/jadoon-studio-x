package com.jadoonstudio.x.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.util.LruCache
import com.jadoonstudio.x.core.Clip
import com.jadoonstudio.x.core.ClipKind
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Renders TEXT / SHAPE / IMAGE clips into bitmaps for export overlays and frame
 * capture, honoring every pro text/shape/mask field in Clip.
 * Design rule: fontSizeSp is "design pixels at 720p", so a 26sp title looks
 * proportionally identical at any export resolution.
 */
object OverlayBitmaps {

    const val DESIGN_HEIGHT = 720f

    private val cache = LruCache<String, Bitmap>(24)

    fun parseColor(hex: String, fallback: Int): Int =
        if (hex.isBlank()) fallback else runCatching { Color.parseColor(hex) }.getOrDefault(fallback)

    fun transparent(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

    fun render(context: Context, clip: Clip, videoW: Int, videoH: Int): Bitmap? = when (clip.kind) {
        ClipKind.TEXT -> text(clip, videoH)
        ClipKind.SHAPE -> shape(clip, videoW, videoH)
        ClipKind.IMAGE -> image(context, clip, videoW, videoH)
        else -> null
    }

    private fun resolveTypeface(family: String, weight: Int, bold: Boolean, italic: Boolean = false): Typeface {
        val isBold = bold || weight >= 600
        val style = when {
            isBold && italic -> Typeface.BOLD_ITALIC
            isBold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
                if (family.startsWith("file:")) {
            val file = java.io.File(family.removePrefix("file:"))
            if (file.exists()) {
                val tf = runCatching { Typeface.createFromFile(file) }.getOrNull()
                               if (tf != null) {
                    return if (android.os.Build.VERSION.SDK_INT >= 28) {
                        Typeface.create(tf, weight.coerceIn(100, 900), italic)
                    } else {
                        Typeface.create(tf, style)
                    }
                }
            }
        }
        val f = family.lowercase().trim()
        return when {
            listOf("serif", "playfair", "georgia", "merriweather", "lora", "crimson", "garamond", "baskerville", "cinzel", "times", "libre", "bodoni", "fraunces", "spectral", "bitter").any { f.contains(it) } ->
                Typeface.create(Typeface.SERIF, style)
            listOf("mono", "jetbrains", "code", "courier", "fira", "consolas", "inconsolata", "space mono", "ibm plex mono", "typewriter").any { f.contains(it) } ->
                Typeface.create(Typeface.MONOSPACE, style)
            listOf("script", "pacifico", "lobster", "dancing", "caveat", "satisfy", "great vibes", "hand", "cursive", "kalam", "amatic", "shadows").any { f.contains(it) } ->
                Typeface.create("cursive", style)
            listOf("condensed", "impact", "anton", "oswald", "bebas", "narrow", "barlow condensed", "teko", "fjalla", "stint").any { f.contains(it) } ->
                Typeface.create("sans-serif-condensed", style)
            listOf("display", "black", "archivo black", "bangers", "alfa", "abril", "syne", "heavy", "ultra").any { f.contains(it) } ->
                Typeface.create("sans-serif-black", if (bold) Typeface.BOLD else Typeface.NORMAL)
            listOf("light", "thin", "hairline", "extralight").any { f.contains(it) } ->
                Typeface.create("sans-serif-light", Typeface.NORMAL)
            else -> Typeface.create(Typeface.SANS_SERIF, style)
        }
    }

    fun text(clip: Clip, videoH: Int): Bitmap {
        val scale = videoH / DESIGN_HEIGHT
        val fontPx = (clip.fontSizeSp * scale).coerceAtLeast(4f)
        val strokePx = (clip.strokeWidth * scale).coerceAtLeast(0f)
        val glowPx = (clip.glowBlur * scale).coerceAtLeast(0f)
        val shadowPx = (clip.shadowBlur * scale).coerceAtLeast(0f)
        val cornerPx = (clip.cornerRadius * scale).coerceAtLeast(0f)
        val key = "t|${clip.text}|${clip.textColorHex}|${clip.bgColorHex}|$fontPx|${clip.fontFamily}|" +
            "${clip.fontWeight}|${clip.bold}|${clip.italic}|${clip.textAlign}|${clip.letterSpacing}|${clip.lineHeight}|" +
            "$strokePx|${clip.strokeColorHex}|$glowPx|${clip.glowColorHex}|$shadowPx|$cornerPx|${clip.mask}|${clip.maskFeather}|$videoH"
        cache.get(key)?.let { return it }

        val lines = clip.text.ifBlank { " " }.split("\n")
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = fontPx
            color = parseColor(clip.textColorHex, Color.WHITE)
            typeface = resolveTypeface(clip.fontFamily, clip.fontWeight, clip.bold, clip.italic)
            letterSpacing = (clip.letterSpacing / 20f).coerceIn(-0.2f, 1.5f)
        }
        val fm = paint.fontMetrics
        val baseLineH = fm.descent - fm.ascent + fm.leading
        val lineH = baseLineH * (clip.lineHeight / 1.2f).coerceIn(0.75f, 3.0f)
        val hasBg = clip.bgColorHex.isNotBlank()
        val extraPad = max(strokePx, max(glowPx, shadowPx)) * 1.4f
        val pad = (if (hasBg) fontPx * 0.35f else 2f) + extraPad
        val textW = lines.maxOf { paint.measureText(it) }
        val w = max(1, (textW + pad * 2f).roundToInt())
        val h = max(1, (lineH * lines.size + pad * 2f).roundToInt())

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        if (hasBg) {
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = parseColor(clip.bgColorHex, Color.BLACK)
            }
            val r = if (cornerPx > 0f) cornerPx else fontPx * 0.25f
            c.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, bg)
        }

        val glowPaint = if (glowPx > 0f) Paint(paint).apply {
            color = parseColor(clip.glowColorHex, Color.parseColor("#9B5CFF"))
            maskFilter = BlurMaskFilter(glowPx.coerceIn(0.5f, 40f), BlurMaskFilter.Blur.OUTER)
        } else null

        val strokePaint = if (strokePx > 0f) Paint(paint).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx * 2f
            strokeJoin = Paint.Join.ROUND
            color = parseColor(clip.strokeColorHex, Color.BLACK)
        } else null

        if (shadowPx > 0f) {
            paint.setShadowLayer(shadowPx.coerceIn(0.5f, 32f), 0f, shadowPx * 0.25f, Color.argb(180, 0, 0, 0))
        }

        var y = pad - fm.ascent
        for (line in lines) {
            val lw = paint.measureText(line)
            val x = when (clip.textAlign.lowercase()) {
                "left" -> pad
                "right" -> w - pad - lw
                else -> (w - lw) / 2f
            }
            glowPaint?.let { c.drawText(line, x, y, it) }
            strokePaint?.let { c.drawText(line, x, y, it) }
            c.drawText(line, x, y, paint)
            y += lineH
        }

        val masked = applyMask(bmp, clip.mask, clip.maskFeather * scale, cornerPx)
        cache.put(key, masked)
        if (masked !== bmp) bmp.recycle()
        return masked
    }

    fun shape(clip: Clip, videoW: Int, videoH: Int): Bitmap {
        val scale = videoH / DESIGN_HEIGHT
        val w = max(2, (videoW * 0.4f).roundToInt())
        val h = max(2, (videoH * 0.22f).roundToInt())
        val strokePx = (clip.strokeWidth * scale).coerceAtLeast(0f)
        val cornerPx = (clip.cornerRadius * scale).coerceAtLeast(0f)
        val key = "s|${clip.shapeType}|${clip.shapeColorHex}|$strokePx|${clip.strokeColorHex}|$cornerPx|${clip.mask}|${clip.maskFeather}|$w|$h"
        cache.get(key)?.let { return it }

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = parseColor(clip.shapeColorHex, Color.parseColor("#9B5CFF"))
            style = Paint.Style.FILL
        }
        val inset = strokePx
        val rect = RectF(inset, inset, w - inset, h - inset)
        val path = buildShapePath(clip.shapeType, rect, if (cornerPx > 0f) cornerPx else min(w, h) * 0.1f)
        c.drawPath(path, p)

        if (strokePx > 0f) {
            val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = strokePx * 1.5f
                color = parseColor(clip.strokeColorHex, Color.WHITE)
                strokeJoin = Paint.Join.ROUND
            }
            c.drawPath(path, sp)
        }

        val masked = applyMask(bmp, clip.mask, clip.maskFeather * scale, cornerPx)
        cache.put(key, masked)
        if (masked !== bmp) bmp.recycle()
        return masked
    }

    fun image(context: Context, clip: Clip, videoW: Int, videoH: Int): Bitmap? {
        val uri = clip.uri ?: return null
        val scaleFactor = videoH / DESIGN_HEIGHT
        val targetW = (videoW * 0.5f).roundToInt().coerceAtLeast(2)
        val cornerPx = (clip.cornerRadius * scaleFactor).coerceAtLeast(0f)
        val key = "i|$uri|$targetW|${clip.mask}|${clip.maskFeather}|$cornerPx"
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
            if (out !== scaled) scaled.recycle()
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return null
            val scale = targetW.toFloat() / decoded.width
            val scaled = Bitmap.createScaledBitmap(
                decoded, targetW, max(1, (decoded.height * scale).roundToInt()), true
            )
            if (scaled != decoded) decoded.recycle()
            val out = applyMask(scaled, clip.mask, clip.maskFeather * scaleFactor, cornerPx)
            cache.put(key, out)
            out
        } catch (e: Exception) {
            null
        }
    }

    private fun buildShapePath(type: String, r: RectF, radius: Float): Path = Path().apply {
        val cx = r.centerX()
        val cy = r.centerY()
        val hw = r.width() / 2f
        val hh = r.height() / 2f
        when (type.lowercase()) {
            "circle" -> addCircle(cx, cy, min(hw, hh), Path.Direction.CW)
            "oval", "ellipse" -> addOval(r, Path.Direction.CW)
            "pill" -> {
                val pr = min(hw, hh)
                addRoundRect(r, pr, pr, Path.Direction.CW)
            }
            "triangle" -> {
                moveTo(cx, r.top)
                lineTo(r.right, r.bottom)
                lineTo(r.left, r.bottom)
                close()
            }
            "diamond" -> {
                moveTo(cx, r.top)
                lineTo(r.right, cy)
                lineTo(cx, r.bottom)
                lineTo(r.left, cy)
                close()
            }
            "pentagon" -> addPolygonPath(this, cx, cy, min(hw, hh), 5)
            "hexagon" -> addPolygonPath(this, cx, cy, min(hw, hh), 6)
            "octagon" -> addPolygonPath(this, cx, cy, min(hw, hh), 8)
            "star" -> {
                val outer = min(hw, hh)
                val inner = outer * 0.45f
                for (i in 0 until 10) {
                    val rad = -PI / 2.0 + i * PI / 5.0
                    val dist = if (i % 2 == 0) outer else inner
                    val px = (cx + cos(rad) * dist).toFloat()
                    val py = (cy + sin(rad) * dist).toFloat()
                    if (i == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }
            "heart" -> {
                val s = min(hw, hh)
                moveTo(cx, cy + s * 0.85f)
                cubicTo(cx - s * 1.15f, cy + s * 0.15f, cx - s * 0.95f, cy - s * 0.85f, cx, cy - s * 0.25f)
                cubicTo(cx + s * 0.95f, cy - s * 0.85f, cx + s * 1.15f, cy + s * 0.15f, cx, cy + s * 0.85f)
                close()
            }
            "arrow" -> {
                moveTo(r.left, cy - hh * 0.35f)
                lineTo(cx + hw * 0.2f, cy - hh * 0.35f)
                lineTo(cx + hw * 0.2f, r.top)
                lineTo(r.right, cy)
                lineTo(cx + hw * 0.2f, r.bottom)
                lineTo(cx + hw * 0.2f, cy + hh * 0.35f)
                lineTo(r.left, cy + hh * 0.35f)
                close()
            }
            "badge" -> {
                val pts = 16
                val outer = min(hw, hh)
                val inner = outer * 0.82f
                for (i in 0 until pts) {
                    val rad = -PI / 2.0 + i * 2.0 * PI / pts
                    val dist = if (i % 2 == 0) outer else inner
                    val px = (cx + cos(rad) * dist).toFloat()
                    val py = (cy + sin(rad) * dist).toFloat()
                    if (i == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }
            "frame" -> {
                fillType = Path.FillType.EVEN_ODD
                addRoundRect(r, radius, radius, Path.Direction.CW)
                val t = min(hw, hh) * 0.22f
                addRoundRect(RectF(r.left + t, r.top + t, r.right - t, r.bottom - t), (radius - t).coerceAtLeast(0f), (radius - t).coerceAtLeast(0f), Path.Direction.CCW)
            }
            "cross" -> {
                val a = min(hw, hh) * 0.34f
                moveTo(cx - a, r.top); lineTo(cx + a, r.top)
                lineTo(cx + a, cy - a); lineTo(r.right, cy - a)
                lineTo(r.right, cy + a); lineTo(cx + a, cy + a)
                lineTo(cx + a, r.bottom); lineTo(cx - a, r.bottom)
                lineTo(cx - a, cy + a); lineTo(r.left, cy + a)
                lineTo(r.left, cy - a); lineTo(cx - a, cy - a)
                close()
            }
            "rect" -> addRect(r, Path.Direction.CW)
            "roundrect" -> addRoundRect(r, radius, radius, Path.Direction.CW)
            "line" -> addRect(RectF(r.left, cy - max(2f, hh * 0.12f), r.right, cy + max(2f, hh * 0.12f)), Path.Direction.CW)
            else -> addRoundRect(r, radius, radius, Path.Direction.CW)
        }
    }


    private fun addPolygonPath(path: Path, cx: Float, cy: Float, radius: Float, sides: Int) {
        for (i in 0 until sides) {
            val rad = -PI / 2.0 + i * 2.0 * PI / sides
            val px = (cx + cos(rad) * radius).toFloat()
            val py = (cy + sin(rad) * radius).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
    }

    private fun applyMask(src: Bitmap, mask: String, featherPx: Float, cornerPx: Float): Bitmap {
        val m = mask.lowercase().trim()
        if (m.isBlank() || m == "none") return src
        val w = src.width
        val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawBitmap(src, 0f, 0f, null)

        val maskBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val mc = Canvas(maskBmp)
        val mp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            if (featherPx > 0.5f) {
                maskFilter = BlurMaskFilter(featherPx.coerceIn(0.5f, 40f), BlurMaskFilter.Blur.NORMAL)
            }
        }
                val baseInset = if (m == "inset") max(featherPx, min(w, h) * 0.10f) else featherPx
        val inset = baseInset.coerceAtMost(min(w, h) * 0.28f)
        val rect = RectF(inset, inset, w - inset, h - inset)
        val shapeName = when (m) {
            "circle" -> "circle"
            "oval", "ellipse" -> "oval"
            "diamond" -> "diamond"
            "triangle" -> "triangle"
            "hexagon" -> "hexagon"
            "heart" -> "heart"
            "star" -> "star"
            "rounded", "round", "roundrect" -> "roundrect"
            "inset" -> "rect"
            else -> "rect"
        }
        mc.drawPath(buildShapePath(shapeName, rect, if (cornerPx > 0f) cornerPx else min(w, h) * 0.18f), mp)

        val dstIn = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        canvas.drawBitmap(maskBmp, 0f, 0f, dstIn)
        maskBmp.recycle()
        return out
    }
}

