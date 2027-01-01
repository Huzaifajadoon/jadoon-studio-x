package com.jadoonstudio.x.ui
import androidx.compose.ui.graphics.Shadow

import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.abs
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.jadoonstudio.x.StudioViewModel
import com.jadoonstudio.x.core.ClipKind
import com.jadoonstudio.x.core.interpolate
import com.jadoonstudio.x.media.MediaProbe
import com.jadoonstudio.x.media.OverlayBitmaps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Live preview: ExoPlayer renders the active video clip WITH the same GPU
 * effects used in export; Compose draws text/shape/image overlays with the
 * same keyframe interpolation. Tap the stage to play/pause.
 */
@Composable
fun StageView(vm: StudioViewModel, modifier: Modifier = Modifier) {
    val state by vm.editorState.collectAsState()
    val project = state.project
    val ms = state.playheadMs
    val density = LocalDensity.current.density
    val safeModes = remember { listOf("off", "reels", "title", "center") }
    var safeMode by remember { mutableStateOf(vm.settings.safeZoneMode) }
    
            Box(
        modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
    Box(
        Modifier
            .heightIn(max = 260.dp)
            .aspectRatio(project.ratioW.toFloat() / project.ratioH)
            .clip(RoundedCornerShape(12.dp))
            .background(XBg)
    ) {
        val activeVideoOpacity = project.videoSequence()
            .firstOrNull { ms >= it.startMs && ms < it.endMs && project.track(it.trackId)?.visible != false }
            ?.let { interpolate(it, (ms - it.startMs) / 1000f).opacity.coerceIn(0f, 1f) }
            ?: 1f
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    player = vm.preview.videoPlayer
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = activeVideoOpacity }
        )
        var stageSize by remember { mutableStateOf(IntSize.Zero) }
        val selectedClip = state.selected
        Box(
            Modifier
                .fillMaxSize()
                .onSizeChanged { stageSize = it }
                .pointerInput(selectedClip?.id, stageSize) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        val target = selectedClip
                        var curScale = target?.scale ?: 1f
                        var curX = target?.offsetX ?: 0f
                        var curY = target?.offsetY ?: 0f
                        var curRot = target?.rotation ?: 0f
                        var transformed = false
                        var childConsumed = false
                        var batchOpen = false
                        try {
                            do {
                                val event = awaitPointerEvent()
                                if (event.changes.any { it.isConsumed }) childConsumed = true
                                val pressed = event.changes.any { it.pressed }
                                if (target != null && stageSize.width > 0 && stageSize.height > 0) {
                                    val zoom = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    val rotation = event.calculateRotation()
                                    val isTransform = zoom != 1f || rotation != 0f || abs(pan.x) > 1.5f || abs(pan.y) > 1.5f
                                    if (isTransform && (transformed || event.changes.size > 1 || abs(pan.x) > 4f || abs(pan.y) > 4f)) {
                                        if (!batchOpen) {
                                            vm.engine.beginBatch()
                                            batchOpen = true
                                        }
                                        transformed = true
                                        curScale = (curScale * zoom).coerceIn(0.05f, 4f)
                                        curX = (curX + pan.x / stageSize.width.toFloat()).coerceIn(-0.5f, 0.5f)
                                        curY = (curY + pan.y / stageSize.height.toFloat()).coerceIn(-0.5f, 0.5f)
                                        curRot = ((curRot + rotation + 180f) % 360f) - 180f
                                        vm.execute(
                                            "clip.transform id=${target.id} scale=${"%.3f".format(curScale)} " +
                                                "x=${"%.3f".format(curX)} y=${"%.3f".format(curY)} rot=${"%.1f".format(curRot)}"
                                        )
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            } while (pressed)
                            if (!transformed && !childConsumed) {
                                vm.execute("toggle")
                            }
                        } finally {
                            if (batchOpen) vm.engine.endBatch()
                        }
                    }
                }
        ) {
            val order = project.tracks.withIndex().associate { (i, t) -> t.id to i }
            project.clips
                .filter {
                    it.kind in setOf(ClipKind.TEXT, ClipKind.SHAPE, ClipKind.IMAGE) &&
                        ms >= it.startMs && ms < it.endMs &&
                        project.track(it.trackId)?.visible != false
                }
                .sortedWith(compareBy({ order[it.trackId] ?: 0 }, { it.startMs }))
                .forEach { clip ->
                    val xf = interpolate(clip, (ms - clip.startMs) / 1000f)
                    val bm = parseBlendMode(clip.blendMode)
                    val layer = Modifier
                        .align(Alignment.Center)
                        .graphicsLayer {
                            translationX = xf.x * stageSize.width
                            translationY = xf.y * stageSize.height
                            scaleX = xf.scale
                            scaleY = xf.scale
                            rotationZ = xf.rotation
                            rotationX = clip.tiltX
                            rotationY = clip.tiltY
                            cameraDistance = 12f * density
                            alpha = xf.opacity.coerceIn(0f, 1f)
                            if (bm != BlendMode.SrcOver) {
                                compositingStrategy = CompositingStrategy.Offscreen
                            }
                        }
                        .then(
                            if (bm != BlendMode.SrcOver) Modifier.drawWithContent {
                                drawIntoCanvas { canvas ->
                                    val p = Paint().apply { blendMode = bm }
                                    canvas.saveLayer(Rect(0f, 0f, size.width, size.height), p)
                                    drawContent()
                                    canvas.restore()
                                }
                            } else Modifier
                        )
                        .clickable { vm.execute("clip.select id=${clip.id}") }
                    when (clip.kind) {
                        ClipKind.TEXT -> {
                            val fontPx = clip.fontSizeSp * stageSize.height / OverlayBitmaps.DESIGN_HEIGHT
                            val sp = (fontPx / density).sp
                            Box(
                                layer
                                    .then(
                                        if (clip.bgColorHex.isNotBlank()) {
                                            val cornerDp = if (clip.cornerRadius > 0f) (clip.cornerRadius * stageSize.height / OverlayBitmaps.DESIGN_HEIGHT / density).dp else 6.dp
                                            Modifier
                                                .clip(RoundedCornerShape(cornerDp))
                                                .background(parseComposeColor(clip.bgColorHex, XBg))
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                        } else Modifier
                                    )
                            ) {
                                                                val f = clip.fontFamily.lowercase().trim()
                                val family = when {
                                    listOf("serif", "playfair", "georgia", "merriweather", "lora", "crimson", "garamond", "baskerville", "cinzel", "times", "libre", "bodoni", "fraunces", "spectral", "bitter").any { f.contains(it) } ->
                                        FontFamily.Serif
                                    listOf("mono", "jetbrains", "code", "courier", "fira", "consolas", "inconsolata", "space mono", "ibm plex mono", "typewriter").any { f.contains(it) } ->
                                        FontFamily.Monospace
                                    listOf("script", "pacifico", "lobster", "dancing", "caveat", "satisfy", "great vibes", "hand", "cursive", "kalam", "amatic", "shadows").any { f.contains(it) } ->
                                        FontFamily.Cursive
                                    else -> FontFamily.SansSerif
                                }
                                val align = when (clip.textAlign.lowercase()) {
                                    "left" -> TextAlign.Start
                                    "right" -> TextAlign.End
                                    else -> TextAlign.Center
                                }
                                val shadow = when {
                                    clip.glowBlur > 0f -> Shadow(
                                        color = parseComposeColor(clip.glowColorHex, XPurple),
                                        offset = Offset.Zero,
                                        blurRadius = (clip.glowBlur * stageSize.height / OverlayBitmaps.DESIGN_HEIGHT).coerceIn(1f, 40f)
                                    )
                                    clip.shadowBlur > 0f -> Shadow(
                                        color = XBg.copy(alpha = 0.72f),
                                        offset = Offset(0f, (clip.shadowBlur * 0.25f).coerceAtLeast(1f)),
                                        blurRadius = (clip.shadowBlur * stageSize.height / OverlayBitmaps.DESIGN_HEIGHT).coerceIn(1f, 32f)
                                    )
                                    else -> null
                                }
                                val weightVal = if (clip.bold || clip.fontWeight >= 600) FontWeight.Bold else FontWeight.Normal
                                val styleVal = if (clip.italic) FontStyle.Italic else FontStyle.Normal
                                val letterSp = (clip.letterSpacing * stageSize.height / OverlayBitmaps.DESIGN_HEIGHT / density).sp
                                val lineH = sp * (clip.lineHeight / 1.2f).coerceIn(0.75f, 3.0f)
                                if (clip.strokeWidth > 0f) {
                                    Text(
                                        clip.text,
                                        color = parseComposeColor(clip.strokeColorHex, XBg),
                                        fontSize = sp,
                                        fontFamily = family,
                                        fontWeight = weightVal,
                                        fontStyle = styleVal,
                                        letterSpacing = letterSp,
                                        lineHeight = lineH,
                                        textAlign = align,
                                        style = TextStyle(
                                            drawStyle = Stroke(
                                                width = (clip.strokeWidth * 2f * stageSize.height / OverlayBitmaps.DESIGN_HEIGHT).coerceAtLeast(1f),
                                                join = StrokeJoin.Round
                                            )
                                        )
                                    )
                                }
                                Text(
                                    clip.text,
                                    color = parseComposeColor(clip.textColorHex, XText),
                                    fontSize = sp,
                                    fontFamily = family,
                                    fontWeight = weightVal,
                                    fontStyle = styleVal,
                                    letterSpacing = letterSp,
                                    lineHeight = lineH,
                                    textAlign = align,
                                    style = TextStyle(shadow = shadow)
                                )
                            }
                        }
                                                ClipKind.SHAPE -> {
                            if (stageSize.width > 0 && stageSize.height > 0) {
                                val cacheW = ((stageSize.width + 16) / 32 * 32).coerceAtLeast(32)
                                val cacheH = ((stageSize.height + 16) / 32 * 32).coerceAtLeast(32)
                                val shapeBmp = remember(
                                    clip.shapeType,
                                    clip.shapeColorHex,
                                    clip.strokeWidth,
                                    clip.strokeColorHex,
                                    clip.cornerRadius,
                                    clip.mask,
                                    clip.maskFeather,
                                    cacheW,
                                    cacheH
                                ) {
                                    OverlayBitmaps.shape(clip, cacheW, cacheH)
                                }
                                androidx.compose.foundation.Image(
                                    bitmap = shapeBmp.asImageBitmap(),
                                    contentDescription = clip.name,
                                    modifier = layer.fillMaxWidth(0.4f)
                                )
                            }
                        }
                        ClipKind.IMAGE -> {
                            val context = LocalContext.current
                            val cacheW = ((stageSize.width + 16) / 32 * 32).coerceAtLeast(64)
                            val cacheH = ((stageSize.height + 16) / 32 * 32).coerceAtLeast(64)
                            var bmp by remember(
                                clip.uri, clip.mask, clip.maskFeather,
                                clip.cornerRadius, clip.strokeWidth, clip.strokeColorHex,
                                cacheW, cacheH
                            ) { mutableStateOf<android.graphics.Bitmap?>(null) }
                            LaunchedEffect(
                                clip.uri, clip.mask, clip.maskFeather,
                                clip.cornerRadius, clip.strokeWidth, clip.strokeColorHex,
                                cacheW, cacheH
                            ) {
                                bmp = withContext(Dispatchers.IO) {
                                    OverlayBitmaps.image(context, clip, cacheW, cacheH)
                                }
                            }
                            bmp?.let {
                                androidx.compose.foundation.Image(
                                    bitmap = it.asImageBitmap(),
                                    contentDescription = clip.name,
                                    modifier = layer.fillMaxWidth(0.5f)
                                )
                            }
                        }
                        else -> {}
                    }
                }
        }
        SafeZoneOverlay(
            visible = safeMode != "off",
            mode = safeMode,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(XGlassStrong)
                .border(1.dp, if (safeMode == "off") XLine else XPurple, RoundedCornerShape(999.dp))
                .clickable {
                    val next = safeModes[(safeModes.indexOf(safeMode) + 1) % safeModes.size]
                    safeMode = next
                    vm.settings.safeZoneMode = next
                }
                .padding(horizontal = 9.dp, vertical = 4.dp)
        ) {
            Text(
                text = when (safeMode) {
                    "reels" -> "Safe: Reels"
                    "title" -> "Safe: Title"
                    "center" -> "Safe: Grid"
                    else -> "Safe: Off"
                },
                color = if (safeMode == "off") XMuted else XLavender,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        if (project.clips.isEmpty()) {
            Text(
                "Import media or add a title to begin",
                Modifier.align(Alignment.Center),
                color = XMuted, fontSize = 13.sp
            )
        }
    }
}
}

