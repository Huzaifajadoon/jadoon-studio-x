package com.jadoonstudio.x.core

import java.util.UUID

enum class ClipKind { VIDEO, AUDIO, IMAGE, TEXT, SHAPE }

data class Keyframe(
    val timeSec: Float,
    val x: Float = 0f,
    val y: Float = 0f,
    val scale: Float = 1f,
    val rotation: Float = 0f,
    val opacity: Float = 1f
)

data class Xf(
    val x: Float,
    val y: Float,
    val scale: Float,
    val rotation: Float,
    val opacity: Float
)

data class TimelineMarker(
    val id: String = UUID.randomUUID().toString(),
    val timeMs: Long,
    val label: String = "Marker",
    val colorHex: String = "#D6BCFF"
)

/**
 * A clip on the timeline. [uri] is a plain String so the whole core stays
 * Android-free and unit-testable; the media layer converts to android.net.Uri.
 * All new pro fields carry safe defaults so existing call sites stay 100% valid.
 */
data class Clip(
    val id: String = UUID.randomUUID().toString(),
    val trackId: String,
    val kind: ClipKind,
    val name: String,
    val uri: String? = null,
    val proxyUri: String? = null,
    val startMs: Long = 0L,
    val durationMs: Long = 4000L,
    val sourceOffsetMs: Long = 0L,
    val speed: Float = 1f,
    val volume: Float = 1f,
    val muted: Boolean = false,
    // Audio pro controls
    val pan: Float = 0f,               // -100 (left) .. 100 (right)
    val fadeInMs: Long = 0L,
    val fadeOutMs: Long = 0L,
    val eqLow: Float = 0f,             // -12 .. +12 dB
    val eqMid: Float = 0f,             // -12 .. +12 dB
    val eqHigh: Float = 0f,            // -12 .. +12 dB
    val audioPreset: String = "flat",
    val isolateMode: String = "flat",  // flat | voice | music
    val sfxPreset: String = "",
    // Text pro controls
    val text: String = "",
    val textColorHex: String = "#FFFFFF",
    val bgColorHex: String = "",
    val fontSizeSp: Float = 26f,
    val fontFamily: String = "Inter",
    val fontWeight: Int = 700,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val textAlign: String = "center",  // left | center | right
    val letterSpacing: Float = 0f,
    val lineHeight: Float = 1.2f,
    val shadowBlur: Float = 0f,
    val glowBlur: Float = 0f,
    val glowColorHex: String = "#9B5CFF",
    val strokeWidth: Float = 0f,
    val strokeColorHex: String = "#000000",
    // Shape / mask / blend
    val shapeType: String = "rect",
    val shapeColorHex: String = "#9B5CFF",
    val blendMode: String = "source-over",
    val mask: String = "none",
    val maskFeather: Float = 0f,
    val cornerRadius: Float = 0f,
    // Crop
    val cropT: Float = 0f,
    val cropB: Float = 0f,
    val cropL: Float = 0f,
    val cropR: Float = 0f,
    // Color & VFX
    val lut: String = "none",
    val brightness: Float = 1f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    val hue: Float = 0f,               // -180 .. 180 deg
    val blur: Float = 0f,              // 0 .. 20 px
    val vignette: Float = 0f,          // 0 .. 100 %
    val sharpen: Float = 0f,           // 0 .. 100 %
    val grain: Float = 0f,             // 0 .. 100 %
    val temperature: Float = 0f,       // -100 .. 100
    val tint: Float = 0f,              // -100 .. 100
    val fxPreset: String = "none",
    // Chroma key (green/blue screen)
    val chromaEnabled: Boolean = false,
    val chromaHex: String = "#00FF00",
    val chromaTolerance: Float = 38f,
    val chromaFeather: Float = 12f,
    val chromaSpill: Float = 35f,
    // Transitions & animation
    val transitionIn: String = "none",
    val transitionOut: String = "none",
    val transitionDurMs: Long = 500L,
    val anim: String = "none",
    // Transform
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val rotation: Float = 0f,
    val opacity: Float = 1f,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val tiltX: Float = 0f,
    val tiltY: Float = 0f,
    // Grouping / keyframes
    val groupId: String? = null,
    val isCaption: Boolean = false,
    val kfCurve: List<Float> = listOf(0.42f, 0f, 0.58f, 1f),
    val kfs: List<Keyframe> = emptyList()
) {
    val endMs: Long get() = startMs + durationMs
    fun overlaps(a: Long, b: Long): Boolean = startMs < b && endMs > a
}

data class Track(
    val id: String,
    val name: String,
    val isAudio: Boolean = false,
    val visible: Boolean = true,
    val locked: Boolean = false
)

data class Project(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Untitled",
    val ratioW: Int = 16,
    val ratioH: Int = 9,
    val fps: Int = 30,
    val bgHex: String = "#090412",
    val snapEnabled: Boolean = true,
    val tracks: List<Track> = defaultTracks(),
    val clips: List<Clip> = emptyList(),
    val markers: List<TimelineMarker> = emptyList(),
    val meta: Map<String, String> = emptyMap(),
    val createdAt: Long = System.currentTimeMillis()
) {
    val durationMs: Long get() = clips.maxOfOrNull { it.endMs } ?: 0L
    fun clip(id: String?): Clip? = clips.firstOrNull { it.id == id }
    fun track(id: String): Track? = tracks.firstOrNull { it.id == id }
    fun clipsOn(trackId: String): List<Clip> = clips.filter { it.trackId == trackId }.sortedBy { it.startMs }
    /** Video clips form the main visual sequence, in timeline order. */
    fun videoSequence(): List<Clip> =
        clips.filter { it.kind == ClipKind.VIDEO && it.uri != null }.sortedBy { it.startMs }
}

fun defaultTracks(): List<Track> = listOf(
    Track(id = "V1", name = "Video 1"),
    Track(id = "L1", name = "Overlay 1"),
    Track(id = "S1", name = "Sound 1", isAudio = true)
)

data class EditorState(
    val project: Project = Project(),
    val selectedClipId: String? = null,
    val playheadMs: Long = 0L,
    val playing: Boolean = false,
    val timelineZoom: Float = 1f
) {
    val selected: Clip? get() = project.clip(selectedClipId)
}

