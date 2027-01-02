package com.jadoonstudio.x.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.annotation.OptIn
import androidx.media3.effect.MatrixTransformation
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan
import androidx.media3.common.Effect
import androidx.media3.common.OverlaySettings
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Crop
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.TextureOverlay
import com.google.common.collect.ImmutableList
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.SingleColorLut
import com.jadoonstudio.x.core.Clip
import com.jadoonstudio.x.core.Catalogs
import com.jadoonstudio.x.core.ClipKind
import com.jadoonstudio.x.core.Project
import com.jadoonstudio.x.core.interpolate

/**
 * Builds REAL Media3 effects from clip state. The same clip effects are attached
 * to ExoPlayer (preview) and to Transformer items (export), so color / hue /
 * temperature / tint / fxPreset / crop / transform / transitions agree identically
 * between what you see and what you export.
 *
 * Rotation convention: Clip.rotation is clockwise degrees (Compose style);
 * Media3 rotates counterclockwise, so it is negated here.
 *
 * Phase 7: also attaches VideoFxShader (custom GLSL ES 2.0 fragment shader)
 * for blur, sharpen, vignette, grain, chroma key, and stylized blend curves
 * identically in both ExoPlayer preview and Transformer export.
 */
/** Shared transition envelope used identically by live StageView preview and ExportManager. */
data class TransitionEnvelope(
    val alpha: Float = 1f,
    val scaleMul: Float = 1f,
    val dx: Float = 0f,
    val dy: Float = 0f,
    val dRot: Float = 0f
)

