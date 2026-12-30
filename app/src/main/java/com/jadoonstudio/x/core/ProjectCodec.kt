package com.jadoonstudio.x.core

import org.json.JSONArray
import org.json.JSONObject

/** Project ⇄ JSON. org.json ships with Android; unit tests use the same API. */
object ProjectCodec {

    fun encode(p: Project): String {
        val root = JSONObject()
        root.put("v", 1)
        root.put("id", p.id)
        root.put("name", p.name)
        root.put("ratioW", p.ratioW)
        root.put("ratioH", p.ratioH)
        root.put("createdAt", p.createdAt)
        root.put("meta", JSONObject(p.meta as Map<*, *>))
        root.put("tracks", JSONArray().apply {
            p.tracks.forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id); put("name", t.name)
                    put("audio", t.isAudio); put("visible", t.visible); put("locked", t.locked)
                })
            }
        })
        root.put("clips", JSONArray().apply { p.clips.forEach { c -> put(encodeClip(c)) } })
        return root.toString()
    }

    private fun encodeClip(c: Clip): JSONObject = JSONObject().apply {
        put("id", c.id); put("trackId", c.trackId); put("kind", c.kind.name)
        put("name", c.name); put("uri", c.uri ?: JSONObject.NULL)
        put("startMs", c.startMs); put("durationMs", c.durationMs)
        put("sourceOffsetMs", c.sourceOffsetMs); put("speed", c.speed.toDouble())
        put("volume", c.volume.toDouble()); put("muted", c.muted)
        put("text", c.text); put("textColorHex", c.textColorHex); put("bgColorHex", c.bgColorHex)
        put("fontSizeSp", c.fontSizeSp.toDouble()); put("bold", c.bold)
        put("shapeColorHex", c.shapeColorHex)
        put("cropT", c.cropT.toDouble()); put("cropB", c.cropB.toDouble())
        put("cropL", c.cropL.toDouble()); put("cropR", c.cropR.toDouble())
        put("lut", c.lut); put("brightness", c.brightness.toDouble())
        put("contrast", c.contrast.toDouble()); put("saturation", c.saturation.toDouble())
        put("scale", c.scale.toDouble()); put("offsetX", c.offsetX.toDouble())
        put("offsetY", c.offsetY.toDouble()); put("rotation", c.rotation.toDouble())
        put("opacity", c.opacity.toDouble()); put("flipH", c.flipH); put("flipV", c.flipV)
        put("kfCurve", JSONArray(c.kfCurve))
        put("kfs", JSONArray().apply {
            c.kfs.forEach { k ->
                put(JSONObject().apply {
                    put("t", k.timeSec.toDouble()); put("x", k.x.toDouble()); put("y", k.y.toDouble())
                    put("s", k.scale.toDouble()); put("r", k.rotation.toDouble()); put("o", k.opacity.toDouble())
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
            tracks.add(Track(t.getString("id"), t.optString("name", t.getString("id")), t.optBoolean("audio", false), t.optBoolean("visible", true), t.optBoolean("locked", false)))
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
            tracks = if (tracks.isEmpty()) defaultTracks() else tracks,
            clips = clips,
            meta = meta,
            createdAt = root.optLong("createdAt", System.currentTimeMillis())
        )
    }

    private fun decodeClip(o: JSONObject): Clip {
        val kfs = mutableListOf<Keyframe>()
        o.optJSONArray("kfs")?.let { a ->
            for (i in 0 until a.length()) {
                val k = a.getJSONObject(i)
                kfs.add(Keyframe(k.optDouble("t", 0.0).toFloat(), k.optDouble("x", 0.0).toFloat(), k.optDouble("y", 0.0).toFloat(), k.optDouble("s", 1.0).toFloat(), k.optDouble("r", 0.0).toFloat(), k.optDouble("o", 1.0).toFloat()))
            }
        }
        val curve = mutableListOf<Float>()
        o.optJSONArray("kfCurve")?.let { a -> for (i in 0 until a.length()) curve.add(a.optDouble(i, 0.5).toFloat()) }
        return Clip(
            id = o.optString("id", java.util.UUID.randomUUID().toString()),
            trackId = o.getString("trackId"),
            kind = runCatching { ClipKind.valueOf(o.getString("kind")) }.getOrElse { ClipKind.TEXT },
            name = o.optString("name", "clip"),
            uri = if (o.isNull("uri")) null else o.optString("uri").ifBlank { null },
            startMs = o.optLong("startMs", 0),
            durationMs = o.optLong("durationMs", 4000),
            sourceOffsetMs = o.optLong("sourceOffsetMs", 0),
            speed = o.optDouble("speed", 1.0).toFloat(),
            volume = o.optDouble("volume", 1.0).toFloat(),
            muted = o.optBoolean("muted", false),
            text = o.optString("text", ""),
            textColorHex = o.optString("textColorHex", "#FFFFFF"),
            bgColorHex = o.optString("bgColorHex", ""),
            fontSizeSp = o.optDouble("fontSizeSp", 26.0).toFloat(),
            bold = o.optBoolean("bold", false),
            shapeColorHex = o.optString("shapeColorHex", "#22D3EE"),
            cropT = o.optDouble("cropT", 0.0).toFloat(),
            cropB = o.optDouble("cropB", 0.0).toFloat(),
            cropL = o.optDouble("cropL", 0.0).toFloat(),
            cropR = o.optDouble("cropR", 0.0).toFloat(),
            lut = o.optString("lut", "none"),
            brightness = o.optDouble("brightness", 1.0).toFloat(),
            contrast = o.optDouble("contrast", 1.0).toFloat(),
            saturation = o.optDouble("saturation", 1.0).toFloat(),
            scale = o.optDouble("scale", 1.0).toFloat(),
            offsetX = o.optDouble("offsetX", 0.0).toFloat(),
            offsetY = o.optDouble("offsetY", 0.0).toFloat(),
            rotation = o.optDouble("rotation", 0.0).toFloat(),
            opacity = o.optDouble("opacity", 1.0).toFloat(),
            flipH = o.optBoolean("flipH", false),
            flipV = o.optBoolean("flipV", false),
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
