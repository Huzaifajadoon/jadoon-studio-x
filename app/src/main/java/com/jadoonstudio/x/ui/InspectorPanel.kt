package com.jadoonstudio.x.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jadoonstudio.x.StudioViewModel
import com.jadoonstudio.x.core.ClipKind
import com.jadoonstudio.x.core.EASING_PRESETS
import com.jadoonstudio.x.core.Luts

private val SWATCHES = listOf("#FFFFFF", "#0B0E14", "#22D3EE", "#F59E0B", "#FFD700", "#F87171", "#34D399", "#A78BFA")

/**
 * Property editor for the selected clip. EVERY control dispatches a
 * registry command — there is no direct state mutation anywhere here.
 */
@Composable
fun InspectorPanel(vm: StudioViewModel, modifier: Modifier = Modifier) {
    val state by vm.editorState.collectAsState()
    val clip = state.selected
    if (clip == null) {
        EmptyHint(
            "Select a clip on the timeline to edit it.\n\n" +
                "Tip: long-press a clip for split / duplicate / delete. Drag to move, edge handles to trim, pinch to zoom.",
            modifier
        )
        return
    }
    val id = clip.id
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("${clip.kind.name.lowercase().replaceFirstChar { it.uppercase() }} · ${clip.name}", color = XCyan, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.execute("clip.split id=$id") }) { Text("Split", color = XText, fontSize = 12.sp) }
            OutlinedButton(onClick = { vm.execute("clip.duplicate id=$id") }) { Text("Duplicate", color = XText, fontSize = 12.sp) }
            OutlinedButton(onClick = { vm.execute("clip.delete id=$id") }) { Text("Delete", color = XRed, fontSize = 12.sp) }
        }

        if (clip.kind == ClipKind.TEXT) {
            SectionTitle("Text")
            var text by remember(clip.id, clip.text) { mutableStateOf(clip.text) }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Content (tap ✓ to apply)", fontSize = 11.sp) },
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XCyan, unfocusedBorderColor = XLine),
                trailingIcon = {
                    IconAction(androidx.compose.material.icons.Icons.Default.Check, "Apply text", tint = XCyan) {
                        vm.execute("clip.text id=$id text=\"${text.replace("\"", "'")}\"")
                    }
                }
            )
            CommandSlider(vm, "Font size", clip.fontSizeSp, 8f..120f, { "${it.toInt()}sp" }) { "clip.text id=$id size=${it.toInt()}" }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                XChip("Bold", clip.bold) { vm.execute("clip.text id=$id bold=${!clip.bold}") }
                XChip("Background", clip.bgColorHex.isNotBlank()) {
                    vm.execute("clip.text id=$id bg=${if (clip.bgColorHex.isBlank()) "#000000" else "\"\""}")
                }
            }
            ColorRow("Text color", clip.textColorHex) { vm.execute("clip.text id=$id color=$it") }
            if (clip.bgColorHex.isNotBlank()) {
                ColorRow("Background color", clip.bgColorHex) { vm.execute("clip.text id=$id bg=$it") }
            }
        }

        if (clip.kind == ClipKind.SHAPE) {
            SectionTitle("Shape")
            ColorRow("Fill", clip.shapeColorHex) { vm.execute("clip.shape id=$id color=$it") }
        }

        if (clip.kind == ClipKind.VIDEO || clip.kind == ClipKind.IMAGE) {
            SectionTitle("Look · 36 procedural LUTs")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                XChip("None", clip.lut == "none") { vm.execute("clip.color id=$id lut=none") }
                Luts.all.forEach { lut ->
                    XChip(lut.label, clip.lut == lut.id) { vm.execute("clip.color id=$id lut=${lut.id}") }
                }
            }
            CommandSlider(vm, "Brightness", clip.brightness, 0.2f..2.5f) { "clip.color id=$id brightness=$it" }
            CommandSlider(vm, "Contrast", clip.contrast, 0.2f..2.5f) { "clip.color id=$id contrast=$it" }
            CommandSlider(vm, "Saturation", clip.saturation, 0f..3f) { "clip.color id=$id saturation=$it" }

            SectionTitle("Crop %")
            CommandSlider(vm, "Left", clip.cropL, 0f..45f, { "${it.toInt()}%" }) { "clip.crop id=$id l=$it" }
            CommandSlider(vm, "Right", clip.cropR, 0f..45f, { "${it.toInt()}%" }) { "clip.crop id=$id r=$it" }
            CommandSlider(vm, "Top", clip.cropT, 0f..45f, { "${it.toInt()}%" }) { "clip.crop id=$id t=$it" }
            CommandSlider(vm, "Bottom", clip.cropB, 0f..45f, { "${it.toInt()}%" }) { "clip.crop id=$id b=$it" }
        }

        if (clip.kind == ClipKind.VIDEO || clip.kind == ClipKind.AUDIO) {
            SectionTitle("Speed & sound")
            CommandSlider(vm, "Speed", clip.speed, 0.25f..4f, { "%.2fx".format(it) }) { "clip.speed id=$id v=$it" }
            CommandSlider(vm, "Volume", clip.volume, 0f..2f, { "%.2f".format(it) }) { "clip.volume id=$id v=$it" }
            XChip(if (clip.muted) "Muted" else "Mute", clip.muted) { vm.execute("clip.mute id=$id on=${!clip.muted}") }
        }

        SectionTitle("Transform")
        CommandSlider(vm, "Scale", clip.scale, 0.05f..4f, { "%.2fx".format(it) }) { "clip.transform id=$id scale=$it" }
        CommandSlider(vm, "Rotation", clip.rotation, -180f..180f, { "${it.toInt()}°" }) { "clip.transform id=$id rot=$it" }
        CommandSlider(vm, "Opacity", clip.opacity, 0f..1f, { "${(it * 100).toInt()}%" }) { "clip.transform id=$id opacity=$it" }
        CommandSlider(vm, "Position X", clip.offsetX, -0.5f..0.5f) { "clip.transform id=$id x=$it" }
        CommandSlider(vm, "Position Y", clip.offsetY, -0.5f..0.5f) { "clip.transform id=$id y=$it" }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            XChip("Flip H", clip.flipH) { vm.execute("clip.transform id=$id fliph=${!clip.flipH}") }
            XChip("Flip V", clip.flipV) { vm.execute("clip.transform id=$id flipv=${!clip.flipV}") }
        }

        SectionTitle("Motion")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.execute("clip.fade id=$id dir=in dur=600") }) { Text("Fade in", color = XText, fontSize = 12.sp) }
            OutlinedButton(onClick = { vm.execute("clip.fade id=$id dir=out dur=600") }) { Text("Fade out", color = XText, fontSize = 12.sp) }
            OutlinedButton(onClick = { vm.execute("kf.add id=$id") }) { Text("+ Keyframe", color = XCyan, fontSize = 12.sp) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            EASING_PRESETS.forEach { p ->
                XChip(p.label, clip.kfCurve == p.curve) { vm.execute("kf.easing id=$id preset=${p.id}") }
            }
        }
        if (clip.kfs.isNotEmpty()) {
            Text("${clip.kfs.size} keyframes", color = XMuted, fontSize = 11.sp)
            OutlinedButton(onClick = { vm.execute("kf.clear id=$id") }) { Text("Clear keyframes", color = XRed, fontSize = 12.sp) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ColorRow(label: String, current: String, onPick: (String) -> Unit) {
    Column {
        Text(label, color = XMuted, fontSize = 12.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SWATCHES.forEach { hex ->
                XChip(hex, current.equals(hex, ignoreCase = true)) { onPick(hex) }
            }
        }
    }
}