fun overlayTransitionEnvelope(clip: Clip, localMs: Long, remMs: Long): TransitionEnvelope {
    var alpha = 1f
    var scaleMul = 1f
    var dx = 0f
    var dy = 0f
    val tDur = clip.transitionDurMs.coerceIn(50L, (clip.durationMs / 2L).coerceAtLeast(50L)).toFloat()

    val tIn = clip.transitionIn.lowercase()
    if (tIn != "none" && localMs < tDur) {
        val p = (localMs / tDur).coerceIn(0f, 1f)
        val baseIn = Catalogs.findTransition(tIn)?.base ?: tIn
        when (baseIn) {
            "cut" -> {}
            "fade", "dissolve", "blur", "flash" -> alpha *= p
            "zoom", "zoom in", "pop", "iris" -> { alpha *= p; scaleMul *= 0.6f + 0.4f * p }
            "zoom out" -> { alpha *= p; scaleMul *= 1.4f - 0.4f * p }
            "slide-left", "slide l", "wipe l", "push", "whip" -> { alpha *= p; dx += (1f - p) * 0.25f }
            "slide-right", "slide r", "wipe r" -> { alpha *= p; dx -= (1f - p) * 0.25f }
            "slide-up", "slide u" -> { alpha *= p; dy += (1f - p) * 0.25f }
            "slide-down", "slide d" -> { alpha *= p; dy -= (1f - p) * 0.25f }
            "spin", "flip x", "flip y" -> { alpha *= p; scaleMul *= 0.5f + 0.5f * p }
            "glitch" -> { alpha *= if (p < 0.5f) p * 1.4f else p; dx += if (p < 0.4f) 0.04f else 0f }
        }
    }

    val tOut = clip.transitionOut.lowercase()
    if (tOut != "none" && remMs < tDur) {
        val p = (remMs / tDur).coerceIn(0f, 1f)
        val baseOut = Catalogs.findTransition(tOut)?.base ?: tOut
        when (baseOut) {
            "cut" -> {}
            "fade", "dissolve", "blur", "flash" -> alpha *= p
            "zoom", "zoom in", "pop", "iris" -> { alpha *= p; scaleMul *= 0.6f + 0.4f * p }
            "zoom out" -> { alpha *= p; scaleMul *= 1.4f - 0.4f * p }
            "slide-left", "slide l", "wipe l", "push", "whip" -> { alpha *= p; dx -= (1f - p) * 0.25f }
            "slide-right", "slide r", "wipe r" -> { alpha *= p; dx += (1f - p) * 0.25f }
            "slide-up", "slide u" -> { alpha *= p; dy -= (1f - p) * 0.25f }
            "slide-down", "slide d" -> { alpha *= p; dy += (1f - p) * 0.25f }
            "spin", "flip x", "flip y" -> { alpha *= p; scaleMul *= 0.5f + 0.5f * p }
            "glitch" -> { alpha *= if (p < 0.5f) p * 1.4f else p; dx -= if (p < 0.4f) 0.04f else 0f }
        }
    }
    var dRot = 0f
    val animId = clip.anim.lowercase().trim()
    if (animId.isNotEmpty() && animId != "none") {
        val dur = clip.durationMs.coerceAtLeast(200L).toFloat()
        val entryDur = (dur * 0.35f).coerceIn(180f, 900f)
        val p = (localMs / entryDur).coerceIn(0f, 1f)
        val easeOut = 1f - (1f - p) * (1f - p) * (1f - p)
        val u = (localMs / dur).coerceIn(0f, 1f)
        when (animId) {
            "fade" -> alpha *= easeOut
            "pop" -> {
                alpha *= p.coerceIn(0f, 1f)
                val overshoot = if (p < 0.7f) (p / 0.7f) * 1.15f else 1.15f - ((p - 0.7f) / 0.3f) * 0.15f
                scaleMul *= overshoot.coerceAtLeast(0.1f)
            }
            "slide-up" -> { alpha *= easeOut; dy += (1f - easeOut) * 0.18f }
            "slide-down" -> { alpha *= easeOut; dy -= (1f - easeOut) * 0.18f }
            "slide-left" -> { alpha *= easeOut; dx += (1f - easeOut) * 0.22f }
            "slide-right" -> { alpha *= easeOut; dx -= (1f - easeOut) * 0.22f }
            "zoom-in" -> { alpha *= easeOut; scaleMul *= 0.65f + 0.35f * easeOut }
            "zoom-out" -> { alpha *= easeOut; scaleMul *= 1.35f - 0.35f * easeOut }
            "spin" -> { alpha *= easeOut; scaleMul *= 0.6f + 0.4f * easeOut; dRot += (1f - easeOut) * -180f }
            "bounce" -> {
                alpha *= easeOut
                dy -= abs(sin(p * PI.toFloat() * 2.5f)) * (1f - p) * 0.14f
            }
            "pulse" -> scaleMul *= 1f + sin(u * PI.toFloat() * 4f) * 0.08f
            "tilt-in" -> { alpha *= easeOut; dRot += (1f - easeOut) * 18f; scaleMul *= 0.85f + 0.15f * easeOut }
            "glitch" -> if (p < 0.55f) {
                dx += if ((localMs / 45L) % 2L == 0L) 0.03f else -0.03f
                alpha *= if ((localMs / 60L) % 2L == 0L) 0.75f else 1f
            }
        }
    }
    return TransitionEnvelope(alpha = alpha.coerceIn(0f, 1f), scaleMul = scaleMul, dx = dx, dy = dy, dRot = dRot)
}

@OptIn(UnstableApi::class)
object EffectsFactory {

