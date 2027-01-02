package com.jadoonstudio.x.media

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.UnstableApi

/**
 * Cubic Bézier speed-ramp evaluator and Media3 SpeedProvider factory.
 * Built-in presets cover common editing ramps (ease-in, ease-out, montage, bullet-time).
 */
@OptIn(UnstableApi::class)
object BezierSpeed {

    data class RampPreset(
        val id: String,
        val label: String,
        val startSpeed: Float,
        val midSpeed: Float,
        val endSpeed: Float,
        val p1: Float = 0.42f,
        val p2: Float = 0.58f
    )

    val presets: List<RampPreset> = listOf(
        RampPreset("montage", "Montage", 1.5f, 0.4f, 1.5f, 0.25f, 0.75f),
        RampPreset("hero", "Hero Slow", 1.0f, 0.3f, 1.0f, 0.42f, 0.58f),
        RampPreset("bullet", "Bullet Time", 2.0f, 0.25f, 2.0f, 0.2f, 0.8f),
        RampPreset("jump-in", "Jump In", 0.4f, 1.4f, 2.2f, 0.5f, 0.9f),
        RampPreset("jump-out", "Jump Out", 2.2f, 1.2f, 0.4f, 0.1f, 0.5f)
    )

    /** Smoothly samples speed at normalized progress [t] in 0..1. */
    fun sample(t: Float, preset: RampPreset): Float {
        val u = t.coerceIn(0f, 1f)
        val inv = 1f - u
        val eased = 3f * inv * inv * u * preset.p1 + 3f * inv * u * u * preset.p2 + u * u * u
        val speed = if (eased < 0.5f) {
            val k = eased * 2f
            preset.startSpeed + (preset.midSpeed - preset.startSpeed) * k
        } else {
            val k = (eased - 0.5f) * 2f
            preset.midSpeed + (preset.endSpeed - preset.midSpeed) * k
        }
        return speed.coerceIn(0.1f, 8f)
    }

    /** Creates a stepped Media3 SpeedProvider for ExportManager across [durationMs]. */
    fun speedProvider(preset: RampPreset, durationMs: Long, steps: Int = 12): SpeedProvider {
        val safeDurUs = (durationMs.coerceAtLeast(200L)) * 1000L
        val safeSteps = steps.coerceIn(2, 32)
        val stepUs = safeDurUs / safeSteps
        return object : SpeedProvider {
            override fun getSpeed(timeUs: Long): Float {
                val frac = (timeUs.toFloat() / safeDurUs.toFloat()).coerceIn(0f, 1f)
                return sample(frac, preset)
            }

            override fun getNextSpeedChangeTimeUs(timeUs: Long): Long {
                val idx = (timeUs / stepUs).toInt()
                val next = (idx + 1L) * stepUs
                return if (next >= safeDurUs) C.TIME_UNSET else next
            }
        }
    }
}
