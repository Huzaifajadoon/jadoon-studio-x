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

/**
 * A clip on the timeline. [uri] is a plain String so the whole core stays
 * Android-free and unit-testable; the media layer converts to android.net.Uri.
 * x/y offsets are fractions of stage size (-0.5..0.5 typical).
 */
data class Clip(
    val id: String = UUID.randomUUID().toString(),
    val trackId: String,
    val kind: ClipKind,
    val name: String,
    val uri: String? = null,
    val startMs: Long = 0L,
    val durationMs: Long = 4000L,
    val sourceOffsetMs: Long = 0L,
    val speed: Float = 1f,
    val volume: Float = 1f,
    val muted: Boolean = false,
    val text: String = "",
    val textColorHex: String = "#FFFFFF",
    val bgColorHex: String = "",
    val fontSizeSp: Float = 26f,
    val bold: Boolean = false,
    val shapeColorHex: String = "#22D3EE",
    val cropT: Float = 0f,
    val cropB: Float = 0f,
    val cropL: Float = 0f,
    val cropR: Float = 0f,
    val lut: String = "none",
    val brightness: Float = 1f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val rotation: Float = 0f,
    val opacity: Float = 1f,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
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
    val tracks: List<Track> = defaultTracks(),
    val clips: List<Clip> = emptyList(),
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
