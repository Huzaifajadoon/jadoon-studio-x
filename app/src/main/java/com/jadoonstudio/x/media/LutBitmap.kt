package com.jadoonstudio.x.media

import android.graphics.Bitmap
import android.graphics.Color
import com.jadoonstudio.x.core.Luts

/**
 * Turns the 36 procedural looks + grade sliders into a real color cube.
 * The SAME cube drives ExoPlayer preview, Transformer export and frame
 * export, so all three paths agree by construction.
 *
 * Pipeline order (fixed): LUT → brightness gain → contrast around 0.5 →
 * saturation (luma mix) → clamp.
 */
object LutBitmap {

    const val SIZE = 32

    fun isIdentity(lut: String, brightness: Float, contrast: Float, saturation: Float): Boolean =
        (lut == "none" || lut.isBlank()) && brightness == 1f && contrast == 1f && saturation == 1f

    /** Normalized RGB in → normalized RGB out. Pure math, no Android calls. */
    fun grade(
        lut: String, brightness: Float, contrast: Float, saturation: Float,
        r: Float, g: Float, b: Float
    ): FloatArray {
        var rr = r; var gg = g; var bb = b
        Luts.find(lut)?.let {
            val o = Luts.apply(it, rr, gg, bb)
            rr = o[0]; gg = o[1]; bb = o[2]
        }
        rr *= brightness; gg *= brightness; bb *= brightness
        rr = (rr - 0.5f) * contrast + 0.5f
        gg = (gg - 0.5f) * contrast + 0.5f
        bb = (bb - 0.5f) * contrast + 0.5f
        val luma = 0.2126f * rr + 0.7152f * gg + 0.0722f * bb
        rr = luma + (rr - luma) * saturation
        gg = luma + (gg - luma) * saturation
        bb = luma + (bb - luma) * saturation
        return floatArrayOf(rr.coerceIn(0f, 1f), gg.coerceIn(0f, 1f), bb.coerceIn(0f, 1f))
    }

    private val cache = object : LinkedHashMap<String, Array<Array<IntArray>>>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Array<Array<IntArray>>>) = size > 24
    }

    /** cube[R][G][B] = ARGB int, ready for SingleColorLut.createFromCube. */
    fun cube(lut: String, brightness: Float, contrast: Float, saturation: Float): Array<Array<IntArray>> {
        val key = "$lut|$brightness|$contrast|$saturation"
        synchronized(cache) { cache[key]?.let { return it } }
        val n = SIZE
        val c = Array(n) { Array(n) { IntArray(n) } }
        for (r in 0 until n) for (g in 0 until n) for (b in 0 until n) {
            val o = grade(lut, brightness, contrast, saturation, r / (n - 1f), g / (n - 1f), b / (n - 1f))
            c[r][g][b] = Color.rgb((o[0] * 255).toInt(), (o[1] * 255).toInt(), (o[2] * 255).toInt())
        }
        synchronized(cache) { cache[key] = c }
        return c
    }

    /** Per-pixel grade for frame export (same math as the GPU cube). */
    fun applyToBitmap(src: Bitmap, lut: String, brightness: Float, contrast: Float, saturation: Float): Bitmap {
        if (isIdentity(lut, brightness, contrast, saturation)) return src
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val p = px[i]
            val o = grade(
                lut, brightness, contrast, saturation,
                Color.red(p) / 255f, Color.green(p) / 255f, Color.blue(p) / 255f
            )
            px[i] = Color.argb(Color.alpha(p), (o[0] * 255).toInt(), (o[1] * 255).toInt(), (o[2] * 255).toInt())
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }
}