    /** Full GPU color cube + crop + transform for one video clip (no resize). */
    fun clipVideoEffects(clip: Clip): List<Effect> {
        val out = mutableListOf<Effect>()
        if (!LutBitmap.isIdentity(
                clip.lut,
                clip.brightness,
                clip.contrast,
                clip.saturation,
                clip.hue,
                clip.temperature,
                clip.tint,
                clip.fxPreset
            )
        ) {
            out.add(
                SingleColorLut.createFromCube(
                    LutBitmap.cube(
                        clip.lut,
                        clip.brightness,
                        clip.contrast,
                        clip.saturation,
                        clip.hue,
                        clip.temperature,
                        clip.tint,
                        clip.fxPreset
                    )
                )
            )
        }
        if (VideoFxShader.isActive(clip)) {
            out.add(VideoFxShader.fromClip(clip))
        }
        if (clip.cropT > 0f || clip.cropB > 0f || clip.cropL > 0f || clip.cropR > 0f) {
            out.add(
                Crop(
                    -1f + 2f * clip.cropL / 100f,
                    1f - 2f * clip.cropR / 100f,
                    -1f + 2f * clip.cropB / 100f,
                    1f - 2f * clip.cropT / 100f
                )
            )
        }
        val sx = clip.scale * (if (clip.flipH) -1f else 1f)
        val sy = clip.scale * (if (clip.flipV) -1f else 1f)
        if (sx != 1f || sy != 1f || clip.rotation != 0f) {
            out.add(
                ScaleAndRotateTransformation.Builder()
                    .setScale(sx, sy)
                    .setRotationDegrees(-clip.rotation)
                    .build()
            )
        }
        if (abs(clip.tiltX) > 0.5f || abs(clip.tiltY) > 0.5f) {
            val rx = (clip.tiltX.coerceIn(-60f, 60f) * PI / 180.0).toFloat()
            val ry = (clip.tiltY.coerceIn(-60f, 60f) * PI / 180.0).toFloat()
            val tiltMatrix = Matrix().apply {
                postScale(cos(ry).coerceAtLeast(0.25f), cos(rx).coerceAtLeast(0.25f))
                postSkew(
                    (tan(ry) * 0.25f).coerceIn(-0.45f, 0.45f),
                    (tan(rx) * 0.25f).coerceIn(-0.45f, 0.45f)
                )
            }
            out.add(MatrixTransformation { tiltMatrix })
        }
        val tInBase = clip.transitionIn.lowercase().let { if (it == "none") "" else Catalogs.findTransition(it)?.base ?: it }
        val tOutBase = clip.transitionOut.lowercase().let { if (it == "none") "" else Catalogs.findTransition(it)?.base ?: it }
        val hasMotionTrans = listOf(tInBase, tOutBase).any {
            it in setOf("zoom", "zoom in", "zoom out", "pop", "iris", "slide-left", "slide l", "slide-right", "slide r", "slide-up", "slide u", "slide-down", "slide d", "wipe l", "wipe r", "push", "whip", "spin", "flip x", "flip y", "glitch")
        }
        if (hasMotionTrans && clip.durationMs > 0L) {
            val clipDurMs = clip.durationMs
            val tDur = clip.transitionDurMs.coerceIn(80L, (clipDurMs / 2L).coerceAtLeast(80L)).toFloat()
            out.add(MatrixTransformation { timeUs ->
                val localMs = (timeUs / 1000L).coerceIn(0L, clipDurMs)
                val remMs = (clipDurMs - localMs).coerceAtLeast(0L)
                val m = Matrix()
                var sc = 1f
                var tx = 0f
                var ty = 0f
                var rot = 0f
                if (tInBase.isNotEmpty() && localMs < tDur) {
                    val p = (localMs / tDur).coerceIn(0f, 1f)
                    when (tInBase) {
                        "zoom", "zoom in", "pop", "iris" -> sc *= 0.82f + 0.18f * p
                        "zoom out" -> sc *= 1.18f - 0.18f * p
                        "slide-left", "slide l", "wipe l", "push", "whip" -> tx += (1f - p) * 0.25f
                        "slide-right", "slide r", "wipe r" -> tx -= (1f - p) * 0.25f
                        "slide-up", "slide u" -> ty += (1f - p) * 0.25f
                        "slide-down", "slide d" -> ty -= (1f - p) * 0.25f
                        "spin", "flip x", "flip y" -> { sc *= 0.7f + 0.3f * p; rot += (1f - p) * 18f }
                        "glitch" -> if (p < 0.45f) tx += if ((localMs / 40L) % 2L == 0L) 0.04f else -0.04f
                    }
                }
                if (tOutBase.isNotEmpty() && remMs < tDur) {
                    val p = (remMs / tDur).coerceIn(0f, 1f)
                    when (tOutBase) {
                        "zoom", "zoom in", "pop", "iris" -> sc *= 0.82f + 0.18f * p
                        "zoom out" -> sc *= 1.18f - 0.18f * p
                        "slide-left", "slide l", "wipe l", "push", "whip" -> tx -= (1f - p) * 0.25f
                        "slide-right", "slide r", "wipe r" -> tx += (1f - p) * 0.25f
                        "slide-up", "slide u" -> ty -= (1f - p) * 0.25f
                        "slide-down", "slide d" -> ty += (1f - p) * 0.25f
                        "spin", "flip x", "flip y" -> { sc *= 0.7f + 0.3f * p; rot -= (1f - p) * 18f }
                        "glitch" -> if (p < 0.45f) tx -= if ((remMs / 40L) % 2L == 0L) 0.04f else -0.04f
                    }
                }
                if (sc != 1f) m.postScale(sc, sc)
                if (rot != 0f) m.postRotate(rot)
                if (tx != 0f || ty != 0f) m.postTranslate(tx, ty)
                m
            })
        }
        return out
    }

