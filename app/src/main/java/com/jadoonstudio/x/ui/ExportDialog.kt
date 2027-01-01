package com.jadoonstudio.x.ui

import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jadoonstudio.x.StudioViewModel
import com.jadoonstudio.x.core.Catalogs
import com.jadoonstudio.x.media.ExportManager

/**
 * Hardware MP4 export with live progress + cancel, plus SRT / frame-PNG /
 * metadata exports. Open/Share use content:// URIs only (API 29+ MediaStore);
 * on older devices the file path is shown instead. v1 limits are stated
 * honestly, never hidden.
 */
@Composable
fun ExportDialog(vm: StudioViewModel, onDismiss: () -> Unit) {
    val ex by vm.exportState.collectAsState()
    val state by vm.editorState.collectAsState()
    val context = LocalContext.current
    var height by remember { mutableIntStateOf(vm.settings.exportHeight) }
    var fps by remember { mutableIntStateOf(vm.settings.exportFps) }
        var customName by remember { mutableStateOf(state.project.name) }
    var bitrateMbps by remember { mutableIntStateOf(0) }
    var useRange by remember { mutableStateOf(false) }
    var rangeStartSec by remember { mutableStateOf("0") }
    var rangeEndSec by remember { mutableStateOf(((state.project.durationMs / 1000L).coerceAtLeast(1L)).toString()) }
    val running = ex is ExportManager.State.Running

    AlertDialog(
        onDismissRequest = { if (!running) onDismiss() },
        containerColor = XSurface2,
        title = { Text("Export", color = XText, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SectionTitle("Resolution")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(480, 720, 1080, 2160).forEach { h ->
                        XChip(if (h == 2160) "4K" else "${h}p", height == h) { height = h }
                    }
                }
                SectionTitle("Frame rate")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Catalogs.FPS_LIST.forEach { f ->
                        XChip("$f fps", fps == f) { fps = f }
                                        SectionTitle("File name")
                OutlinedTextField(
                    value = customName,
                    onValueChange = { customName = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Project name", color = XMuted, fontSize = 12.sp) },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XLavender, unfocusedBorderColor = XLine)
                )
                SectionTitle("Bitrate")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "Auto", 6 to "6 Mbps", 12 to "12 Mbps", 20 to "20 Mbps").forEach { (mbps, label) ->
                        XChip(label, bitrateMbps == mbps) { bitrateMbps = mbps }
                    }
                }
                SectionTitle("Range")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    XChip("Full", !useRange) { useRange = false }
                    XChip("Custom (sec)", useRange) { useRange = true }
                }
                if (useRange) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = rangeStartSec,
                            onValueChange = { rangeStartSec = it.filter { ch -> ch.isDigit() || ch == '.' } },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            label = { Text("Start (s)", fontSize = 11.sp) },
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XLavender, unfocusedBorderColor = XLine)
                        )
                        OutlinedTextField(
                            value = rangeEndSec,
                            onValueChange = { rangeEndSec = it.filter { ch -> ch.isDigit() || ch == '.' } },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            label = { Text("End (s)", fontSize = 11.sp) },
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XLavender, unfocusedBorderColor = XLine)
                        )
                    }
                }
                    }
                }

                when (val e = ex) {
                    is ExportManager.State.Running -> {
                        LinearProgressIndicator(
                            progress = { e.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = XCyan,
                            trackColor = XLine
                        )
                        Text("Exporting… ${(e.progress * 100).toInt()}%", color = XCyan, fontSize = 13.sp)
                    }
                    is ExportManager.State.Done -> {
                        Text("Exported ✓", color = XGreen, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(e.path, color = XMuted, fontSize = 11.sp)
                        if (e.uri.startsWith("content://")) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW).apply {
                                                setDataAndType(android.net.Uri.parse(e.uri), "video/mp4")
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                        )
                                    }.onFailure { vm.notify("No app available to open the video") }
                                }) { Text("Open", color = XCyan, fontSize = 13.sp) }
                                OutlinedButton(onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent.createChooser(
                                                Intent(Intent.ACTION_SEND).apply {
                                                    type = "video/mp4"
                                                    putExtra(Intent.EXTRA_STREAM, android.net.Uri.parse(e.uri))
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                },
                                                "Share video"
                                            )
                                        )
                                    }.onFailure { vm.notify("Share not available") }
                                }) { Text("Share", color = XCyan, fontSize = 13.sp) }
                            }
                        } else {
                            Text("Saved to the path above — open it with any file manager or player.", color = XMuted, fontSize = 11.sp)
                        }
                    }
                    is ExportManager.State.Error -> Text("Export failed: ${e.message}", color = XRed, fontSize = 13.sp)
                    is ExportManager.State.Cancelled -> Text("Export cancelled.", color = XMuted, fontSize = 13.sp)
                    else -> {}
                }

                SectionTitle("More exports")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.execute("export.srt") }) { Text("SRT", color = XText, fontSize = 12.sp) }
                    OutlinedButton(onClick = { vm.execute("export.frame ms=${state.playheadMs}") }) { Text("Frame PNG", color = XText, fontSize = 12.sp) }
                    OutlinedButton(onClick = { vm.execute("export.meta") }) { Text("Meta TXT", color = XText, fontSize = 12.sp) }
                }

                Text(
                    "Export notes: clip speed uses SpeedProvider; tiltX/tiltY uses a 2D skew/foreshorten approximation; " +
                    "frame rate uses 24/25/30/48/50/60 fps when requested; export mixes all sound tracks.",
                    color = XMuted, fontSize = 11.sp, lineHeight = 16.sp
                )
                Spacer(Modifier.height(4.dp))
            }
        },
        confirmButton = {
            if (running) {
                Button(
                    onClick = { vm.exporter.cancel() },
                    colors = ButtonDefaults.buttonColors(containerColor = XRed, contentColor = XBg)
                ) { Text("Cancel export") }
            } else {
                Button(
                      onClick = {
                        vm.settings.exportHeight = height
                        vm.settings.exportFps = fps
                        val sMs = if (useRange) ((rangeStartSec.toFloatOrNull() ?: 0f) * 1000f).toLong() else 0L
                        val eMs = if (useRange) ((rangeEndSec.toFloatOrNull() ?: 0f) * 1000f).toLong() else 0L
                        vm.exporter.exportVideo(state.project, height, fps, customName, bitrateMbps, sMs, eMs)
                    },

                    colors = ButtonDefaults.buttonColors(containerColor = XCyan, contentColor = XBg)
                ) { Text("Export MP4", fontWeight = FontWeight.SemiBold) }
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss, enabled = !running) {
                Text(if (ex is ExportManager.State.Done) "Done" else "Close", color = XText)
            }
        }
    )
}
