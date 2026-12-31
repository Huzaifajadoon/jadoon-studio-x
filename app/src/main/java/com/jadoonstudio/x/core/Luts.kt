package com.jadoonstudio.x.core

import kotlin.math.pow

/**
 * 101 procedural color looks (None + 20 bases × 5 intensities) synced with
 * hzf-tv's exact LUT recipes. Pure math so preview and Media3 export match.
 */
data class Lut(
    val id: String,
    val label: String,
    val gainR: Float = 1f, val gainG: Float = 1f, val gainB: Float = 1f,
    val liftR: Float = 0f, val liftG: Float = 0f, val liftB: Float = 0f,
    val gamma: Float = 1f,
    val temp: Float = 0f,
    val sat: Float = 1f,
    val contrast: Float = 1f
)

private data class LutRecipe(
    val c: Float, val s: Float, val b: Float, val sep: Float, val hue: Float, val gray: Boolean = false
)

object Luts {
    private val RECIPES = listOf(
        "Clean" to LutRecipe(1.04f, 1.05f, 1.02f, 0f, 0f),
        "Cinema" to LutRecipe(1.18f, 0.92f, 0.96f, 0.12f, -6f),
        "Teal Orange" to LutRecipe(1.20f, 1.22f, 0.99f, 0.18f, -12f),
        "Moody" to LutRecipe(1.26f, 0.72f, 0.90f, 0.10f, 0f),
        "Noir" to LutRecipe(1.35f, 0f, 0.95f, 0f, 0f, gray = true),
        "Vintage" to LutRecipe(1.08f, 0.78f, 0.98f, 0.38f, -5f),
        "Kodak" to LutRecipe(1.15f, 1.14f, 1.01f, 0.22f, -8f),
        "Fuji" to LutRecipe(1.12f, 1.08f, 1.02f, 0.08f, 6f),
        "Sepia" to LutRecipe(1.08f, 0.80f, 0.97f, 0.72f, 0f),
        "Cyber" to LutRecipe(1.24f, 1.45f, 0.98f, 0.10f, 28f),
        "Neon" to LutRecipe(1.28f, 1.65f, 1.04f, 0f, -22f),
        "Purple" to LutRecipe(1.16f, 1.26f, 0.97f, 0.16f, -32f),
        "Golden" to LutRecipe(1.12f, 1.24f, 1.04f, 0.34f, -10f),
        "Arctic" to LutRecipe(1.10f, 0.86f, 1.06f, 0f, 18f),
        "Warm" to LutRecipe(1.06f, 1.16f, 1.03f, 0.24f, -6f),
        "Cool" to LutRecipe(1.08f, 0.94f, 1.02f, 0f, 14f),
        "Matte" to LutRecipe(0.92f, 0.84f, 1.06f, 0.12f, 0f),
        "Fade" to LutRecipe(0.88f, 0.76f, 1.09f, 0.14f, 0f),
        "Punch" to LutRecipe(1.32f, 1.28f, 1.00f, 0f, 0f),
        "Drama" to LutRecipe(1.40f, 0.78f, 0.88f, 0.15f, 0f)
    )

    private val VARIANTS = listOf(
        "Soft" to 0.65f,
        "Pro" to 1.0f,
        "Deep" to 1.18f,
        "Bold" to 1.30f,
        "Film" to 0.92f
    )

    val all: List<Lut> = listOf(Lut("none", "Original")) + RECIPES.flatMap { (name, rc) ->
        VARIANTS.map { (vName, k) ->
            val slug = name.lowercase().replace(' ', '-')
            val id = "$slug-${vName.lowercase()}"
            val warmShift = (rc.sep * 0.16f - rc.hue * 0.002f) * k
            val blueLift = (if (rc.b > 1.04f || name == "Moody" || name == "Purple") 0.03f * k else 0f)
            val redLift = (if (name == "Fade" || name == "Matte" || name == "Vintage") 0.04f * k else 0f)
            Lut(
                id = id,
                label = "$name $vName",
                gainR = (rc.b + warmShift * 0.6f).coerceIn(0.7f, 1.4f),
                gainG = rc.b.coerceIn(0.7f, 1.4f),
                gainB = (rc.b - warmShift * 0.5f + if (name == "Purple" || name == "Cyber") 0.09f * k else 0f).coerceIn(0.7f, 1.4f),
                liftR = redLift,
                liftG = (redLift * 0.7f),
                liftB = blueLift,
                gamma = (1f + (1f - rc.b) * 0.8f * k).coerceIn(0.8f, 1.25f),
                temp = warmShift.coerceIn(-0.15f, 0.15f),
                sat = if (rc.gray) 0f else (1f + (rc.s - 1f) * k).coerceIn(0f, 2f),
                contrast = (1f + (rc.c - 1f) * k).coerceIn(0.75f, 1.6f)
            )
        }
    }

    /** Short backward-compatible aliases (e.g., "cinema" -> "cinema-pro"). */
    private val ALIASES = mapOf(
        "original" to "none",
        "gold" to "golden-pro",
        "cold" to "cool-pro",
        "bw" to "noir-soft",
        "bw-soft" to "noir-soft",
        "vibrant" to "punch-pro",
        "pop" to "punch-bold",
        "faded" to "fade-pro",
        "clean-bright" to "clean-pro",
        "sunset" to "golden-deep",
        "sunrise" to "warm-soft",
        "night" to "moody-deep",
        "horror" to "drama-deep",
        "dream" to "fade-soft",
        "pastel" to "matte-soft",
        "lavender" to "purple-soft"
    )

    fun find(id: String): Lut? {
        val raw = id.trim().lowercase().replace(' ', '-')
        val key = ALIASES[raw] ?: raw
        all.firstOrNull { it.id == key }?.let { return it }
        all.firstOrNull { it.id == "$key-pro" }?.let { return it }
        return all.firstOrNull { it.id.startsWith(key) }
    }

    /** Map normalized RGB through the LUT. Pure — used by Media3 LUT bitmap & tests. */
    fun apply(l: Lut, r: Float, g: Float, b: Float): FloatArray {
        fun ch(v: Float, gain: Float, lift: Float): Float {
            var x = v.coerceIn(0f, 1f)
            x = x.toDouble().pow(l.gamma.toDouble()).toFloat()
            return x * gain + lift
        }
        var rr = ch(r, l.gainR, l.liftR) + l.temp
        var gg = ch(g, l.gainG, l.liftG)
        var bb = ch(b, l.gainB, l.liftB) - l.temp
        val luma = 0.2126f * rr + 0.7152f * gg + 0.0722f * bb
        rr = luma + (rr - luma) * l.sat
        gg = luma + (gg - luma) * l.sat
        bb = luma + (bb - luma) * l.sat
        rr = (rr - 0.5f) * l.contrast + 0.5f
        gg = (gg - 0.5f) * l.contrast + 0.5f
        bb = (bb - 0.5f) * l.contrast + 0.5f
        return floatArrayOf(rr.coerceIn(0f, 1f), gg.coerceIn(0f, 1f), bb.coerceIn(0f, 1f))
    }
}

