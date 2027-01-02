package com.jadoonstudio.x.ui

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import android.Manifest
import android.graphics.Bitmap
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import java.io.File
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.jadoonstudio.x.StudioViewModel
import com.jadoonstudio.x.core.Catalogs
import com.jadoonstudio.x.core.ClipKind
import com.jadoonstudio.x.core.EASING_PRESETS
import com.jadoonstudio.x.core.Luts
import com.jadoonstudio.x.media.AudioLoudness
import com.jadoonstudio.x.media.AutoCaptions
import com.jadoonstudio.x.media.BezierSpeed
import com.jadoonstudio.x.media.FontCatalog
import com.jadoonstudio.x.media.FrameGrab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SWATCHES = listOf("#FFFFFF", "#07030D", "#9B5CFF", "#D6BCFF", "#34D399", "#FBBF24", "#F87171", "#38BDF8")

/**
 * Uncluttered tabbed mobile Inspector. EVERY control dispatches a registry
 * command — zero direct state mutation anywhere.
 */
@Composable
fun InspectorPanel(vm: StudioViewModel, modifier: Modifier = Modifier) {
    val state by vm.editorState.collectAsState()
    val clip = state.selected
    val tabs = listOf("Transform", "Color & FX", "Text", "Crop & Mask", "Audio & SFX", "Motion", "Actions")
    var tab by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showScope by remember { mutableStateOf(false) }
    var liveFrame by remember { mutableStateOf<Bitmap?>(null) }
    var isDictating by remember { mutableStateOf(false) }
        var isRecordingVo by remember { mutableStateOf(false) }
    var voRecorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var voFile by remember { mutableStateOf<File?>(null) }
    val voMicLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.notify("Mic enabled — tap Record VO again") else vm.notify("Mic permission denied")
    }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { voRecorder?.stop() }
            runCatching { voRecorder?.release() }
        }
    }
    fun stopVoiceover() {
        val f = voFile
        val ok = runCatching { voRecorder?.stop() }.isSuccess
        runCatching { voRecorder?.release() }
        voRecorder = null
        voFile = null
        isRecordingVo = false
        if (ok && f != null && f.exists() && f.length() > 0L) {
            vm.importMediaAsync(listOf(Uri.fromFile(f).toString()), rippleVideo = false)
            vm.notify("Voiceover added to timeline")
        } else {
            f?.delete()
            vm.notify("Voiceover too short or failed")
        }
    }
    fun startVoiceover() {
        val dir = File(context.filesDir, "voiceovers").apply { mkdirs() }
        val f = File(dir, "vo_${System.currentTimeMillis()}.m4a")
        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        val started = runCatching {
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioSamplingRate(44100)
            rec.setAudioEncodingBitRate(128_000)
            rec.setOutputFile(f.absolutePath)
            rec.prepare()
            rec.start()
        }.isSuccess
        if (started) {
            voRecorder = rec
            voFile = f
            isRecordingVo = true
            vm.notify("Recording voiceover...")
        } else {
            runCatching { rec.release() }
            f.delete()
            vm.notify("Could not start microphone")
        }
    }
    val frameKey = "${state.project.id}|${(state.playheadMs / 250L)}|${clip?.lut}|${clip?.brightness}|${clip?.contrast}|${clip?.saturation}"
    LaunchedEffect(tab, showScope, frameKey) {
        if (tab == 1) {
            liveFrame = withContext(Dispatchers.Default) {
                runCatching { FrameGrab.grab(context, state.project, state.playheadMs, targetHeight = 160) }.getOrNull()
            }
        }
    }

    fun startDictation() {
        isDictating = true
        AutoCaptions.listenOnce(
            context = context,
            onResult = { line ->
                isDictating = false
                AutoCaptions.toScriptCommand(listOf(line))?.let { cmd ->
                    vm.execute(cmd)
                    vm.notify("Caption added: $line")
                }
            },
            onError = { msg ->
                isDictating = false
                vm.notify(msg)
            }
        )
    }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startDictation() else vm.notify("Microphone permission required for voice captions")
    }

    if (clip == null) {
        EmptyHint(
            "Tap a clip on the timeline to edit it with Transform, 101 LUTs, 100 FX, Masks, Blend Modes, Chroma Key, 3-Band EQ, 100 SFX & Keyframes.",
            modifier.background(XSurface)
        )
        return
    }
    val id = clip.id

    Column(modifier.fillMaxWidth().background(XSurface)) {
        // Tab bar
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { i, label ->
                XChip(label, tab == i) { tab = i }
            }
        }

        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "${clip.kind.name.lowercase().replaceFirstChar { it.uppercase() }} · ${clip.name}",
                color = XLavender, fontWeight = FontWeight.Bold, fontSize = 13.sp
            )

            when (tab) {
                0 -> { // Transform & Blend
                    CommandSlider(vm, "Scale", clip.scale, 0.05f..4f, { "%.2fx".format(it) }) { "clip.transform id=$id scale=$it" }
                    CommandSlider(vm, "Rotation", clip.rotation, -180f..180f, { "${it.toInt()}°" }) { "clip.transform id=$id rot=$it" }
                    CommandSlider(vm, "Tilt X (3D)", clip.tiltX, -60f..60f, { "${it.toInt()}°" }) { "clip.transform id=$id tiltx=$it" }
                    CommandSlider(vm, "Tilt Y (3D)", clip.tiltY, -60f..60f, { "${it.toInt()}°" }) { "clip.transform id=$id tilty=$it" }
                    CommandSlider(vm, "Opacity", clip.opacity, 0f..1f, { "${(it * 100).toInt()}%" }) { "clip.transform id=$id opacity=$it" }
                    CommandSlider(vm, "Position X", clip.offsetX, -0.5f..0.5f) { "clip.transform id=$id x=$it" }
                    CommandSlider(vm, "Position Y", clip.offsetY, -0.5f..0.5f) { "clip.transform id=$id y=$it" }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        XChip("Flip H", clip.flipH) { vm.execute("clip.transform id=$id fliph=${!clip.flipH}") }
                        XChip("Flip V", clip.flipV) { vm.execute("clip.transform id=$id flipv=${!clip.flipV}") }
                    }
                    SectionTitle("Blend Mode (16)")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Catalogs.BLENDS.forEach { mode ->
                            XChip(mode, clip.blendMode == mode) { vm.execute("clip.blend id=$id mode=$mode") }
                        }
                    }
                }

                1 -> { // Color, VFX, FX & Chroma Key
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        XChip(if (showScope) "Hide RGB Scope" else "Show RGB Scope", showScope) { showScope = !showScope }
                    }
                    if (showScope) {
                        RgbHistogramScope(sourceFrame = liveFrame)
                    }
                    LiveLutStrip(
                        sourceFrame = liveFrame,
                        selectedLut = clip.lut,
                        onSelect = { lutId -> vm.execute("clip.color id=$id lut=$lutId") }
                        )
                        val lutPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> 
                        if (uri != null) {
                            runCatching {
                                val dir = File(context.filesDir, "luts").apply { mkdirs() }
                                val out = File(dir, "lut_${System.currentTimeMillis()}.cube")
                                context.contentResolver.openInputStream(uri)?.use { input ->
                                    out.outputStream().use { input.copyTo(it) }
                                }
                                if (com.jadoonstudio.x.media.LutBitmap.loadCubeFile(out.absolutePath, out)) {
                                    vm.execute("clip.color id=$id lut=\"cube:${out.absolutePath}\"")
                                    vm.notify("Custom .cube LUT applied")
                                } else {
                                    out.delete()
                                    vm.notify("Invalid .cube LUT file")
                                }
                            }.onFailure { vm.notify("Could not import .cube LUT") }
                        }
                    }
                    PillButton("Import .cube LUT") { lutPicker.launch(arrayOf("*/*")) }
                    CommandSlider(vm, "Brightness", clip.brightness, 0.2f..2.5f) { "clip.color id=$id brightness=$it" }
                    CommandSlider(vm, "Contrast", clip.contrast, 0.2f..2.5f) { "clip.color id=$id contrast=$it" }
                    CommandSlider(vm, "Saturation", clip.saturation, 0f..3f) { "clip.color id=$id saturation=$it" }
                    CommandSlider(vm, "Temperature", clip.temperature, -100f..100f, { "${it.toInt()}" }) { "clip.color id=$id temp=$it" }
                    CommandSlider(vm, "Tint", clip.tint, -100f..100f, { "${it.toInt()}" }) { "clip.color id=$id tint=$it" }
                    SectionTitle("VFX & Stylize")
                    CommandSlider(vm, "Hue", clip.hue, -180f..180f, { "${it.toInt()}°" }) { "clip.vfx id=$id hue=$it" }
                    CommandSlider(vm, "Blur", clip.blur, 0f..20f, { "%.1fpx".format(it) }) { "clip.vfx id=$id blur=$it" }
                    CommandSlider(vm, "Vignette", clip.vignette, 0f..100f, { "${it.toInt()}%" }) { "clip.vfx id=$id vignette=$it" }
                    CommandSlider(vm, "Sharpen", clip.sharpen, 0f..100f, { "${it.toInt()}%" }) { "clip.vfx id=$id sharpen=$it" }
                    CommandSlider(vm, "Grain", clip.grain, 0f..100f, { "${it.toInt()}%" }) { "clip.vfx id=$id grain=$it" }
                                        SectionTitle("FX Presets (${Catalogs.FX_PRESETS.size})")
                    SearchablePresetRow(
                        placeholder = "Search FX…",
                        items = listOf(Triple("none", "None", clip.fxPreset == "none")) +
                            Catalogs.FX_PRESETS.map { Triple(it.id, it.label, clip.fxPreset == it.id) },
                        onPick = { presetId -> vm.execute("clip.fx id=$id preset=$presetId") }
                    )

                    SectionTitle("Chroma Key (Green Screen)")
                    XChip(if (clip.chromaEnabled) "Chroma ON" else "Chroma OFF", clip.chromaEnabled) {
                        vm.execute("clip.chroma id=$id on=${!clip.chromaEnabled}")
                    }
                    if (clip.chromaEnabled) {
                        CommandSlider(vm, "Tolerance", clip.chromaTolerance, 1f..100f, { "${it.toInt()}" }) { "clip.chroma id=$id on=true tol=$it" }
                        CommandSlider(vm, "Feather", clip.chromaFeather, 0f..50f, { "${it.toInt()}" }) { "clip.chroma id=$id on=true feather=$it" }
                        CommandSlider(vm, "Spill Suppress", clip.chromaSpill, 0f..100f, { "${it.toInt()}%" }) { "clip.chroma id=$id on=true spill=$it" }
                    }
                }

                2 -> { // Text & Shape
                    if (clip.kind == ClipKind.TEXT) {
                        var text by remember(id) { mutableStateOf(clip.text) }
                        LaunchedEffect(id, clip.text) {
                            if (text != clip.text) text = clip.text
                        }
                        LaunchedEffect(id, text) {
                            if (text == clip.text) return@LaunchedEffect
                            delay(450)
                            vm.execute("clip.text id=$id text=\"${text.replace("\"", "'")}\"")
                        }
                        OutlinedTextField(
                            value = text,
                            onValueChange = { next -> text = next },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Text (auto-saves after pause)", fontSize = 11.sp) },
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XLavender, unfocusedBorderColor = XLine),
                            trailingIcon = {
                                IconAction(Icons.Default.Check, "Apply text", tint = XLavender) {
                                    vm.execute("clip.text id=$id text=\"${text.replace("\"", "'")}\"")
                                }
                            }
                        )
                        SectionTitle("Font (${Catalogs.FONTS.size})")
                            SearchablePresetRow(
                            "Search fonts...",
                            remember(Catalogs.FONTS, clip.fontFamily) {
                                Catalogs.FONTS.map { f -> Triple(f, f, clip.fontFamily.equals(f, ignoreCase = true)) }
                            }
                        ) { vm.execute("clip.text id=$id font=\"$it\"") }
                                                    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                            if (uri != null) {
                                runCatching {
                                    val dir = File(context.filesDir, "fonts").apply { mkdirs() }
                                    val out = File(dir, "custom_${System.currentTimeMillis()}.ttf")
                                    context.contentResolver.openInputStream(uri)?.use { input ->
                                        out.outputStream().use { input.copyTo(it) }
                                    }
                                    if (out.exists() && out.length() > 0L) {
                                        vm.execute("clip.text id=$id font=\"file:${out.absolutePath}\"")
                                        vm.notify("Custom font applied")
                                    }
                                }.onFailure { vm.notify("Could not import font") }
                            }
                        }
                        PillButton("Import .ttf / .otf Font") { fontPicker.launch(arrayOf("*/*")) }
                        SectionTitle("Google Fonts (tap to download)")
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FontCatalog.entries.forEach { fe ->
                                val isCached = FontCatalog.cachedFontRef(context, fe.id) != null
                                XChip(if (isCached) fe.displayName else "${fe.displayName} ↓", clip.fontFamily.contains(fe.id)) {
                                    vm.notify("Loading ${fe.displayName}...")
                                    scope.launch {
                                        val ref = withContext(Dispatchers.IO) { FontCatalog.ensureDownloaded(context, fe.id) }
                                        if (ref != null) {
                                            vm.execute("clip.text id=$id font=\"$ref\"")
                                            vm.notify("Applied ${fe.displayName}")
                                        } else {
                                            vm.notify("Could not download ${fe.displayName}")
                                        }
                                    }
                                }
                            }
                        }

                        CommandSlider(vm, "Size", clip.fontSizeSp, 8f..140f, { "${it.toInt()}sp" }) { "clip.text id=$id size=${it.toInt()}" }
                        CommandSlider(vm, "Glow", clip.glowBlur, 0f..60f, { "${it.toInt()}px" }) { "clip.text id=$id glow=${it.toInt()}" }
                        CommandSlider(vm, "Shadow", clip.shadowBlur, 0f..60f, { "${it.toInt()}px" }) { "clip.text id=$id shadow=${it.toInt()}" }
                        CommandSlider(vm, "Stroke", clip.strokeWidth, 0f..12f, { "${it.toInt()}px" }) { "clip.text id=$id stroke=$it" }
                        CommandSlider(vm, "Letter Spacing", clip.letterSpacing, -4f..24f, { "%.1f".format(it) }) { "clip.text id=$id spacing=$it" }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            XChip("Bold", clip.bold) { vm.execute("clip.text id=$id bold=${!clip.bold}") }
                            XChip("Pill BG", clip.bgColorHex.isNotBlank()) {
                                vm.execute("clip.text id=$id bg=${if (clip.bgColorHex.isBlank()) "#160C28" else "\"\""}")
                            }
                            XChip(if (isDictating) "Listening…" else "Dictate Captions", isDictating) {
                                if (!isDictating) {
                                    val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                    if (hasMic) startDictation() else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        }
                        ColorRow("Text Color", clip.textColorHex) { vm.execute("clip.text id=$id color=$it") }
                    } else if (clip.kind == ClipKind.SHAPE) {
                        SectionTitle("Shapes (16)")
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Catalogs.SHAPES.forEach { sh ->
                                XChip(sh, clip.shapeType == sh) { vm.execute("clip.shape id=$id type=$sh") }
                            }
                        }
                        ColorRow("Fill Color", clip.shapeColorHex) { vm.execute("clip.shape id=$id color=$it") }
                    } else {
                        EmptyHint("Select a Text or Shape clip to edit typography & vector styles.")
                    }
                }

                3 -> { // Crop & Mask
                    SectionTitle("Crop (%)")
                    CommandSlider(vm, "Left", clip.cropL, 0f..45f, { "${it.toInt()}%" }) { "clip.crop id=$id l=$it" }
                    CommandSlider(vm, "Right", clip.cropR, 0f..45f, { "${it.toInt()}%" }) { "clip.crop id=$id r=$it" }
                    CommandSlider(vm, "Top", clip.cropT, 0f..45f, { "${it.toInt()}%" }) { "clip.crop id=$id t=$it" }
                    CommandSlider(vm, "Bottom", clip.cropB, 0f..45f, { "${it.toInt()}%" }) { "clip.crop id=$id b=$it" }
                    SectionTitle("Mask Shape (10)")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Catalogs.MASKS.forEach { m ->
                            XChip(m, clip.mask == m) { vm.execute("clip.mask id=$id shape=$m") }
                        }
                    }
                    CommandSlider(vm, "Mask Feather", clip.maskFeather, 0f..40f, { "${it.toInt()}px" }) { "clip.mask id=$id feather=$it" }
                    CommandSlider(vm, "Corner Radius", clip.cornerRadius, 0f..120f, { "${it.toInt()}px" }) { "clip.mask id=$id radius=$it" }
                }

                4 -> { // Audio, EQ & SFX
                    CommandSlider(vm, "Speed", clip.speed, 0.1f..8f, { "%.2fx".format(it) }) { "clip.speed id=$id v=$it" }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        BezierSpeed.presets.forEach { preset ->
                            val avg = BezierSpeed.sample(0.5f, preset)
                            XChip(preset.label, kotlin.math.abs(clip.speed - avg) < 0.05f) {
                                vm.execute("clip.speed id=$id v=${"%.2f".format(avg)}")
                                vm.notify("Ramp '${preset.label}' applied (${"%.2f".format(avg)}x mid)")
                            }
                        }
                    }
                    CommandSlider(vm, "Volume", clip.volume, 0f..2f, { "${(it * 100).toInt()}%" }) { "clip.volume id=$id v=$it" }
                    CommandSlider(vm, "Pan (L/R)", clip.pan, -100f..100f, { "${it.toInt()}" }) { "audio.pan id=$id v=$it" }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        XChip(if (clip.muted) "Muted" else "Mute", clip.muted) { vm.execute("clip.mute id=$id on=${!clip.muted}") }
                        XChip("Voice EQ", clip.isolateMode == "voice") { vm.execute("audio.isolate id=$id mode=${if (clip.isolateMode == "voice") "flat" else "voice"}") }
                        XChip("Music EQ", clip.isolateMode == "music") { vm.execute("audio.isolate id=$id mode=${if (clip.isolateMode == "music") "flat" else "music"}") }
  }
                    SectionTitle("3-Band EQ (dB)")
                    CommandSlider(vm, "Low (Bass)", clip.eqLow, -12f..12f, { "${it.toInt()} dB" }) { "audio.eq id=$id low=$it" }
                    CommandSlider(vm, "Mid (Voice)", clip.eqMid, -12f..12f, { "${it.toInt()} dB" }) { "audio.eq id=$id mid=$it" }
                    CommandSlider(vm, "High (Air)", clip.eqHigh, -12f..12f, { "${it.toInt()} dB" }) { "audio.eq id=$id high=$it" }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PillButton("Duck BGM", accent = true) { vm.execute("audio.duck level=0.35") }
                                                PillButton("Normalize -14") {
                            val u = clip.uri
                            if (u.isNullOrBlank()) {
                                vm.execute("audio.normalize id=$id target=-14")
                            } else {
                                vm.notify("Measuring loudness...")
                                scope.launch {
                                    val report = withContext(Dispatchers.IO) {
                                        AudioLoudness.analyze(context, u, clip.sourceOffsetMs, clip.durationMs)
                                    }
                                    val gain = report?.recommendedGain(-14f)
                                    if (report != null && gain != null) {
                                        vm.execute("clip.volume id=$id v=${"%.2f".format(gain)}")
                                        vm.notify("Loudness ${"%.1f".format(report.lufsApprox)} LUFS · peak ${"%.1f".format(report.peakDb)} dB → ${"%.2f".format(gain)}x")
                                    } else {
                                        vm.execute("audio.normalize id=$id target=-14")
                                    }
                                }
                            }
                        }
                    }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PillButton(
                            if (isRecordingVo) "Stop & Add VO" else "Record Voiceover",
                            accent = !isRecordingVo,
                            danger = isRecordingVo
                        ) {
                            if (isRecordingVo) {
                                stopVoiceover()
                            } else {
                                val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                if (hasMic) startVoiceover() else voMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    }
                    SectionTitle("Synthesized SFX (100)")
                                        SearchablePresetRow(
                        "Search SFX...",
                        remember(Catalogs.SFX_PRESETS) {
                            Catalogs.SFX_PRESETS.map { sfx -> Triple(sfx.id, sfx.label, false) }
                        }
                    ) { vm.execute("sfx.add preset=$it") }
                }

                5 -> { // Motion, Anim & Transitions
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PillButton("Fade In") { vm.execute("clip.fade id=$id dir=in dur=600") }
                        PillButton("Fade Out") { vm.execute("clip.fade id=$id dir=out dur=600") }
                        PillButton("+ Keyframe", accent = true) { vm.execute("kf.add id=$id") }
                    }
                    BezierCurveEditor(
                        curve = clip.kfCurve,
                        onCurveChange = { pts ->
                            val csv = pts.joinToString(",") { "%.3f".format(it) }
                            vm.execute("kf.easing id=$id curve=$csv")
                        }
                    )
                    SectionTitle("Animation (14)")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Catalogs.ANIMS.forEach { a ->
                            XChip(a, clip.anim == a) { vm.execute("clip.anim id=$id anim=$a") }
                        }
                    }
                    SectionTitle("Entry Transition (101)")
                                        SearchablePresetRow(
                        "Search entry transitions...",
                        remember(Catalogs.TRANSITIONS, clip.transitionIn) {
                            Catalogs.TRANSITIONS.map { tr -> Triple(tr.id, tr.label, clip.transitionIn == tr.id) }
                        }
                    ) { vm.execute("clip.transition id=$id in=$it") }
                    SectionTitle("Exit Transition (101)")
                                        SearchablePresetRow(
                        "Search exit transitions...",
                        remember(Catalogs.TRANSITIONS, clip.transitionOut) {
                            Catalogs.TRANSITIONS.map { tr -> Triple(tr.id, tr.label, clip.transitionOut == tr.id) }
                        }
                    ) { vm.execute("clip.transition id=$id out=$it") }
                    CommandSlider(vm, "Transition Duration", clip.transitionDurMs.toFloat(), 100f..3000f, { "${it.toInt()}ms" }) {
                        "clip.transition id=$id dur=${it.toInt()}"
                    }
                    if (clip.kfs.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${clip.kfs.size} keyframes", color = XMuted, fontSize = 11.sp)
                            PillButton("Clear KFs", danger = true) { vm.execute("kf.clear id=$id") }
                        }
                    }
                }

                6 -> { // Quick Actions
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PillButton("Split") { vm.execute("clip.split id=$id") }
                        PillButton("Split All", accent = true) { vm.execute("clip.split_all") }
                        PillButton("Trim L") { vm.execute("clip.trim_left id=$id") }
                        PillButton("Trim R") { vm.execute("clip.trim_right id=$id") }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PillButton("Duplicate") { vm.execute("clip.duplicate id=$id") }
                        PillButton("Extract Audio") { vm.execute("clip.extract_audio id=$id") }
                        PillButton("Layer ↑") { vm.execute("clip.layer_up id=$id") }
                        PillButton("Layer ↓") { vm.execute("clip.layer_down id=$id") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PillButton("Reset Clip") { vm.execute("clip.reset id=$id") }
                        PillButton("Delete", danger = true) { vm.execute("clip.delete id=$id") }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ColorRow(label: String, current: String, onPick: (String) -> Unit) {
    var showWheel by remember { mutableStateOf(false) }
    Column {
        Text(label, color = XMuted, fontSize = 11.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            XChip("Wheel…", false) { showWheel = true }
            SWATCHES.forEach { hex ->
                XChip(hex, current.equals(hex, ignoreCase = true)) { onPick(hex) }
            }
        }
    }
    if (showWheel) {
        ColorWheelModal(
            title = label,
            initialHex = current,
            onDismiss = { showWheel = false },
            onApply = { hex ->
                showWheel = false
                onPick(hex)
            }
        )
    }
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

private fun measureRmsGain(ctx: Context, uriStr: String, offsetMs: Long, durMs: Long, targetDb: Float): Float? {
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
        if (trackIdx < 0) return null
        ext.selectTrack(trackIdx)
        ext.seekTo(offsetMs * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        val fmt = ext.getTrackFormat(trackIdx)
        codec = MediaCodec.createDecoderByType(mime).apply {
            configure(fmt, null, null, 0)
            start()
        }
        val info = MediaCodec.BufferInfo()
        val endUs = (offsetMs + durMs.coerceAtLeast(500L)) * 1000L
        var sumSq = 0.0
        var count = 0L
        var inputDone = false
        var outputDone = false
        var guard = 0
        while (!outputDone && guard++ < 6000) {
            if (!inputDone) {
                val inIdx = codec.dequeueInputBuffer(5_000L)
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
            val outIdx = codec.dequeueOutputBuffer(info, 5_000L)
            if (outIdx >= 0) {
                if (info.size > 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)!!
                    outBuf.position(info.offset)
                    outBuf.limit(info.offset + info.size)
                    val sBuf = outBuf.order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    while (sBuf.hasRemaining()) {
                        val v = sBuf.get() / 32768.0
                        sumSq += v * v
                        count++
                    }
                }
                codec.releaseOutputBuffer(outIdx, false)
                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
            }
        }
        if (count < 100L) return null
        val rms = kotlin.math.sqrt(sumSq / count).coerceAtLeast(1e-5)
        val curDb = (20.0 * kotlin.math.log10(rms)).toFloat()
        Math.pow(10.0, ((targetDb - curDb) / 20.0)).toFloat().coerceIn(0.25f, 2f)
    } catch (_: Throwable) {
        null
    } finally {
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        runCatching { ext.release() }
    }
}


