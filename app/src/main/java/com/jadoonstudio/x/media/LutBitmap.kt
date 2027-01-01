package com.jadoonstudio.x.media

import android.graphics.Bitmap
import android.graphics.Color
import com.jadoonstudio.x.core.Luts
import com.jadoonstudio.x.core.Catalogs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Turns procedural looks + full color sliders (brightness, contrast, saturation,
 * hue, temperature, tint, and fxPreset color grades) into a real 32x32x32 GPU
 * color cube. The SAME cube drives ExoPlayer preview, Transformer export, frame
 * export, and live LUT thumbnail previews — so every path agrees 100%.
 *
 * Pipeline order (fixed): LUT -> fxPreset grade -> hue rotation -> temperature/tint
 * -> brightness gain -> contrast around 0.5 -> saturation (luma mix) -> clamp.
 */
object LutBitmap {

    const val SIZE = 32

    
    private val customCubes = java.util.concurrent.ConcurrentHashMap<String, Pair<Int, FloatArray>>()

    fun loadCubeFile(key: String, file: java.io.File): Boolean = runCatching {
        var n = 0
        val vals = ArrayList<Float>(32 * 32 * 32 * 3)
        file.forEachLine { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachLine
            if (line.startsWith("LUT_3D_SIZE")) {
                n = line.split(Regex("\\s+")).getOrNull(1)?.toIntOrNull() ?: 0
                return@forEachLine
            }
            if (line[0].isDigit() || line[0] == '-' || line[0] == '.') {
                val p = line.split(Regex("\\s+"))
                if (p.size >= 3) {
                    val r = p[0].toFloatOrNull()
                    val g = p[1].toFloatOrNull()
                    val b = p[2].toFloatOrNull()
                    if (r != null && g != null && b != null) {
                        vals.add(r); vals.add(g); vals.add(b)
                    }
                }
            }
        }
        if (n < 2 || vals.size < n * n * n * 3) return@runCatching false
        customCubes[key] = n to vals.toFloatArray()
        synchronized(cache) { cache.clear() }
        true
    }.getOrDefault(false)

    fun isIdentity(
        lut: String,
        brightness: Float,
        contrast: Float,
        saturation: Float,
        hue: Float = 0f,
        temperature: Float = 0f,
        tint: Float = 0f,
        fxPreset: String = "none"
    ): Boolean =
        (lut == "none" || lut.isBlank()) &&
            brightness == 1f &&
            contrast == 1f &&
            saturation == 1f &&
            hue == 0f &&
            temperature == 0f &&
            tint == 0f &&
            (fxPreset == "none" || fxPreset.isBlank())

