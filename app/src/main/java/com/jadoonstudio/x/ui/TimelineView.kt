package com.jadoonstudio.x.ui

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.platform.LocalContext
import com.jadoonstudio.x.media.MediaProbe
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jadoonstudio.x.StudioViewModel
import com.jadoonstudio.x.core.Clip
import com.jadoonstudio.x.core.ClipKind
import kotlin.math.roundToLong

private val TRACK_H = 52.dp
private val HEADER_W = 96.dp

private fun clipColor(kind: ClipKind): Color = when (kind) {
    ClipKind.VIDEO -> XCyan
    ClipKind.AUDIO -> XOrange
    ClipKind.TEXT -> XGreen
    ClipKind.SHAPE -> XPurple
    ClipKind.IMAGE -> XBlue
}

private val filmstripCache = android.util.LruCache<String, List<Bitmap>>(32)

private fun formatSmpte(ms: Long, fps: Int): String {
    val safeFps = fps.coerceIn(1, 120)
    val totalSec = (ms.coerceAtLeast(0L)) / 1000L
    val remMs = (ms.coerceAtLeast(0L)) % 1000L
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val sec = totalSec % 60L
    val frame = (remMs * safeFps / 1000L).coerceIn(0L, (safeFps - 1).toLong())
    return String.format(java.util.Locale.US, "%02d:%02d:%02d:%02d", h, m, sec, frame)
}

private fun sha256Key(input: String): String {
    val digest = java.security.MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
    return buildString(24) {
        for (i in 0 until 12) {
            append(String.format(java.util.Locale.US, "%02x", digest[i]))
        }
    }
}

/**
 * Multi-track timeline. Every gesture dispatches commands: drag = clip.move,
 * edge handles = clip.trim / clip.resize, pinch = view.zoom, ruler scrub =
 * playhead.seek. A whole gesture is ONE undo step (beginBatch/endBatch).
 */
