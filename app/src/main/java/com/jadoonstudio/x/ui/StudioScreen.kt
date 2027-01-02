package com.jadoonstudio.x.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jadoonstudio.x.StudioViewModel
import com.jadoonstudio.x.core.Catalogs

private fun clock(ms: Long, fps: Int = 30): String {
    val v = ms.coerceAtLeast(0L)
    val safeFps = fps.coerceIn(1, 120)
    val totalSec = v / 1000L
    val hh = totalSec / 3600L
    val mm = (totalSec % 3600L) / 60L
    val ss = totalSec % 60L
    val ff = ((v % 1000L) * safeFps / 1000L).toInt().coerceIn(0, safeFps - 1)
    return "%02d:%02d:%02d:%02d".format(hh, mm, ss, ff)
}

/**
 * Uncluttered mobile-first Purple-Glass Studio editing room.
 * Keyboard: Space = toggle, Delete = clip.delete, ←/→ = nudge, Shift+←/→ = prev/next edge.
 */
@Composable
fun StudioScreen(
    vm: StudioViewModel,
    onBack: () -> Unit,
    onPalette: () -> Unit,
    onAgents: () -> Unit,
    onExport: () -> Unit
) {
    val state by vm.editorState.collectAsState()
    val project = state.project
    val context = LocalContext.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        uris.forEach { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        if (uris.isNotEmpty()) {
            vm.importMediaAsync(uris.map { it.toString() }, rippleVideo = false)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(XBg)
            .focusRequester(focus)
            .focusable()
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (e.key) {
                    Key.Spacebar -> { vm.execute("toggle"); true }
                    Key.Delete, Key.Backspace -> { vm.execute("clip.delete"); true }
                    Key.DirectionLeft -> {
                        vm.execute(if (e.isShiftPressed) "playhead.prev" else "playhead.nudge ms=-100"); true
                    }
                    Key.DirectionRight -> {
                        vm.execute(if (e.isShiftPressed) "playhead.next" else "playhead.nudge ms=100"); true
                    }
                    else -> false
                }
            }
    ) {
        // Minimal Top Bar
        Row(
            Modifier.fillMaxWidth().background(XSurface).padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconAction(Icons.AutoMirrored.Filled.ArrowBack, "Back to hub", onClick = onBack)
            Text(
                project.name,
                Modifier.weight(1f).padding(horizontal = 4.dp),
                color = XText, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            PillButton("✦ AI", accent = true, onClick = onAgents)
            IconAction(Icons.AutoMirrored.Filled.Undo, "Undo", tint = if (vm.engine.canUndo) XText else XMuted) { vm.execute("undo") }
            IconAction(Icons.AutoMirrored.Filled.Redo, "Redo", tint = if (vm.engine.canRedo) XText else XMuted) { vm.execute("redo") }
            IconAction(Icons.Default.Save, "Save", tint = XLavender) { vm.execute("project.save") }
            IconAction(Icons.Default.Terminal, "Commands", tint = XText, onClick = onPalette)
            IconAction(Icons.Default.FileDownload, "Export", tint = XGreen, onClick = onExport)
        }

        // Video Preview Stage
        StageView(vm, Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
        val audioOverflow by vm.preview.audioOverflowFlow.collectAsState()
        val overlappingVideos = project.clips.count {
            it.kind == com.jadoonstudio.x.core.ClipKind.VIDEO &&
                state.playheadMs >= it.startMs && state.playheadMs < it.endMs &&
                project.track(it.trackId)?.visible != false
        }
        if (audioOverflow > 0) {
            Text(
                "Preview playing 8 audio clips (+$audioOverflow more will mix in export)",
                color = XLavender, fontSize = 10.sp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)
            )
        }
        if (overlappingVideos > 1) {
            Text(
                "$overlappingVideos overlapping video layers — export composites all layers",
                color = XMuted, fontSize = 10.sp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)
            )
        }

        // Crisp Transport Row
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconAction(Icons.Default.SkipPrevious, "Start") { vm.execute("playhead.seek ms=0") }
            IconAction(
                if (state.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                "Play / Pause",
                tint = XLavender
            ) { vm.execute("toggle") }
            IconAction(Icons.Default.SkipNext, "End") { vm.execute("playhead.seek ms=${project.durationMs}") }
            Text(
                "${clock(state.playheadMs, project.fps)} / ${clock(project.durationMs, project.fps)}",
                color = XLavender, fontSize = 11.sp, fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(Modifier.weight(1f))
            PillButton("+ Import", primary = true) {
                importLauncher.launch(arrayOf("video/*", "audio/*", "image/*"))
            }
        }

        // Scrollable Quick Action Strip (matches hzf-tv uncluttered mobile toolbar)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PillButton("✂ Split") { vm.execute("clip.split") }
            PillButton("+ Text") { vm.execute("clip.add kind=text text=\"Title\" start=${state.playheadMs} dur=3000") }
            PillButton("+ Shape") { vm.execute("clip.add kind=shape type=star start=${state.playheadMs} dur=3000") }
            PillButton("+ SFX") { vm.execute("sfx.add preset=whoosh-tight") }
            PillButton("Marker") { vm.execute("marker.add label=\"Mark\"") }
            PillButton("Beats") { vm.execute("timeline.beats bpm=120 count=16") }
            PillButton("Ratio ${project.ratioW}:${project.ratioH}") {
                val cur = "${project.ratioW}:${project.ratioH}"
                val idx = Catalogs.RATIOS.indexOfFirst { it.id == cur }
                val next = Catalogs.RATIOS[(idx + 1) % Catalogs.RATIOS.size].id
                vm.execute("project.ratio ratio=$next")
            }
        }

        Spacer(Modifier.height(4.dp))
        TimelineView(vm, Modifier.height((24 + 52 * project.tracks.size).dp))
        InspectorPanel(vm, Modifier.weight(1f))
    }
}