    /** Normalized RGB in -> normalized RGB out. Pure math, no Android calls. */
    fun grade(
        lut: String,
        brightness: Float,
        contrast: Float,
        saturation: Float,
        r: Float,
        g: Float,
        b: Float,
        hue: Float = 0f,
        temperature: Float = 0f,
        tint: Float = 0f,
        fxPreset: String = "none"
    ): FloatArray {
        var rr = r
        var gg = g
        var bb = b

                // 1. Named LUT look or imported .cube file
        if (lut.startsWith("cube:")) {
            val path = lut.removePrefix("cube:")
            val entry = customCubes[path] ?: run {
                val f = java.io.File(path)
                if (f.exists() && loadCubeFile(path, f)) customCubes[path] else null
            }
            if (entry != null) {
                val (n, data) = entry
                val ri = (rr.coerceIn(0f, 1f) * (n - 1)).toInt()
                val gi = (gg.coerceIn(0f, 1f) * (n - 1)).toInt()
                val bi = (bb.coerceIn(0f, 1f) * (n - 1)).toInt()
                val idx = ((bi * n + gi) * n + ri) * 3
                rr = data[idx]; gg = data[idx + 1]; bb = data[idx + 2]
            }
        } else Luts.find(lut)?.let {

            val o = Luts.apply(it, rr, gg, bb)
            rr = o[0]; gg = o[1]; bb = o[2]
        }

        // 2. Color-only component of fxPreset (spatial effects handled separately)
        when (fxPreset.lowercase()) {
            "cinematic" -> { rr *= 1.06f; bb *= 0.94f; }
            "vintage", "retro", "sepia" -> {
                val tr = 0.393f * rr + 0.769f * gg + 0.189f * bb
                val tg = 0.349f * rr + 0.686f * gg + 0.168f * bb
                val tb = 0.272f * rr + 0.534f * gg + 0.131f * bb
                rr = rr * 0.35f + tr * 0.65f
                gg = gg * 0.35f + tg * 0.65f
                bb = bb * 0.35f + tb * 0.65f
            }
            "noir", "bw", "mono" -> {
                val l = 0.2126f * rr + 0.7152f * gg + 0.0722f * bb
                rr = l; gg = l; bb = l
            }
            "cyber", "neon" -> { rr *= 1.08f; gg *= 0.92f; bb *= 1.22f }
            "warm" -> { rr *= 1.12f; gg *= 1.03f; bb *= 0.88f }
            "cool", "ice" -> { rr *= 0.88f; gg *= 1.00f; bb *= 1.15f }
            "dream", "fade" -> {
                rr = rr * 0.85f + 0.12f
                gg = gg * 0.85f + 0.10f
                bb = bb * 0.85f + 0.14f
            }
            "drama" -> {
                rr = (rr - 0.5f) * 1.22f + 0.5f
                gg = (gg - 0.5f) * 1.22f + 0.5f
                bb = (bb - 0.5f) * 1.22f + 0.5f
            }
        }
                    val catalogFx = if (fxPreset.isNotBlank() && fxPreset != "none") Catalogs.findFx(fxPreset) else null
        if (catalogFx != null) {
            val k = (catalogFx.level / 5f).coerceIn(0.2f, 1f)
            when (catalogFx.base) {
                "glow", "bloom" -> {
                    rr = rr + (1f - rr) * 0.22f * k
                    gg = gg + (1f - gg) * 0.20f * k
                    bb = bb + (1f - bb) * 0.26f * k
                }
                "blur", "echo" -> {
                    rr = rr * (1f - 0.16f * k) + 0.5f * 0.16f * k
                    gg = gg * (1f - 0.16f * k) + 0.5f * 0.16f * k
                    bb = bb * (1f - 0.16f * k) + 0.5f * 0.16f * k
                }
                "rgb split", "prism" -> {
                    rr = (rr * (1f + 0.18f * k)).coerceIn(0f, 1f)
                    bb = (bb * (1f + 0.18f * k) + 0.04f * k).coerceIn(0f, 1f)
                }
                "sharpen", "lens" -> {
                    rr = (rr - 0.5f) * (1f + 0.28f * k) + 0.5f
                    gg = (gg - 0.5f) * (1f + 0.28f * k) + 0.5f
                    bb = (bb - 0.5f) * (1f + 0.28f * k) + 0.5f
                }
                "grain", "scanline" -> {
                    val shift = 0.08f * k
                    rr = (rr + shift * 0.6f).coerceIn(0f, 1f)
                    gg = (gg + shift * 0.3f).coerceIn(0f, 1f)
                    bb = (bb - shift * 0.4f).coerceIn(0f, 1f)
                }
                "vignette", "crt" -> {
                    val dim = 1f - 0.18f * k
                    rr *= dim; gg *= dim * 0.98f; bb *= dim * 1.04f
                }
                "invert" -> {
                    rr = rr * (1f - k) + (1f - rr) * k
                    gg = gg * (1f - k) + (1f - gg) * k
                    bb = bb * (1f - k) + (1f - bb) * k
                }
                "posterize", "halftone" -> {
                    val steps = (8f - 5f * k).coerceAtLeast(2f)
                    rr = (rr * steps).toInt() / steps
                    gg = (gg * steps).toInt() / steps
                    bb = (bb * steps).toInt() / steps
                }
                "duotone" -> {
                    val l = 0.2126f * rr + 0.7152f * gg + 0.0722f * bb
                    rr = rr * (1f - k) + (0.12f + l * 0.85f) * k
                    gg = gg * (1f - k) + (0.04f + l * 0.55f) * k
                    bb = bb * (1f - k) + (0.28f + l * 0.72f) * k
                }
                "chroma", "pulse" -> {
                    val l = 0.2126f * rr + 0.7152f * gg + 0.0722f * bb
                    val boost = 1f + 0.65f * k
                    rr = l + (rr - l) * boost
                    gg = l + (gg - l) * boost
                    bb = l + (bb - l) * boost
                }
                "shake", "vhs" -> {
                    rr = (rr * (1f + 0.10f * k) + 0.03f * k).coerceIn(0f, 1f)
                    gg = (gg * (1f - 0.04f * k) + 0.04f * k).coerceIn(0f, 1f)
                    bb = (bb * (1f + 0.12f * k)).coerceIn(0f, 1f)
                }
            }
        }

        // 3. Hue rotation (Rodrigues luminance-preserving matrix)
        if (hue != 0f) {
            val rad = Math.toRadians(hue.toDouble())
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            val k = 1f / sqrt(3f)
            val a00 = cosA + (1f - cosA) / 3f
            val a01 = (1f - cosA) / 3f - k * sinA
            val a02 = (1f - cosA) / 3f + k * sinA
            val a10 = (1f - cosA) / 3f + k * sinA
            val a11 = cosA + (1f - cosA) / 3f
            val a12 = (1f - cosA) / 3f - k * sinA
            val a20 = (1f - cosA) / 3f - k * sinA
            val a21 = (1f - cosA) / 3f + k * sinA
            val a22 = cosA + (1f - cosA) / 3f
            val nr = a00 * rr + a01 * gg + a02 * bb
            val ng = a10 * rr + a11 * gg + a12 * bb
            val nb = a20 * rr + a21 * gg + a22 * bb
            rr = nr; gg = ng; bb = nb
        }

        // 4. Temperature (-100 cool blue .. +100 warm amber)
        if (temperature != 0f) {
            val t = (temperature / 100f) * 0.18f
            rr += t
            bb -= t
        }

        // 5. Tint (-100 green .. +100 magenta)
        if (tint != 0f) {
            val ti = (tint / 100f) * 0.16f
            gg -= ti
            rr += ti * 0.5f
            bb += ti * 0.5f
        }

        // 6. Brightness, contrast, saturation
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
    fun cube(
        lut: String,
        brightness: Float,
        contrast: Float,
        saturation: Float,
        hue: Float = 0f,
        temperature: Float = 0f,
        tint: Float = 0f,
        fxPreset: String = "none"
    ): Array<Array<IntArray>> {
        val key = "$lut|$brightness|$contrast|$saturation|$hue|$temperature|$tint|$fxPreset"
        synchronized(cache) { cache[key]?.let { return it } }
        val n = SIZE
        val c = Array(n) { Array(n) { IntArray(n) } }
        for (r in 0 until n) for (g in 0 until n) for (b in 0 until n) {
            val o = grade(
                lut, brightness, contrast, saturation,
                r / (n - 1f), g / (n - 1f), b / (n - 1f),
                hue, temperature, tint, fxPreset
            )
            c[r][g][b] = Color.rgb((o[0] * 255).toInt(), (o[1] * 255).toInt(), (o[2] * 255).toInt())
        }
        synchronized(cache) { cache[key] = c }
        return c
    }

    /** Per-pixel grade for frame export AND live LUT thumbnail preview tiles. */
    fun applyToBitmap(
        src: Bitmap,
        lut: String,
        brightness: Float,
        contrast: Float,
        saturation: Float,
        hue: Float = 0f,
        temperature: Float = 0f,
        tint: Float = 0f,
        fxPreset: String = "none"
    ): Bitmap {
        if (isIdentity(lut, brightness, contrast, saturation, hue, temperature, tint, fxPreset)) return src
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val p = px[i]
            val o = grade(
                lut, brightness, contrast, saturation,
                Color.red(p) / 255f, Color.green(p) / 255f, Color.blue(p) / 255f,
                hue, temperature, tint, fxPreset
            )
            px[i] = Color.argb(
                Color.alpha(p),
                (o[0] * 255).toInt(),
                (o[1] * 255).toInt(),
                (o[2] * 255).toInt()
            )
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Generates a compact live preview thumbnail for any LUT so the UI shows
     * how the look ACTUALLY affects the user's current frame instead of text names.
     */
    fun renderLutPreview(sourceFrame: Bitmap, lutId: String, thumbSize: Int = 96): Bitmap {
        val ratio = sourceFrame.width.toFloat() / sourceFrame.height.coerceAtLeast(1)
        val tw = if (ratio >= 1f) thumbSize else (thumbSize * ratio).toInt().coerceAtLeast(24)
        val th = if (ratio >= 1f) (thumbSize / ratio).toInt().coerceAtLeast(24) else thumbSize
        val small = Bitmap.createScaledBitmap(sourceFrame, tw, th, true)
        val graded = applyToBitmap(small, lutId, 1f, 1f, 1f)
        if (graded !== small) small.recycle()
        return graded
    }
}