@Composable
fun TimelineView(vm: StudioViewModel, modifier: Modifier = Modifier) {
    val state by vm.editorState.collectAsState()
    val project = state.project
    val zoom = state.timelineZoom
    val pxPerMs = 0.06f * zoom
    val density = LocalDensity.current.density
    val scroll = rememberScrollState()
    val vScroll = rememberScrollState()
    val contentW = ((maxOf(project.durationMs, 30_000L) + 10_000L) * pxPerMs / density).dp
    var snapGuideMs by remember { mutableStateOf<Long?>(null) }
    val snapEdges = remember(project.clips, project.markers, project.snapEnabled) {
        if (!project.snapEnabled) emptyList()
        else buildList {
            add(0L)
            project.markers.forEach { add(it.timeMs) }
            project.clips.forEach {
                add(it.startMs)
                add(it.endMs)
            }
        }
    }
    val viewportPx = scroll.viewportSize.toFloat()
    val visibleStartMs = if (viewportPx > 0f) ((scroll.value - 240f) / pxPerMs).roundToLong().coerceAtLeast(0L) else 0L
    val visibleEndMs = if (viewportPx > 0f) ((scroll.value + viewportPx + 240f) / pxPerMs).roundToLong() else Long.MAX_VALUE

    // Keep the playhead in view while playing.
    LaunchedEffect(state.playheadMs, state.playing) {
        if (state.playing) {
            val x = (state.playheadMs * pxPerMs).toInt()
            if (x < scroll.value || x > scroll.value + scroll.viewportSize * 0.85f) {
                scroll.scrollTo((x - scroll.viewportSize * 0.3f).toInt().coerceAtLeast(0))
            }
        }
    }

    Row(modifier.fillMaxWidth().background(XSurface)) {
        // Track headers (pinned SMPTE timecode + vertically scrollable tracks)
        Column(Modifier.width(HEADER_W)) {
            Box(Modifier.height(24.dp).fillMaxWidth().background(XSurface2).padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) {
                Text(
                    formatSmpte(state.playheadMs, project.fps),
                    color = XOrange, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1
                )
            }
            Column(Modifier.verticalScroll(vScroll)) {
            project.tracks.forEach { track ->
                Row(
                    Modifier.height(TRACK_H).fillMaxWidth().padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        track.name,
                        Modifier.weight(1f),
                        color = if (track.isAudio) XOrange else XText,
                        fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.SemiBold
                    )
                    Icon(
                        if (track.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        contentDescription = "Toggle visibility",
                        tint = if (track.visible) XMuted else XRed,
                        modifier = Modifier.size(16.dp).pointerInput(track.id) {
                            detectTapGestures { vm.execute("track.toggle id=${track.id}") }
                        }
                    )
                    Icon(
                        if (track.locked) Icons.Default.Lock else Icons.Default.LockOpen,
                        contentDescription = "Lock track",
                        tint = if (track.locked) XOrange else XMuted,
                        modifier = Modifier.size(16.dp).padding(start = 2.dp).pointerInput(track.id) {
                            detectTapGestures { vm.execute("track.lock id=${track.id}") }
                        }
                    )
                }
            }
            }
        }
        // Scrollable tracks + ruler + playhead
        Box(Modifier.weight(1f).horizontalScroll(scroll)) {
            Column(
                Modifier.width(contentW).pointerInput(zoom) {
                    awaitEachGesture {
                        var curZoom = zoom
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.size >= 2) {
                                val zoomChange = event.calculateZoom()
                                if (zoomChange != 1f) {
                                    curZoom = (curZoom * zoomChange).coerceIn(0.2f, 8f)
                                    vm.execute("view.zoom v=$curZoom")
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
            ) {
                // Ruler (scrub)
                Box(
                    Modifier.height(24.dp).fillMaxWidth().background(XSurface2).pointerInput(pxPerMs) {
                        fun seek(x: Float) = vm.execute("playhead.seek ms=${(x / pxPerMs).roundToLong().coerceAtLeast(0L)}")
                        detectTapGestures { seek(it.x) }
                    }.pointerInput(pxPerMs) {
                        detectHorizontalDragGestures { change, _ ->
                            vm.execute("playhead.seek ms=${(change.position.x / pxPerMs).roundToLong().coerceAtLeast(0L)}")
                        }
                    }
                ) {
                    val seconds = (contentW.value * density / (pxPerMs * 1000)).toInt()
                    val step = if (zoom < 0.6f) 5 else 1
                    val firstSec = ((visibleStartMs / 1000L) / step * step).toInt().coerceAtLeast(0)
                    val lastSec = if (visibleEndMs == Long.MAX_VALUE) seconds else ((visibleEndMs / 1000L) + step).toInt().coerceAtMost(seconds)
                    for (sec in firstSec..lastSec step step) {
                        Text(
                            "${sec}s",
                            Modifier.offset(x = (sec * 1000 * pxPerMs / density).dp),
                            color = XMuted, fontSize = 9.sp
                        )
                    }
                    // Render visible timeline markers on ruler
                    project.markers.filter { it.timeMs in visibleStartMs..visibleEndMs }.forEach { marker ->
                        val mColor = parseComposeColor(marker.colorHex, XOrange)
                        Box(
                            Modifier
                                .offset(x = (marker.timeMs * pxPerMs / density).dp)
                                .width(2.dp)
                                .fillMaxHeight()
                                .background(mColor)
                        )
                        Text(
                            marker.label.take(10),
                            Modifier
                                .offset(x = (marker.timeMs * pxPerMs / density + 3f).dp, y = 9.dp),
                            color = mColor, fontSize = 8.sp, maxLines = 1
                        )
                    }
                }
                Column(Modifier.verticalScroll(vScroll)) {
                project.tracks.forEach { track ->
                    Box(Modifier.height(TRACK_H).fillMaxWidth().padding(vertical = 3.dp)) {
                        project.clipsOn(track.id)
                            .filter { it.endMs >= visibleStartMs && it.startMs <= visibleEndMs }
                            .forEach { clip ->
                            val clipSnapTargets = if (project.snapEnabled) {
                                snapEdges.filter { it != clip.startMs && it != clip.endMs } + state.playheadMs
                            } else emptyList()
                            ClipBlock(
                                vm = vm,
                                clip = clip,
                                trackIds = project.tracks.filter { it.isAudio == (clip.kind == ClipKind.AUDIO) }.map { it.id },
                                pxPerMs = pxPerMs,
                                locked = track.locked,
                                selected = state.selectedClipId == clip.id,
                                snapEnabled = project.snapEnabled,
                                snapTargets = clipSnapTargets,
                                onSnapGuide = { snapGuideMs = it }
                            )
                        }
                    }
                }
                }
            }
            // Magnetic snap guide line
            snapGuideMs?.let { guideMs ->
                Box(
                    Modifier
                        .offset(x = (guideMs * pxPerMs / density).dp)
                        .width(1.5.dp)
                        .fillMaxHeight()
                        .background(XCyan)
                )
            }
            // Playhead line
            Box(
                Modifier
                    .offset(x = (state.playheadMs * pxPerMs / density).dp)
                    .width(2.dp)
                    .fillMaxHeight()
                    .background(XOrange)
            )
        }
    }
}

private fun findSnapMs(candidateMs: Long, targets: List<Long>, thresholdMs: Long): Long? =
    targets.map { it to kotlin.math.abs(it - candidateMs) }
        .filter { it.second <= thresholdMs }
        .minByOrNull { it.second }?.first

@Composable
private fun ClipBlock(
    vm: StudioViewModel,
    clip: Clip,
    trackIds: List<String>,
    pxPerMs: Float,
    locked: Boolean,
    selected: Boolean,
    snapEnabled: Boolean,
    snapTargets: List<Long>,
    onSnapGuide: (Long?) -> Unit
) {
    val density = LocalDensity.current.density
    val color = clipColor(clip.kind)
    var menu by remember { mutableStateOf(false) }
    var dragStart by remember { mutableStateOf(0L) }
    var dragTotal by remember { mutableStateOf(0f) }
    var dragTotalY by remember { mutableStateOf(0f) }
    var startTrackIdx by remember { mutableStateOf(0) }
    val trackHeightPx = TRACK_H.value * density
    var srcStart by remember { mutableStateOf(0L) }
    var srcDur by remember { mutableStateOf(0L) }
    var origDur by remember { mutableStateOf(0L) }

    Box(
        Modifier
            .offset(x = (clip.startMs * pxPerMs / density).dp)
            .width(((clip.durationMs * pxPerMs / density).coerceAtLeast(14f)).dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = if (selected) 0.34f else 0.16f))
            .border(if (selected) 2.dp else 1.dp, if (selected) color else color.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
            .pointerInput(clip.id, pxPerMs, locked) {
                detectTapGestures(
                    onTap = { vm.execute("clip.select id=${clip.id}") },
                    onLongPress = { vm.execute("clip.select id=${clip.id}"); menu = true }
                )
            }
            .pointerInput(clip.id, pxPerMs, locked) {
                if (locked) return@pointerInput
                detectDragGestures(
                    onDragStart = {
                        vm.execute("clip.select id=${clip.id}")
                        vm.engine.beginBatch()
                        dragStart = clip.startMs
                        dragTotal = 0f
                        dragTotalY = 0f
                        startTrackIdx = trackIds.indexOf(clip.trackId).coerceAtLeast(0)
                    },
                    onDragEnd = { onSnapGuide(null); vm.engine.endBatch() },
                    onDragCancel = { onSnapGuide(null); vm.engine.endBatch() }
                ) { change, dragAmount ->
                    change.consume()
                    dragTotal += dragAmount.x
                    dragTotalY += dragAmount.y
                    var newStart = (dragStart + (dragTotal / pxPerMs).roundToLong()).coerceAtLeast(0L)
                    if (snapEnabled && snapTargets.isNotEmpty()) {
                        val thresholdMs = (12f / pxPerMs).roundToLong().coerceIn(80L, 400L)
                        val snapStart = findSnapMs(newStart, snapTargets, thresholdMs)
                        val snapEnd = findSnapMs(newStart + clip.durationMs, snapTargets, thresholdMs)
                        when {
                            snapStart != null -> { newStart = snapStart; onSnapGuide(snapStart) }
                            snapEnd != null -> { newStart = (snapEnd - clip.durationMs).coerceAtLeast(0L); onSnapGuide(snapEnd) }
                            else -> onSnapGuide(null)
                        }
                    } else {
                        onSnapGuide(null)
                    }
                    val trackDelta = if (trackHeightPx > 0f) (dragTotalY / trackHeightPx).toInt() else 0
                    val targetTrack = trackIds.getOrNull((startTrackIdx + trackDelta).coerceIn(0, (trackIds.size - 1).coerceAtLeast(0))) ?: clip.trackId
                    vm.execute("clip.move id=${clip.id} start=$newStart track=$targetTrack")
                }
            }
    ) {
                ClipVisualStrip(clip, color)
        Text(
            clip.name,
            Modifier.padding(horizontal = 12.dp, vertical = 4.dp).align(Alignment.CenterStart),
            color = XText, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        if (selected && !locked) {
            // Left trim handle
            Box(
                Modifier.width(10.dp).fillMaxHeight().align(Alignment.CenterStart)
                    .background(color.copy(alpha = 0.8f))
                    .pointerInput(clip.id, pxPerMs) {
                        detectHorizontalDragGestures(
                            onDragStart = {
                                vm.engine.beginBatch()
                                dragStart = clip.startMs; dragTotal = 0f
                                srcStart = clip.sourceOffsetMs
                                srcDur = (clip.durationMs * clip.speed).roundToLong()
                                origDur = clip.durationMs
                            },
                            onDragEnd = { vm.engine.endBatch() },
                            onDragCancel = { vm.engine.endBatch() }
                        ) { _, amount ->
                            dragTotal += amount
                            val d = (dragTotal / pxPerMs).roundToLong()
                                .coerceIn(-dragStart, (origDur - 200L).coerceAtLeast(0L))
                            val newStart = dragStart + d
                            val newSrc = (srcStart + (d * clip.speed).roundToLong()).coerceAtLeast(0L)
                            vm.executeBatch(
                                listOf(
                                    "clip.move id=${clip.id} start=$newStart",
                                    "clip.trim id=${clip.id} start=$newSrc end=${srcStart + srcDur}"
                                ),
                                "trim"
                            )
                        }
                    }
            )
            // Right trim handle
            Box(
                Modifier.width(10.dp).fillMaxHeight().align(Alignment.CenterEnd)
                    .background(color.copy(alpha = 0.8f))
                    .let { mod ->
                        val ctx = LocalContext.current
                        var mediaDurMs by remember(clip.uri) { mutableStateOf(0L) }
                        LaunchedEffect(clip.uri) {
                            mediaDurMs = if (clip.uri.isNullOrBlank()) 0L
                            else withContext(Dispatchers.IO) {
                                runCatching { MediaProbe.durationMs(ctx, clip.uri!!) }.getOrDefault(0L)
                            }
                        }
                        mod.pointerInput(clip.id, pxPerMs, mediaDurMs) {
                            detectHorizontalDragGestures(
                                onDragStart = { vm.engine.beginBatch(); srcDur = clip.durationMs; dragTotal = 0f },
                                onDragEnd = { vm.engine.endBatch() },
                                onDragCancel = { vm.engine.endBatch() }
                            ) { _, amount ->
                                dragTotal += amount
                                val rawDur = (srcDur + (dragTotal / pxPerMs).roundToLong()).coerceAtLeast(200L)
                                val newDur = if (mediaDurMs > 0L) {
                                    val maxDur = ((mediaDurMs - clip.sourceOffsetMs) / clip.speed.coerceAtLeast(0.1f)).toLong().coerceAtLeast(200L)
                                    rawDur.coerceAtMost(maxDur)
                                } else rawDur
                                vm.execute("clip.resize id=${clip.id} dur=$newDur")
                            }
                        }
                    }
            )
        }       
        if (clip.kfs.isNotEmpty()) {
            val clipWdp = (clip.durationMs * pxPerMs / density).coerceAtLeast(14f)
            clip.kfs.forEach { kf ->
                var kfDragX by remember(clip.id, kf.timeSec) { mutableStateOf(0f) }
                var kfOrigMs by remember(clip.id, kf.timeSec) { mutableStateOf((kf.timeSec * 1000f).roundToLong()) }
                val xDp = ((kf.timeSec * 1000f * pxPerMs / density) - 3.5f).coerceIn(0f, (clipWdp - 7f).coerceAtLeast(0f))
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .offset(x = xDp.dp, y = (-4).dp)
                        .size(10.dp)
                        .rotate(45f)
                        .background(Color.Yellow)
                        .border(1.dp, Color.Black.copy(alpha = 0.7f))
                        .pointerInput(clip.id, kf.timeSec, pxPerMs, locked) {
                            if (locked) return@pointerInput
                            detectHorizontalDragGestures(
                                onDragStart = {
                                    vm.engine.beginBatch()
                                    kfDragX = 0f
                                    kfOrigMs = (kf.timeSec * 1000f).roundToLong()
                                },
                                onDragEnd = {
                                    val newMs = (kfOrigMs + (kfDragX / pxPerMs).roundToLong()).coerceIn(0L, clip.durationMs)
                                    vm.executeBatch(
                                        listOf(
                                            "kf.remove id=${clip.id} at=$kfOrigMs",
                                            "kf.add id=${clip.id} at=$newMs x=${kf.x} y=${kf.y} scale=${kf.scale} rot=${kf.rotation} opacity=${kf.opacity}"
                                        ),
                                        "retime-kf"
                                    )
                                    vm.engine.endBatch()
                                },
                                onDragCancel = { vm.engine.endBatch() }
                            ) { change, dragAmount ->
                                change.consume()
                                kfDragX += dragAmount
                            }
                        }
                )
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = XSurface2) {
            DropdownMenuItem(text = { Text("Split at playhead", color = XText) }, onClick = { menu = false; vm.execute("clip.split id=${clip.id}") })
            DropdownMenuItem(text = { Text("Duplicate", color = XText) }, onClick = { menu = false; vm.execute("clip.duplicate id=${clip.id}") })
            val curIdx = clip.trackId.drop(1).toIntOrNull() ?: 1
            val prefix = clip.trackId.take(1).ifBlank { "V" }
            DropdownMenuItem(
                text = { Text("Move to Track ${prefix}${curIdx + 1}", color = XText) },
                onClick = { menu = false; vm.execute("clip.move id=${clip.id} start=${clip.startMs} track=${prefix}${curIdx + 1}") }
            )
            if (curIdx > 1) {
                DropdownMenuItem(
                    text = { Text("Move to Track ${prefix}${curIdx - 1}", color = XText) },
                    onClick = { menu = false; vm.execute("clip.move id=${clip.id} start=${clip.startMs} track=${prefix}${curIdx - 1}") }
                )
            }
            DropdownMenuItem(text = { Text("Delete", color = XRed) }, onClick = { menu = false; vm.execute("clip.delete id=${clip.id}") })
        }
    }
}

@Composable
private fun ClipVisualStrip(clip: Clip, color: Color) {
    val ctx = LocalContext.current
    if (clip.kind == ClipKind.VIDEO && !clip.uri.isNullOrBlank()) {
        var thumbs by remember(clip.uri, clip.sourceOffsetMs, clip.durationMs) { mutableStateOf<List<Bitmap>>(emptyList()) }
        val thumbKey = "${clip.uri}|${clip.sourceOffsetMs}|${clip.durationMs}"
        LaunchedEffect(thumbKey) {
            filmstripCache.get(thumbKey)?.let {
                thumbs = it
                return@LaunchedEffect
            }
            val loaded = withContext(Dispatchers.IO) {
                val out = mutableListOf<Bitmap>()
                val mmr = MediaMetadataRetriever()
                try {
                    mmr.setDataSource(ctx, Uri.parse(clip.uri))
                    val count = 4
                    for (i in 0 until count) {
                        val tUs = (clip.sourceOffsetMs + (clip.durationMs * i / count)) * 1000L
                        val raw = mmr.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        if (raw != null) {
                            val scaled = Bitmap.createScaledBitmap(raw, 64, 36, false)
                            if (raw !== scaled) raw.recycle()
                            out.add(scaled)
                        }
                    }
                } catch (_: Throwable) {
                } finally {
                    runCatching { mmr.release() }
                }
                out
            }
            if (loaded.isNotEmpty()) filmstripCache.put(thumbKey, loaded)
            thumbs = loaded
        }
        if (thumbs.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().fillMaxHeight().alpha(0.45f)) {
                thumbs.forEach { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }
        }
        } else if (clip.kind == ClipKind.AUDIO && !clip.uri.isNullOrBlank()) {
        var peaks by remember(clip.uri, clip.sourceOffsetMs, clip.durationMs) { mutableStateOf<List<Float>>(emptyList()) }
        LaunchedEffect(clip.uri, clip.sourceOffsetMs, clip.durationMs) {
            peaks = withContext(Dispatchers.IO) {
                decodeAudioPeaks(ctx, clip.uri!!, clip.sourceOffsetMs, clip.durationMs, 40)
            }
        }
        Canvas(Modifier.fillMaxWidth().fillMaxHeight().alpha(0.6f)) {
            val bars = if (peaks.isNotEmpty()) peaks.size else ((size.width / 6f).toInt()).coerceIn(6, 40)
            val midY = size.height / 2f
            for (i in 0 until bars) {
                val hRatio = if (peaks.isNotEmpty()) peaks[i].coerceIn(0.08f, 0.95f) else 0.12f
                val halfH = midY * hRatio
                val x = (i + 0.5f) * (size.width / bars)
                drawLine(color = color, start = Offset(x, midY - halfH), end = Offset(x, midY + halfH), strokeWidth = 2.5f)
            }
        }
    }
}

private fun decodeAudioPeaks(ctx: android.content.Context, uriStr: String, offsetMs: Long, durMs: Long, buckets: Int): List<Float> {
        val cacheFile = java.io.File(ctx.cacheDir, "wave_${sha256Key("$uriStr|$offsetMs|$durMs|$buckets")}.txt")
    if (cacheFile.exists()) {
        val cached = runCatching { cacheFile.readText().split(",").mapNotNull { it.toFloatOrNull() } }.getOrNull()
        if (!cached.isNullOrEmpty()) return cached
    }
    val ext = MediaExtractor()
    var codec: MediaCodec? = null
    return try {
        ext.setDataSource(ctx, Uri.parse(uriStr), null)
        var trackIdx = -1
        var mime = ""
        for (i in 0 until ext.trackCount) {
            val fmt = ext.getTrackFormat(i)
            val m = fmt.getString(MediaFormat.KEY_MIME) ?: continue
            if (m.startsWith("audio/")) { trackIdx = i; mime = m; break }
        }
        if (trackIdx < 0) return emptyList()
        ext.selectTrack(trackIdx)
        ext.seekTo(offsetMs * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        codec = MediaCodec.createDecoderByType(mime).apply {
            configure(ext.getTrackFormat(trackIdx), null, null, 0)
            start()
        }
        val info = MediaCodec.BufferInfo()
        val endUs = (offsetMs + durMs.coerceAtLeast(500L)) * 1000L
        val peaks = FloatArray(buckets)
        var inputDone = false
        var outputDone = false
        var guard = 0
        while (!outputDone && guard++ < 1200) {
            if (!inputDone) {
                val inIdx = codec.dequeueInputBuffer(3_000L)
                if (inIdx >= 0) {
                    val buf = codec.getInputBuffer(inIdx)!!
                    val read = ext.readSampleData(buf, 0)
                    val pts = ext.sampleTime
                    if (read < 0 || pts > endUs) {
                        codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(inIdx, 0, read, pts, 0)
                        ext.advance()
                    }
                }
            }
            val outIdx = codec.dequeueOutputBuffer(info, 3_000L)
            if (outIdx >= 0) {
                if (info.size > 0) {
                    val frac = ((info.presentationTimeUs / 1000L - offsetMs).toFloat() / durMs.coerceAtLeast(1L)).coerceIn(0f, 0.999f)
                    val bIdx = (frac * buckets).toInt()
                    val outBuf = codec.getOutputBuffer(outIdx)!!
                    outBuf.position(info.offset)
                    outBuf.limit(info.offset + info.size)
                    val sBuf = outBuf.order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    var maxAmp = 0f
                    var step = 0
                    while (sBuf.hasRemaining()) {
                        val v = kotlin.math.abs(sBuf.get().toInt()) / 32768f
                        if (step++ % 16 == 0 && v > maxAmp) maxAmp = v
                    }
                    if (maxAmp > peaks[bIdx]) peaks[bIdx] = maxAmp
                }
                codec.releaseOutputBuffer(outIdx, false)
                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
            }
        }
        val out = peaks.toList()
        runCatching { cacheFile.writeText(out.joinToString(",") { "%.3f".format(it) }) }
        out
    } catch (_: Throwable) {
        emptyList()
    } finally {
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        runCatching { ext.release() }
    }
}

