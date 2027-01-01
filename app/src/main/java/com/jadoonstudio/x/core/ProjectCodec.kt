package com.jadoonstudio.x.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * Project ⇄ JSON codec (v2).
 *
 * Backward-compatible with v1 project JSONs: any missing field safely falls back
 * to the exact defaults declared in Models.kt so old saves open without crashing.
 */
object ProjectCodec {

    private const val SCHEMA_VERSION = 2

    fun encode(p: Project): String {
        val root = JSONObject()
        root.put("v", SCHEMA_VERSION)
        root.put("id", p.id)
        root.put("name", p.name)
        root.put("ratioW", p.ratioW)
        root.put("ratioH", p.ratioH)
        root.put("fps", p.fps)
        root.put("bgHex", p.bgHex)
        root.put("snapEnabled", p.snapEnabled)
        root.put("createdAt", p.createdAt)
        root.put("meta", JSONObject(p.meta as Map<*, *>))
        root.put("tracks", JSONArray().apply {
            p.tracks.forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id)
                    put("name", t.name)
                    put("audio", t.isAudio)
                    put("visible", t.visible)
                    put("locked", t.locked)
                })
            }
        })
        root.put("markers", JSONArray().apply {
            p.markers.forEach { m ->
                put(JSONObject().apply {
                    put("id", m.id)
                    put("timeMs", m.timeMs)
                    put("label", m.label)
                    put("colorHex", m.colorHex)
                })
            }
        })
        root.put("clips", JSONArray().apply { p.clips.forEach { c -> put(encodeClip(c)) } })
        return root.toString()
    }

    private fun encodeClip(c: Clip): JSONObject = JSONObject().apply {
        put("id", c.id)
        put("trackId", c.trackId)
        put("kind", c.kind.name)
        put("name", c.name)
        put("uri", c.uri ?: JSONObject.NULL)
        put("startMs", c.startMs)
        put("durationMs", c.durationMs)
        put("sourceOffsetMs", c.sourceOffsetMs)
        put("speed", c.speed.toDouble())
        put("volume", c.volume.toDouble())
        put("muted", c.muted)

        // Audio pro controls
        put("pan", c.pan.toDouble())
        put("fadeInMs", c.fadeInMs)
        put("fadeOutMs", c.fadeOutMs)
        put("eqLow", c.eqLow.toDouble())
        put("eqMid", c.eqMid.toDouble())
        put("eqHigh", c.eqHigh.toDouble())
        put("audioPreset", c.audioPreset)
        put("isolateMode", c.isolateMode)
        put("sfxPreset", c.sfxPreset)

        // Text pro controls
        put("text", c.text)
        put("textColorHex", c.textColorHex)
        put("bgColorHex", c.bgColorHex)
        put("fontSizeSp", c.fontSizeSp.toDouble())
        put("fontFamily", c.fontFamily)
        put("fontWeight", c.fontWeight)
        put("bold", c.bold)
        put("italic", c.italic)
        put("textAlign", c.textAlign)
        put("letterSpacing", c.letterSpacing.toDouble())
        put("lineHeight", c.lineHeight.toDouble())
        put("shadowBlur", c.shadowBlur.toDouble())
        put("glowBlur", c.glowBlur.toDouble())
        put("glowColorHex", c.glowColorHex)
        put("strokeWidth", c.strokeWidth.toDouble())
        put("strokeColorHex", c.strokeColorHex)

        // Shape / mask / blend
        put("shapeType", c.shapeType)
        put("shapeColorHex", c.shapeColorHex)
        put("blendMode", c.blendMode)
        put("mask", c.mask)
        put("maskFeather", c.maskFeather.toDouble())
        put("cornerRadius", c.cornerRadius.toDouble())

        // Crop
        put("cropT", c.cropT.toDouble())
        put("cropB", c.cropB.toDouble())
        put("cropL", c.cropL.toDouble())
        put("cropR", c.cropR.toDouble())

        // Color & VFX
        put("lut", c.lut)
        put("brightness", c.brightness.toDouble())
        put("contrast", c.contrast.toDouble())
        put("saturation", c.saturation.toDouble())
        put("hue", c.hue.toDouble())
        put("blur", c.blur.toDouble())
        put("vignette", c.vignette.toDouble())
        put("sharpen", c.sharpen.toDouble())
        put("grain", c.grain.toDouble())
        put("temperature", c.temperature.toDouble())
        put("tint", c.tint.toDouble())
        put("fxPreset", c.fxPreset)

        // Chroma key
        put("chromaEnabled", c.chromaEnabled)
        put("chromaHex", c.chromaHex)
        put("chromaTolerance", c.chromaTolerance.toDouble())
        put("chromaFeather", c.chromaFeather.toDouble())
        put("chromaSpill", c.chromaSpill.toDouble())

        // Transitions & animation
        put("transitionIn", c.transitionIn)
        put("transitionOut", c.transitionOut)
        put("transitionDurMs", c.transitionDurMs)
        put("anim", c.anim)

        // Transform
        put("scale", c.scale.toDouble())
        put("offsetX", c.offsetX.toDouble())
        put("offsetY", c.offsetY.toDouble())
        put("rotation", c.rotation.toDouble())
        put("opacity", c.opacity.toDouble())
        put("flipH", c.flipH)
        put("flipV", c.flipV)
        put("tiltX", c.tiltX.toDouble())
        put("tiltY", c.tiltY.toDouble())

        // Grouping & keyframes
        put("groupId", c.groupId ?: JSONObject.NULL)
        put("isCaption", c.isCaption)
        put("kfCurve", JSONArray(c.kfCurve))
        put("kfs", JSONArray().apply {
            c.kfs.forEach { k ->
                put(JSONObject().apply {
                    put("t", k.timeSec.toDouble())
                    put("x", k.x.toDouble())
                    put("y", k.y.toDouble())
                    put("s", k.scale.toDouble())
                    put("r", k.rotation.toDouble())
                    put("o", k.opacity.toDouble())
                })
            }
        })
    }

    fun decode(json: String): Project {
        val root = JSONObject(json)
        val tracks = mutableListOf<Track>()
        val ta = root.optJSONArray("tracks") ?: JSONArray()
        for (i in 0 until ta.length()) {
            val t = ta.getJSONObject(i)
            val id = t.getString("id")
            tracks.add(
                Track(
                    id = id,
                    name = t.optString("name", id),
                    isAudio = t.optBoolean("audio", false),
                    visible = t.optBoolean("visible", true),
                    locked = t.optBoolean("locked", false)
                )
            )
        }
        val markers = mutableListOf<TimelineMarker>()
        val ma = root.optJSONArray("markers") ?: JSONArray()
        for (i in 0 until ma.length()) {
            val m = ma.getJSONObject(i)
            markers.add(
                TimelineMarker(
                    id = m.optString("id", java.util.UUID.randomUUID().toString()),
                    timeMs = m.optLong("timeMs", 0L),
                    label = m.optString("label", "Marker"),
                    colorHex = m.optString("colorHex", "#D6BCFF")
                )
            )
        }
        val clips = mutableListOf<Clip>()
        val ca = root.optJSONArray("clips") ?: JSONArray()
        for (i in 0 until ca.length()) clips.add(decodeClip(ca.getJSONObject(i)))
        val meta = mutableMapOf<String, String>()
        root.optJSONObject("meta")?.let { m -> m.keys().forEach { k -> meta[k] = m.optString(k) } }

        return Project(
            id = root.optString("id", java.util.UUID.randomUUID().toString()),
            name = root.optString("name", "Untitled"),
            ratioW = root.optInt("ratioW", 16),
            ratioH = root.optInt("ratioH", 9),
            fps = root.optInt("fps", 30).coerceIn(12, 120),
            bgHex = root.optString("bgHex", "#090412"),
            snapEnabled = root.optBoolean("snapEnabled", true),
            tracks = if (tracks.isEmpty()) defaultTracks() else tracks,
            clips = clips,
            markers = markers,
            meta = meta,
            createdAt = root.optLong("createdAt", System.currentTimeMillis())
        )
    }

    private fun decodeClip(o: JSONObject): Clip {
        val kfs = mutableListOf<Keyframe>()
        o.optJSONArray("kfs")?.let { a ->
            for (i in 0 until a.length()) {
                val k = a.getJSONObject(i)
                kfs.add(
                    Keyframe(
                        timeSec = k.optDouble("t", 0.0).toFloat(),
                        x = k.optDouble("x", 0.0).toFloat(),
                        y = k.optDouble("y", 0.0).toFloat(),
                        scale = k.optDouble("s", 1.0).toFloat(),
                        rotation = k.optDouble("r", 0.0).toFloat(),
                        opacity = k.optDouble("o", 1.0).toFloat()
                    )
                )
            }
        }
        val curve = mutableListOf<Float>()
        o.optJSONArray("kfCurve")?.let { a ->
            for (i in 0 until a.length()) curve.add(a.optDouble(i, 0.5).toFloat())
        }
        return Clip(
            id = o.optString("id", java.util.UUID.randomUUID().toString()),
            trackId = o.getString("trackId"),
            kind = runCatching { ClipKind.valueOf(o.getString("kind")) }.getOrElse { ClipKind.TEXT },
            name = o.optString("name", "clip"),
            uri = if (o.isNull("uri")) null else o.optString("uri").ifBlank { null },
            startMs = o.optLong("startMs", 0L),
            durationMs = o.optLong("durationMs", 4000L),
            sourceOffsetMs = o.optLong("sourceOffsetMs", 0L),
            speed = o.optDouble("speed", 1.0).toFloat(),
            volume = o.optDouble("volume", 1.0).toFloat(),
            muted = o.optBoolean("muted", false),

            // Audio pro controls
            pan = o.optDouble("pan", 0.0).toFloat(),
            fadeInMs = o.optLong("fadeInMs", 0L),
            fadeOutMs = o.optLong("fadeOutMs", 0L),
            eqLow = o.optDouble("eqLow", 0.0).toFloat(),
            eqMid = o.optDouble("eqMid", 0.0).toFloat(),
            eqHigh = o.optDouble("eqHigh", 0.0).toFloat(),
            audioPreset = o.optString("audioPreset", "flat"),
            isolateMode = o.optString("isolateMode", "flat"),
            sfxPreset = o.optString("sfxPreset", ""),

            // Text pro controls
            text = o.optString("text", ""),
            textColorHex = o.optString("textColorHex", "#FFFFFF"),
            bgColorHex = o.optString("bgColorHex", ""),
            fontSizeSp = o.optDouble("fontSizeSp", 26.0).toFloat(),
            fontFamily = o.optString("fontFamily", "Inter"),
            fontWeight = o.optInt("fontWeight", 700),
            bold = o.optBoolean("bold", false),
            italic = o.optBoolean("italic", false),
            textAlign = o.optString("textAlign", "center"),
            letterSpacing = o.optDouble("letterSpacing", 0.0).toFloat(),
            lineHeight = o.optDouble("lineHeight", 1.2).toFloat(),
            shadowBlur = o.optDouble("shadowBlur", 0.0).toFloat(),
            glowBlur = o.optDouble("glowBlur", 0.0).toFloat(),
            glowColorHex = o.optString("glowColorHex", "#9B5CFF"),
            strokeWidth = o.optDouble("strokeWidth", 0.0).toFloat(),
            strokeColorHex = o.optString("strokeColorHex", "#000000"),

            // Shape / mask / blend
            shapeType = o.optString("shapeType", "rect"),
            shapeColorHex = o.optString("shapeColorHex", "#9B5CFF"),
            blendMode = o.optString("blendMode", "source-over"),
            mask = o.optString("mask", "none"),
            maskFeather = o.optDouble("maskFeather", 0.0).toFloat(),
            cornerRadius = o.optDouble("cornerRadius", 0.0).toFloat(),

            // Crop
            cropT = o.optDouble("cropT", 0.0).toFloat(),
            cropB = o.optDouble("cropB", 0.0).toFloat(),
            cropL = o.optDouble("cropL", 0.0).toFloat(),
            cropR = o.optDouble("cropR", 0.0).toFloat(),

            // Color & VFX
            lut = o.optString("lut", "none"),
            brightness = o.optDouble("brightness", 1.0).toFloat(),
            contrast = o.optDouble("contrast", 1.0).toFloat(),
            saturation = o.optDouble("saturation", 1.0).toFloat(),
            hue = o.optDouble("hue", 0.0).toFloat(),
            blur = o.optDouble("blur", 0.0).toFloat(),
            vignette = o.optDouble("vignette", 0.0).toFloat(),
            sharpen = o.optDouble("sharpen", 0.0).toFloat(),
            grain = o.optDouble("grain", 0.0).toFloat(),
            temperature = o.optDouble("temperature", 0.0).toFloat(),
            tint = o.optDouble("tint", 0.0).toFloat(),
            fxPreset = o.optString("fxPreset", "none"),

            // Chroma key
            chromaEnabled = o.optBoolean("chromaEnabled", false),
            chromaHex = o.optString("chromaHex", "#00FF00"),
            chromaTolerance = o.optDouble("chromaTolerance", 38.0).toFloat(),
            chromaFeather = o.optDouble("chromaFeather", 12.0).toFloat(),
            chromaSpill = o.optDouble("chromaSpill", 35.0).toFloat(),

            // Transitions & animation
            transitionIn = o.optString("transitionIn", "none"),
            transitionOut = o.optString("transitionOut", "none"),
            transitionDurMs = o.optLong("transitionDurMs", 500L),
            anim = o.optString("anim", "none"),

            // Transform
            scale = o.optDouble("scale", 1.0).toFloat(),
            offsetX = o.optDouble("offsetX", 0.0).toFloat(),
            offsetY = o.optDouble("offsetY", 0.0).toFloat(),
            rotation = o.optDouble("rotation", 0.0).toFloat(),
            opacity = o.optDouble("opacity", 1.0).toFloat(),
            flipH = o.optBoolean("flipH", false),
            flipV = o.optBoolean("flipV", false),
            tiltX = o.optDouble("tiltX", 0.0).toFloat(),
            tiltY = o.optDouble("tiltY", 0.0).toFloat(),

            // Grouping & keyframes
            groupId = if (o.isNull("groupId")) null else o.optString("groupId").ifBlank { null },
            isCaption = o.optBoolean("isCaption", false),
            kfCurve = if (curve.size == 4) curve else listOf(0.42f, 0f, 0.58f, 1f),
            kfs = kfs
        )
    }

    fun encodeMacros(macros: Map<String, List<String>>): String {
        val root = JSONObject()
        macros.forEach { (name, lines) -> root.put(name, JSONArray(lines)) }
        return root.toString()
    }

    fun decodeMacros(json: String): Map<String, List<String>> {
        val root = JSONObject(json)
        val out = mutableMapOf<String, List<String>>()
        root.keys().forEach { name ->
            val a = root.optJSONArray(name) ?: return@forEach
            out[name] = (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }
        }
        return out
    }
}