    /** Composition-level overlays: every visible TEXT / SHAPE / IMAGE clip. */
    fun overlayEffects(context: Context, project: Project, videoW: Int, videoH: Int): List<Effect> {
        val visibleTracks = project.tracks.filter { it.visible }.map { it.id }.toSet()
        val order = project.tracks.withIndex().associate { (i, t) -> t.id to i }
        val overlays: List<TextureOverlay> = project.clips
            .filter { it.kind in setOf(ClipKind.TEXT, ClipKind.SHAPE, ClipKind.IMAGE) && it.trackId in visibleTracks }
            .sortedWith(compareBy({ order[it.trackId] ?: 0 }, { it.startMs }))
            .map { ClipOverlay(context, it, videoW, videoH) }
        return if (overlays.isEmpty()) emptyList() else listOf(OverlayEffect(ImmutableList.copyOf(overlays)))
    }

    fun resize(height: Int): Effect = Presentation.createForHeight(height.coerceIn(240, 2160))

    /**
     * One overlay clip across the whole composition. Outside its timeline window
     * the overlay is fully transparent; inside it follows keyframe interpolation
     * PLUS transitionIn / transitionOut envelopes (fade, zoom, pop, slide-*).
     */
    private class ClipOverlay(
        private val context: Context,
        private val clip: Clip,
        private val videoW: Int,
        private val videoH: Int
    ) : BitmapOverlay() {

        private val bitmap: Bitmap by lazy {
            OverlayBitmaps.render(context, clip, videoW, videoH) ?: OverlayBitmaps.transparent()
        }

        override fun getBitmap(presentationTimeUs: Long): Bitmap = bitmap

        override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
            val ms = presentationTimeUs / 1000L
            val active = ms >= clip.startMs && ms < clip.endMs
            if (!active) {
            return StaticOverlaySettings.Builder().setAlphaScale(0f).build()
            }
            val localMs = (ms - clip.startMs).coerceAtLeast(0L)
            val remMs = (clip.endMs - ms).coerceAtLeast(0L)
            val localSec = localMs / 1000f
            val xf = interpolate(clip, localSec)

            val env = overlayTransitionEnvelope(clip, localMs, remMs)
            val alpha = xf.opacity * env.alpha
            val finalScale = (xf.scale * env.scaleMul).coerceAtLeast(0.01f)
            val sx = finalScale * (if (clip.flipH) -1f else 1f)
            val sy = finalScale * (if (clip.flipV) -1f else 1f)
            return StaticOverlaySettings.Builder()
                .setAlphaScale(alpha.coerceIn(0f, 1f))
                .setBackgroundFrameAnchor(
                    ((xf.x + env.dx) * 2f).coerceIn(-1f, 1f),
                    (-(xf.y + env.dy) * 2f).coerceIn(-1f, 1f)
                )
                .setOverlayFrameAnchor(0f, 0f)
                .setScale(sx, sy)
                .setRotationDegrees(-(xf.rotation + env.dRot))
                .build()
        }
    }
}
