package com.jadoonstudio.x.media

import android.content.Context
import android.graphics.Color
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.jadoonstudio.x.core.Clip

/**
 * Custom Media3 GLSL ES 2.0 fragment shader for raw VIDEO tracks (Phase 7).
 * Applies spatial & keying effects identically in BOTH live ExoPlayer preview
 * and hardware Media3 Transformer export:
 *  - Gaussian-style 9-tap blur (`clip.blur`)
 *  - 4-neighbor sharpen (`clip.sharpen`)
 *  - Smooth radial vignette (`clip.vignette`)
 *  - Procedural film grain (`clip.grain`)
 *  - Chroma key / green screen with tolerance, feather & spill suppression
 *  - Stylized blend grading curves (`multiply`, `screen`, `overlay`, `soft-light`, `hard-light`)
 */
@OptIn(UnstableApi::class)
class VideoFxShader(
    private val blur: Float,
    private val vignette: Float,
    private val sharpen: Float,
    private val grain: Float,
    private val chromaEnabled: Boolean,
    private val chromaColorHex: String,
    private val chromaTolerance: Float,
    private val chromaFeather: Float,
    private val chromaSpill: Float,
    private val blendMode: String
) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return VideoFxShaderProgram(
            useHdr = useHdr,
            blur = blur,
            vignette = vignette,
            sharpen = sharpen,
            grain = grain,
            chromaEnabled = chromaEnabled,
            chromaColorHex = chromaColorHex,
            chromaTolerance = chromaTolerance,
            chromaFeather = chromaFeather,
            chromaSpill = chromaSpill,
            blendMode = blendMode
        )
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean =
        !isActiveValues(blur, vignette, sharpen, grain, chromaEnabled, blendMode)

    companion object {
        fun isActive(clip: Clip): Boolean = isActiveValues(
            clip.blur,
            clip.vignette,
            clip.sharpen,
            clip.grain,
            clip.chromaEnabled,
            clip.blendMode
        )

        private fun isActiveValues(
            blur: Float,
            vignette: Float,
            sharpen: Float,
            grain: Float,
            chromaEnabled: Boolean,
            blendMode: String
        ): Boolean {
            val bm = blendMode.trim().lowercase()
            val hasBlend = bm.isNotEmpty() && bm != "normal"
            return blur > 0.05f || vignette > 0.1f || sharpen > 0.1f || grain > 0.1f || chromaEnabled || hasBlend
        }

        fun fromClip(clip: Clip): VideoFxShader = VideoFxShader(
            blur = clip.blur.coerceIn(0f, 20f),
            vignette = clip.vignette.coerceIn(0f, 100f),
            sharpen = clip.sharpen.coerceIn(0f, 100f),
            grain = clip.grain.coerceIn(0f, 100f),
            chromaEnabled = clip.chromaEnabled,
            chromaColorHex = clip.chromaColorHex.ifBlank { "#00FF00" },
            chromaTolerance = clip.chromaTolerance.coerceIn(1f, 100f),
            chromaFeather = clip.chromaFeather.coerceIn(0f, 50f),
            chromaSpill = clip.chromaSpill.coerceIn(0f, 100f),
            blendMode = clip.blendMode.ifBlank { "normal" }
        )
    }
}

