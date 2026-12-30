package com.jadoonstudio.x.core

/**
 * Procedural color looks. Every look is pure math (per-channel gain/lift/gamma,
 * temperature, saturation, contrast) so the SAME look renders identically in
 * the preview GL pipeline and the hardware export LUT bitmap.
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

object Luts {
    val all: List<Lut> = listOf(
        Lut("none", "Original"),
        Lut("cinema", "Cinema", gainR = 1.04f, gainB = 1.06f, liftB = 0.02f, gamma = 0.96f, sat = 0.92f, contrast = 1.12f),
        Lut("teal-orange", "Teal & Orange", gainR = 1.12f, gainG = 1.0f, gainB = 0.94f, liftB = 0.06f, liftG = 0.02f, temp = 0.05f, sat = 1.12f, contrast = 1.1f),
        Lut("moody", "Moody", gainR = 0.96f, gainG = 0.98f, gainB = 1.08f, liftB = 0.03f, gamma = 1.08f, sat = 0.8f, contrast = 1.15f),
        Lut("noir", "Noir", sat = 0f, contrast = 1.3f, gamma = 1.05f),
        Lut("bw-soft", "B&W Soft", sat = 0f, contrast = 0.92f, liftR = 0.04f, liftG = 0.04f, liftB = 0.04f),
        Lut("vintage", "Vintage", gainR = 1.08f, gainG = 0.98f, gainB = 0.86f, liftR = 0.05f, liftG = 0.03f, gamma = 0.92f, sat = 0.82f, contrast = 0.95f),
        Lut("sepia", "Sepia", gainR = 1.15f, gainG = 1.0f, gainB = 0.78f, sat = 0.55f, temp = 0.08f, contrast = 1.02f),
        Lut("warm", "Warm Glow", gainR = 1.08f, gainB = 0.92f, temp = 0.06f, sat = 1.06f),
        Lut("cold", "Cold Steel", gainR = 0.92f, gainB = 1.1f, temp = -0.06f, sat = 0.94f, contrast = 1.06f),
        Lut("arctic", "Arctic", gainR = 0.9f, gainG = 1.0f, gainB = 1.16f, liftB = 0.04f, sat = 0.85f, gamma = 0.95f),
        Lut("sunset", "Sunset", gainR = 1.16f, gainG = 0.98f, gainB = 0.88f, temp = 0.09f, sat = 1.18f, contrast = 1.05f),
        Lut("sunrise", "Sunrise", gainR = 1.08f, gainG = 1.02f, gainB = 0.96f, liftR = 0.04f, gamma = 0.9f, sat = 1.08f),
        Lut("vibrant", "Vibrant", sat = 1.35f, contrast = 1.1f, gamma = 0.97f),
        Lut("pop", "Pop Art", sat = 1.55f, contrast = 1.22f),
        Lut("pastel", "Pastel", sat = 0.72f, liftR = 0.06f, liftG = 0.06f, liftB = 0.06f, contrast = 0.88f, gamma = 0.9f),
        Lut("faded", "Faded Film", sat = 0.8f, liftR = 0.07f, liftG = 0.07f, liftB = 0.08f, contrast = 0.85f),
        Lut("matte", "Matte", liftR = 0.05f, liftG = 0.05f, liftB = 0.06f, contrast = 0.9f, sat = 0.9f),
        Lut("drama", "Drama", contrast = 1.35f, sat = 0.9f, gamma = 1.08f),
        Lut("horror", "Horror", gainR = 0.9f, gainG = 1.02f, gainB = 0.94f, gamma = 1.2f, sat = 0.6f, contrast = 1.3f),
        Lut("dream", "Dreamy", liftR = 0.05f, liftB = 0.07f, gamma = 0.88f, sat = 1.05f, contrast = 0.9f),
        Lut("neon", "Neon Night", gainR = 1.05f, gainB = 1.18f, liftB = 0.05f, sat = 1.4f, contrast = 1.18f, gamma = 1.05f),
        Lut("cyber", "Cyberpunk", gainR = 1.12f, gainB = 1.2f, liftG = 0.02f, sat = 1.3f, contrast = 1.2f),
        Lut("forest", "Forest", gainG = 1.12f, gainR = 0.96f, gainB = 0.94f, sat = 1.08f, contrast = 1.05f),
        Lut("desert", "Desert", gainR = 1.12f, gainG = 1.04f, gainB = 0.86f, temp = 0.08f, sat = 0.95f, gamma = 0.95f),
        Lut("ocean", "Ocean", gainB = 1.14f, gainG = 1.04f, gainR = 0.9f, temp = -0.05f, sat = 1.05f),
        Lut("gold", "Golden Hour", gainR = 1.14f, gainG = 1.05f, gainB = 0.85f, temp = 0.1f, sat = 1.1f, gamma = 0.94f),
        Lut("rose", "Rosé", gainR = 1.1f, gainB = 1.04f, gainG = 0.96f, liftR = 0.03f, sat = 0.98f),
        Lut("mint", "Mint", gainG = 1.1f, gainB = 1.05f, gainR = 0.94f, liftG = 0.03f, sat = 0.95f, gamma = 0.92f),
        Lut("lavender", "Lavender", gainR = 1.05f, gainB = 1.12f, gainG = 0.97f, liftB = 0.04f, sat = 0.92f),
        Lut("mono-blue", "Mono Blue", sat = 0f, gainB = 1.12f, liftB = 0.06f, contrast = 1.1f),
        Lut("mono-green", "Mono Green", sat = 0f, gainG = 1.1f, liftG = 0.04f, contrast = 1.1f),
        Lut("infra", "Infrared", gainR = 1.25f, gainG = 0.85f, gainB = 0.9f, sat = 1.2f, contrast = 1.15f),
        Lut("bleach", "Bleach Bypass", sat = 0.55f, contrast = 1.3f, gamma = 0.95f),
        Lut("clean", "Clean Bright", gainR = 1.03f, gainG = 1.03f, gainB = 1.03f, gamma = 0.92f, sat = 1.05f, contrast = 1.03f),
        Lut("night", "Night Mode", gainB = 1.08f, gamma = 1.12f, sat = 0.85f, contrast = 1.08f, liftB = 0.02f)
    )

    fun find(id: String): Lut? = all.firstOrNull { it.id == id.lowercase() }

    /** Map a normalized channel value through the look. Pure — used by LUT bitmap + tests. */
    fun apply(l: Lut, r: Float, g: Float, b: Float): FloatArray {
        fun ch(v: Float, gain: Float, lift: Float): Float {
            var x = v.coerceIn(0f, 1f)
            x = Math.pow(x.toDouble(), l.gamma.toDouble()).toFloat()
            x = x * gain + lift
            return x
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