fun parseComposeColor(
hex: String, fallback: Color): Color =
    if (hex.isBlank()) fallback
    else runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(fallback)

private fun parseBlendMode(mode: String): BlendMode = when (mode.lowercase().trim()) {
    "multiply" -> BlendMode.Multiply
    "screen" -> BlendMode.Screen
    "overlay" -> BlendMode.Overlay
    "darken" -> BlendMode.Darken
    "lighten" -> BlendMode.Lighten
    "soft-light", "soft light" -> BlendMode.Softlight
    "hard-light", "hard light" -> BlendMode.Hardlight
    "color-dodge", "color dodge" -> BlendMode.ColorDodge
    "color-burn", "color burn" -> BlendMode.ColorBurn
    "difference" -> BlendMode.Difference
    "exclusion" -> BlendMode.Exclusion
    "hue" -> BlendMode.Hue
    "saturation" -> BlendMode.Saturation
    "color" -> BlendMode.Color
    "luminosity" -> BlendMode.Luminosity
    else -> BlendMode.SrcOver
    }
 @Composable
private fun SearchablePresetRow(
    placeholder: String,
    items: List<Triple<String, String, Boolean>>,
    onPick: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, items) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) items else items.filter { it.second.lowercase().contains(q) || it.first.lowercase().contains(q) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(placeholder, color = XMuted, fontSize = 12.sp) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XLavender, unfocusedBorderColor = XLine)
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            filtered.forEach { (id, label, active) ->
                XChip(label, active) { onPick(id) }
            }
        }
    }
}