@OptIn(UnstableApi::class)
private class VideoFxShaderProgram(
    useHdr: Boolean,
    private val blur: Float,
    private val vignette: Float,
    private val sharpen: Float,
    private val grain: Float,
    private val chromaEnabled: Boolean,
    chromaColorHex: String,
    private val chromaTolerance: Float,
    private val chromaFeather: Float,
    private val chromaSpill: Float,
    blendMode: String
) : BaseGlShaderProgram(useHdr, /* inputTexturePoolCapacity= */ 1) {

    private val glProgram: GlProgram
    private val keyRgb: FloatArray
    private val blendId: Int
    private var texW = 1f
    private var texH = 1f

    init {
        val parsed = runCatching { Color.parseColor(chromaColorHex) }.getOrDefault(Color.GREEN)
        keyRgb = floatArrayOf(
            Color.red(parsed) / 255f,
            Color.green(parsed) / 255f,
            Color.blue(parsed) / 255f
        )
        blendId = when (blendMode.trim().lowercase()) {
            "multiply" -> 1
            "screen" -> 2
            "overlay" -> 3
            "soft-light", "softlight" -> 4
            "hard-light", "hardlight" -> 5
            else -> 0
        }
        try {
            glProgram = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER)
            glProgram.setBufferAttribute(
                "aFramePosition",
                GlUtil.getNormalizedCoordinateBounds(),
                GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
            )
            glProgram.setFloatsUniform("uTexTransformationMatrix", GlUtil.create4x4IdentityMatrix())
            glProgram.setFloatsUniform("uTransformationMatrix", GlUtil.create4x4IdentityMatrix())
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        texW = inputWidth.coerceAtLeast(1).toFloat()
        texH = inputHeight.coerceAtLeast(1).toFloat()
        return Size(inputWidth, inputHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            glProgram.use()
            glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, /* texUnitIndex= */ 0)
            glProgram.setFloatsUniform("uTexelSize", floatArrayOf(1f / texW, 1f / texH))
            glProgram.setFloatUniform("uBlur", blur)
            glProgram.setFloatUniform("uSharpen", sharpen / 100f)
            glProgram.setFloatUniform("uVignette", vignette / 100f)
            glProgram.setFloatUniform("uGrain", grain / 100f)
            glProgram.setFloatUniform("uTime", ((presentationTimeUs / 1000L) % 10000L) / 1000f)
            glProgram.setIntUniform("uChromaOn", if (chromaEnabled) 1 else 0)
            glProgram.setFloatsUniform("uChromaKey", keyRgb)
            glProgram.setFloatUniform("uChromaTol", chromaTolerance / 100f)
            glProgram.setFloatUniform("uChromaFeather", (chromaFeather / 100f).coerceAtLeast(0.01f))
            glProgram.setFloatUniform("uChromaSpill", chromaSpill / 100f)
            glProgram.setIntUniform("uBlendMode", blendId)
            glProgram.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e, presentationTimeUs)
        }
    }

    override fun release() {
        super.release()
        try {
            glProgram.delete()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec4 aFramePosition;
            uniform mat4 uTransformationMatrix;
            uniform mat4 uTexTransformationMatrix;
            varying vec2 vTexSamplingCoord;
            void main() {
                gl_Position = uTransformationMatrix * aFramePosition;
                vec4 texCoord = vec4(aFramePosition.xy * 0.5 + 0.5, 0.0, 1.0);
                vTexSamplingCoord = (uTexTransformationMatrix * texCoord).xy;
            }
        """

        private const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTexSampler;
            uniform vec2 uTexelSize;
            uniform float uBlur;
            uniform float uSharpen;
            uniform float uVignette;
            uniform float uGrain;
            uniform float uTime;
            uniform int uChromaOn;
            uniform vec3 uChromaKey;
            uniform float uChromaTol;
            uniform float uChromaFeather;
            uniform float uChromaSpill;
            uniform int uBlendMode;
            varying vec2 vTexSamplingCoord;

            float rand(vec2 co) {
                return fract(sin(dot(co.xy, vec2(12.9898, 78.233))) * 43758.5453);
            }

            void main() {
                vec2 uv = vTexSamplingCoord;
                vec4 base = texture2D(uTexSampler, uv);
                vec3 col = base.rgb;

                // 9-tap Gaussian-style blur
                if (uBlur > 0.05) {
                    vec2 stepUv = uTexelSize * (uBlur * 0.85);
                    vec3 acc = col * 0.25;
                    acc += texture2D(uTexSampler, uv + vec2(-stepUv.x, 0.0)).rgb * 0.125;
                    acc += texture2D(uTexSampler, uv + vec2(stepUv.x, 0.0)).rgb * 0.125;
                    acc += texture2D(uTexSampler, uv + vec2(0.0, -stepUv.y)).rgb * 0.125;
                    acc += texture2D(uTexSampler, uv + vec2(0.0, stepUv.y)).rgb * 0.125;
                    acc += texture2D(uTexSampler, uv + vec2(-stepUv.x, -stepUv.y)).rgb * 0.0625;
                    acc += texture2D(uTexSampler, uv + vec2(stepUv.x, -stepUv.y)).rgb * 0.0625;
                    acc += texture2D(uTexSampler, uv + vec2(-stepUv.x, stepUv.y)).rgb * 0.0625;
                    acc += texture2D(uTexSampler, uv + vec2(stepUv.x, stepUv.y)).rgb * 0.0625;
                    col = acc;
                }

                // 4-neighbor unsharp-style sharpen
                if (uSharpen > 0.001) {
                    vec3 n = texture2D(uTexSampler, uv + vec2(0.0, uTexelSize.y)).rgb;
                    vec3 s = texture2D(uTexSampler, uv - vec2(0.0, uTexelSize.y)).rgb;
                    vec3 e = texture2D(uTexSampler, uv + vec2(uTexelSize.x, 0.0)).rgb;
                    vec3 w = texture2D(uTexSampler, uv - vec2(uTexelSize.x, 0.0)).rgb;
                    vec3 lap = col * 4.0 - (n + s + e + w);
                    col = clamp(col + lap * (uSharpen * 0.65), 0.0, 1.0);
                }

                // Chroma key / green screen with spill suppression
                float alpha = base.a;
                if (uChromaOn == 1) {
                    float dist = distance(col, uChromaKey);
                    float mask = smoothstep(uChromaTol, uChromaTol + uChromaFeather, dist);
                    if (uChromaSpill > 0.001) {
                        float maxRb = max(col.r, col.b);
                        if (col.g > maxRb) {
                            col.g = mix(col.g, maxRb, uChromaSpill * (1.0 - mask * 0.5));
                        }
                    }
                    alpha *= mask;
                    col *= mask;
                }

                // Stylized blend grading curve
                if (uBlendMode == 1) {
                    col = col * col;
                } else if (uBlendMode == 2) {
                    col = 1.0 - (1.0 - col) * (1.0 - col);
                } else if (uBlendMode == 3) {
                    vec3 lo = 2.0 * col * col;
                    vec3 hi = 1.0 - 2.0 * (1.0 - col) * (1.0 - col);
                    col = mix(lo, hi, step(vec3(0.5), col));
                } else if (uBlendMode == 4) {
                    col = mix(col, sqrt(max(col, vec3(0.0))), 0.35);
                } else if (uBlendMode == 5) {
                    col = clamp((col - 0.5) * 1.35 + 0.5, 0.0, 1.0);
                }

                // Smooth radial vignette
                if (uVignette > 0.001) {
                    vec2 centered = uv - 0.5;
                    float vig = smoothstep(0.85, 0.25, length(centered) * (1.0 + uVignette * 0.9));
                    col *= mix(1.0, vig, uVignette);
                }

                // Procedural film grain
                if (uGrain > 0.001) {
                    float g = (rand(uv * 320.0 + uTime) - 0.5) * (uGrain * 0.22);
                    col = clamp(col + vec3(g), 0.0, 1.0);
                }

                gl_FragColor = vec4(col, alpha);
            }
        """
    }
}

