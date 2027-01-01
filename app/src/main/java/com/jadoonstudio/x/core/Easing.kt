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
    val base = if (clip.kfs.size < 2) {
        Xf(clip.offsetX, clip.offsetY, clip.scale, clip.rotation, clip.opacity)
    } else {
        val sorted = clip.kfs.sortedBy { it.timeSec }
        when {
            localSec <= sorted.first().timeSec -> {
                val k = sorted.first()
                Xf(k.x, k.y, k.scale, k.rotation, k.opacity)
            }
            localSec >= sorted.last().timeSec -> {
                val k = sorted.last()
                Xf(k.x, k.y, k.scale, k.rotation, k.opacity)
            }
            else -> {
                val i = sorted.indexOfLast { it.timeSec <= localSec }.coerceIn(0, sorted.size - 2)
                val a = sorted[i]
                val b = sorted[i + 1]
                val span = (b.timeSec - a.timeSec).coerceAtLeast(0.001f)
                val e = evalCubicBezier((localSec - a.timeSec) / span, clip.kfCurve)
                Xf(
                    x = a.x + (b.x - a.x) * e,
                    y = a.y + (b.y - a.y) * e,
                    scale = a.scale + (b.scale - a.scale) * e,
                    rotation = a.rotation + (b.rotation - a.rotation) * e,
                    opacity = (a.opacity + (b.opacity - a.opacity) * e).coerceIn(0f, 1f)
                )
            }
        }
    }
    return applyAnim(clip, localSec, base)
}

private fun applyAnim(clip: Clip, localSec: Float, b: Xf): Xf {
    val anim = clip.anim.lowercase()
    if (anim.isBlank() || anim == "none") return b
    val dur = (clip.durationMs / 1000f).coerceAtLeast(0.2f)
    val inDur = (dur * 0.35f).coerceIn(0.2f, 0.8f)
    val t = (localSec / inDur).coerceIn(0f, 1f)
    val inv = 1f - t
    val ease = 1f - inv * inv * inv
    return when (anim) {
        "fade" -> b.copy(opacity = (b.opacity * ease).coerceIn(0f, 1f))
        "pop" -> b.copy(scale = b.scale * (0.2f + 0.8f * ease), opacity = (b.opacity * ease).coerceIn(0f, 1f))
        "slide-up" -> b.copy(y = b.y + 0.25f * (1f - ease), opacity = (b.opacity * ease).coerceIn(0f, 1f))
        "slide-down" -> b.copy(y = b.y - 0.25f * (1f - ease), opacity = (b.opacity * ease).coerceIn(0f, 1f))
        "slide-left" -> b.copy(x = b.x + 0.35f * (1f - ease), opacity = (b.opacity * ease).coerceIn(0f, 1f))
        "slide-right" -> b.copy(x = b.x - 0.35f * (1f - ease), opacity = (b.opacity * ease).coerceIn(0f, 1f))
        "zoom-in" -> b.copy(scale = b.scale * (0.5f + 0.5f * ease))
        "zoom-out" -> b.copy(scale = b.scale * (1.5f - 0.5f * ease))
        "spin" -> b.copy(rotation = b.rotation - 360f * (1f - ease), opacity = (b.opacity * ease).coerceIn(0f, 1f))
        "bounce" -> {
            val bump = kotlin.math.sin(t * kotlin.math.PI.toFloat() * 2.5f) * inv * 0.14f
            b.copy(y = b.y - kotlin.math.abs(bump))
        }
        "pulse" -> {
            val wave = kotlin.math.sin(localSec * 6f).toFloat() * 0.08f
            b.copy(scale = b.scale * (1f + wave))
        }
        "tilt-in" -> b.copy(rotation = b.rotation - 25f * (1f - ease), scale = b.scale * (0.8f + 0.2f * ease), opacity = (b.opacity * ease).coerceIn(0f, 1f))
        "glitch" -> {
            val jitter = if (t < 1f) kotlin.math.sin(localSec * 55f).toFloat() * 0.04f * inv else 0f
            b.copy(x = b.x + jitter)
        }
        else -> b
    }
}
