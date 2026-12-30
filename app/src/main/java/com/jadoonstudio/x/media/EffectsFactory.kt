package com.jadoonstudio.x.media

import android.content.Context
import android.graphics.Bitmap
import androidx.media3.common.Effect
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Crop
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.SingleColorLut
import com.jadoonstudio.x.core.Clip
import com.jadoonstudio.x.core.ClipKind
import com.jadoonstudio.x.core.Project
import com.jadoonstudio.x.core.interpolate

/**
 * Builds REAL Media3 effects from clip state. The same clip effects are
 * attached to ExoPlayer (preview) and to Transformer items (export), so
 * color / crop / transform agree between what you see and what you get.
 *
 * Rotation convention: Clip.rotation is clockwise degrees (Compose style);
 * Media3 rotates counterclockwise, so it is negated here.
 */
object EffectsFactory {

    /** Color + geometry for one video clip (no resize). */
    fun clipVideoEffects(clip: Clip): List<Effect> {
        val out = mutableListOf<Effect>()
        if (!LutBitmap.isIdentity(clip.lut, clip.brightness, clip.contrast, clip.saturation)) {
            out.add(
                SingleColorLut.createFromCube(
                    LutBitmap.cube(clip.lut, clip.brightness, clip.contrast, clip.saturation)
                )
            )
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
        return out
    }

    /** Composition-level overlays: every visible TEXT/SHAPE/IMAGE clip. */
    fun overlayEffects(context: Context, project: Project, videoW: Int, videoH: Int): List<Effect> {
        val visibleTracks = project.tracks.filter { it.visible }.map { it.id }.toSet()
        val order = project.tracks.withIndex().associate { (i, t) -> t.id to i }
        return project.clips
            .filter { it.kind in setOf(ClipKind.TEXT, ClipKind.SHAPE, ClipKind.IMAGE) && it.trackId in visibleTracks }
            .sortedWith(compareBy({ order[it.trackId] ?: 0 }, { it.startMs }))
            .map { ClipOverlay(context, it, videoW, videoH) }
    }

    fun resize(height: Int): Effect = Presentation.createForHeight(height.coerceIn(240, 2160))

    /**
     * One overlay clip across the whole composition. Outside its timeline
     * window the overlay is fully transparent (alpha 0), inside it follows
     * the same keyframe interpolation the preview uses.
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
            val localSec = ((ms - clip.startMs) / 1000f).coerceAtLeast(0f)
            val xf = interpolate(clip, localSec)
            return OverlaySettings.Builder()
                .setAlphaScale(if (active) xf.opacity.coerceIn(0f, 1f) else 0f)
                .setBackgroundFrameAnchor(
                    (xf.x * 2f).coerceIn(-1f, 1f),
                    (-xf.y * 2f).coerceIn(-1f, 1f)
                )
                .setOverlayFrameAnchor(0f, 0f)
                .setScale(xf.scale.coerceAtLeast(0.01f), xf.scale.coerceAtLeast(0.01f))
                .setRotationDegrees(-xf.rotation)
                .build()
        }
    }
}
