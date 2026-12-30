package com.jadoonstudio.x.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Title
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.VideoFile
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jadoonstudio.x.StudioViewModel

private fun clock(ms: Long): String {
    val v = ms.coerceAtLeast(0L)
    return "%d:%02d.%03d".format(v / 60000L, (v % 60000L) / 1000L, v % 1000L)
}

/**
 * The editing room: stage preview, transport, multi-track timeline and
 * inspector. Keyboard (bubbling onKeyEvent, so text fields keep their keys):
 * Space = toggle, Delete = clip.delete, ←/→ = playhead.nudge ∓100ms,
 * Shift+←/→ = playhead.prev / playhead.next.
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
            vm.execute("import.media uri=\"$uri\"")
        }
        if (uris.isNotEmpty()) vm.execute("timeline.ripple")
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
        // Top bar
        Row(
            Modifier.fillMaxWidth().background(XSurface).padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconAction(Icons.Default.ArrowBack, "Back to hub", onClick = onBack)
            Text(
                project.name,
                Modifier.weight(1f).padding(horizontal = 6.dp),
                color = XText, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            IconAction(Icons.Default.Undo, "Undo (Ctrl+Z)", tint = if (vm.engine.canUndo) XText else XMuted) { vm.execute("undo") }
            IconAction(Icons.Default.Redo, "Redo (Ctrl+Shift+Z)", tint = if (vm.engine.canRedo) XText else XMuted) { vm.execute("redo") }
            IconAction(Icons.Default.Save, "Save project (Ctrl+S)", tint = XCyan) { vm.execute("project.save") }
            IconAction(Icons.Default.SmartToy, "AI crew", tint = XOrange, onClick = onAgents)
            IconAction(Icons.Default.Terminal, "Command palette (Ctrl+K)", onClick = onPalette)
            IconAction(Icons.Default.FileDownload, "Export", tint = XGreen, onClick = onExport)
        }

        StageView(vm, Modifier.padding(horizontal = 12.dp, vertical = 8.dp))

        // Transport row
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconAction(Icons.Default.SkipPrevious, "Seek to start") { vm.execute("playhead.seek ms=0") }
            IconAction(
                if (state.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                "Play / pause (Space)",
                tint = XCyan
            ) { vm.execute("toggle") }
            IconAction(Icons.Default.SkipNext, "Seek to end") { vm.execute("playhead.seek ms=${project.durationMs}") }
            Text(
                "${clock(state.playheadMs)} / ${clock(project.durationMs)}",
                color = XMuted, fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
            Spacer(Modifier.weight(1f))
            IconAction(Icons.Default.Title, "Add title", tint = XGreen) {
                vm.execute("clip.add kind=text text=\"Title\" start=${state.playheadMs} dur=3000")
            }
            IconAction(Icons.Default.CropSquare, "Add shape") {
                vm.execute("clip.add kind=shape start=${state.playheadMs} dur=3000")
            }
            IconAction(Icons.Default.ContentCut, "Split at playhead") { vm.execute("clip.split") }
            IconAction(Icons.Default.VideoFile, "Import media", tint = XOrange) {
                importLauncher.launch(arrayOf("video/*", "audio/*", "image/*"))
            }
        }

        Spacer(Modifier.height(6.dp))
        TimelineView(vm, Modifier.height((24 + 52 * project.tracks.size).dp))
        InspectorPanel(vm, Modifier.weight(1f))
    }
}
