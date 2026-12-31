package com.jadoonstudio.x.core

import kotlin.math.abs
import kotlin.math.pow

data class EasingPreset(val id: String, val label: String, val curve: List<Float>)

val EASING_PRESETS = listOf(
    EasingPreset("linear", "Linear", listOf(0f, 0f, 1f, 1f)),
    EasingPreset("ease", "Ease", listOf(0.25f, 0.1f, 0.25f, 1f)),
    EasingPreset("ease-in", "Ease In", listOf(0.42f, 0f, 1f, 1f)),
    EasingPreset("ease-out", "Ease Out", listOf(0f, 0f, 0.58f, 1f)),
    EasingPreset("ease-in-out", "Ease In-Out", listOf(0.42f, 0f, 0.58f, 1f)),
    EasingPreset("smooth", "Smooth", listOf(0.22f, 1f, 0.36f, 1f)),
    EasingPreset("snappy", "Snappy", listOf(0.16f, 1f, 0.3f, 1f)),
    EasingPreset("overshoot", "Overshoot", listOf(0.34f, 1.56f, 0.64f, 1f)),
    EasingPreset("dramatic", "Dramatic", listOf(0.85f, 0f, 0.15f, 1f)),
    EasingPreset("spring", "Spring", listOf(0.175f, 0.885f, 0.32f, 1.275f))
)

fun easingCurve(id: String): List<Float> =
    EASING_PRESETS.firstOrNull { it.id == id.lowercase() }?.curve ?: listOf(0.42f, 0f, 0.58f, 1f)

/** Cubic-bezier easing evaluated on [0..1] via Newton iteration. */
fun evalCubicBezier(tIn: Float, curve: List<Float>): Float {
    val t = tIn.coerceIn(0f, 1f)
    if (curve.size < 4) return t
    val p1x = curve[0]; val p1y = curve[1]; val p2x = curve[2]; val p2y = curve[3]
    var u = t
    for (i in 0 until 6) {
        val inv = 1f - u
        val bx = 3f * inv * inv * u * p1x + 3f * inv * u * u * p2x + u.pow(3)
        val dx = 3f * inv * inv * p1x + 6f * inv * u * (p2x - p1x) + 3f * u * u * (1f - p2x)
        if (abs(dx) < 1e-4f) break
        u = (u - (bx - t) / dx).coerceIn(0f, 1f)
    }
    val inv = 1f - u
    return 3f * inv * inv * u * p1y + 3f * inv * u * u * p2y + u.pow(3)
}

/** Keyframe interpolation in clip-local seconds. Falls back to static transform. */
fun interpolate(clip: Clip, localSec: Float): Xf {
    if (clip.kfs.size < 2) {
        return Xf(clip.offsetX, clip.offsetY, clip.scale, clip.rotation, clip.opacity)
    }
    val sorted = clip.kfs.sortedBy { it.timeSec }
    if (localSec <= sorted.first().timeSec) {
        val k = sorted.first()
        return Xf(k.x, k.y, k.scale, k.rotation, k.opacity)
    }
    if (localSec >= sorted.last().timeSec) {
        val k = sorted.last()
        return Xf(k.x, k.y, k.scale, k.rotation, k.opacity)
    }
    val i = sorted.indexOfLast { it.timeSec <= localSec }.coerceIn(0, sorted.size - 2)
    val a = sorted[i]
    val b = sorted[i + 1]
    val span = (b.timeSec - a.timeSec).coerceAtLeast(0.001f)
    val e = evalCubicBezier((localSec - a.timeSec) / span, clip.kfCurve)
    return Xf(
        x = a.x + (b.x - a.x) * e,
        y = a.y + (b.y - a.y) * e,
        scale = a.scale + (b.scale - a.scale) * e,
        rotation = a.rotation + (b.rotation - a.rotation) * e,
        opacity = (a.opacity + (b.opacity - a.opacity) * e).coerceIn(0f, 1f)
    )
}

