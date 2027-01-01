package com.jadoonstudio.x.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.jadoonstudio.x.media.AutoCaptions
import com.jadoonstudio.x.StudioViewModel
import com.jadoonstudio.x.core.Catalogs
import com.jadoonstudio.x.core.CommandParser
import com.jadoonstudio.x.core.CommandRegistry
import com.jadoonstudio.x.core.Luts

/**
 * Ctrl+K palette: search every registry command, see args + examples, run them,
 * or flip to natural-language mode. Full keyboard navigation (arrows/Enter/Tab),
 * persistent inline stdout/stderr output line, and command history.
 */
private val paletteHistory = mutableStateListOf<String>()

@Composable
fun CommandPalette(vm: StudioViewModel, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var nlMode by remember { mutableStateOf(false) }
    var selected by remember { mutableIntStateOf(0) }
    var outputLine by remember { mutableStateOf("") }
    var outputOk by remember { mutableStateOf(true) }
    val history = paletteHistory
    var historyIdx by remember { mutableIntStateOf(-1) }
    var tabMatches by remember { mutableStateOf<List<String>>(emptyList()) }
    var tabIdx by remember { mutableIntStateOf(0) }
    val state by vm.editorState.collectAsState()
    val focus = remember { FocusRequester() }
    val results = remember(query) { CommandRegistry.search(query).filterNot { it.id.startsWith("agent.") } }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(query) { selected = 0 }
        val context = LocalContext.current
    var isListening by remember { mutableStateOf(false) }
    var recognizer by remember { mutableStateOf<android.speech.SpeechRecognizer?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            recognizer?.destroy()
            recognizer = null
        }
    }
    fun startVoice() {
        isListening = true
        recognizer?.destroy()
        recognizer = AutoCaptions.listenOnce(
            context = context,
            onResult = { spoken ->
                isListening = false
                if (spoken.isNotBlank()) {
                    nlMode = true
                    query = spoken
                }
            },
            onError = { msg ->
                isListening = false
                outputOk = false
                outputLine = msg
            }
        )
    }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startVoice() else {
            outputOk = false
            outputLine = "Microphone permission required for voice commands"
        }
    }

    fun autocomplete(current: String): String {
        if (tabMatches.isNotEmpty() && current == tabMatches[tabIdx % tabMatches.size]) {
            tabIdx = (tabIdx + 1) % tabMatches.size
            return tabMatches[tabIdx]
        }
        val trimmed = current.trimStart()
        if (trimmed.isEmpty()) {
            val matches = results.map { it.id }
            if (matches.isEmpty()) return current
            tabMatches = matches; tabIdx = 0
            return matches[0]
        }
        val parts = trimmed.split(Regex("\\s+"))
        if (parts.size == 1 && !trimmed.contains("=")) {
            val matches = CommandRegistry.specs
                .map { it.id }
                .filter { it.startsWith(parts[0], ignoreCase = true) }
            if (matches.isEmpty()) return current
            tabMatches = matches; tabIdx = 0
            return matches[0]
        }
        val last = parts.last()
        val prefix = trimmed.dropLast(last.length)
        if (last.contains("=")) {
            val key = last.substringBefore("=").lowercase()
            val valPrefix = last.substringAfter("=")
            val candidates = when (key) {
                "lut" -> Luts.all.map { it.id }
                "preset" -> Catalogs.SFX_PRESETS.map { it.id } + Catalogs.AUDIO_PRESETS.map { it.id } + Catalogs.FX_PRESETS.map { it.id }
                "name", "id" -> state.project.clips.map { it.name }
                "ratio" -> Catalogs.RATIOS.map { it.id }
                "shape" -> Catalogs.SHAPES
                "mask" -> Catalogs.MASKS
                "blend", "mode" -> Catalogs.BLENDS + listOf("voice", "music", "flat")
                "anim" -> Catalogs.ANIMS
                else -> emptyList()
            }
            val matches = candidates
                .filter { it.startsWith(valPrefix, ignoreCase = true) }
                .distinct()
                .map { "$prefix$key=$it" }
            if (matches.isNotEmpty()) {
                tabMatches = matches; tabIdx = 0
                return matches[0]
            }
        }
        return current
    }

    fun runLine(line: String, closeOnSuccess: Boolean = true) {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return
        history.remove(trimmed)
        history.add(0, trimmed)
        if (history.size > 40) history.removeAt(history.lastIndex)
        historyIdx = -1

        val parsed = CommandParser.parse(trimmed)
        if (parsed != null && CommandRegistry.isValid(parsed.verb)) {
            val r = vm.execute(trimmed)
            outputOk = r.ok
            outputLine = (if (r.ok) "✓ " else "✗ ") + r.message.ifBlank { parsed.verb }
            if (r.ok && closeOnSuccess) onDismiss()
        } else {
            vm.naturalLanguage(trimmed)
            outputOk = true
            outputLine = "→ Sent to natural language engine: $trimmed"
            if (closeOnSuccess) onDismiss()
        }
    }

    Column(
        Modifier.fillMaxSize().background(XBg.copy(alpha = 0.98f)).padding(16.dp)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.Escape -> { onDismiss(); true }
                    Key.Tab -> {
                        query = autocomplete(query)
                        true
                    }
                    Key.DirectionDown -> {
                        if (historyIdx >= 0) {
                            historyIdx--
                            query = if (historyIdx >= 0) history[historyIdx] else ""
                        } else {
                            selected = (selected + 1).coerceAtMost((results.size - 1).coerceAtLeast(0))
                        }
                        true
                    }
                    Key.DirectionUp -> {
                        if (query.isEmpty() && history.isNotEmpty() || historyIdx >= 0) {
                            historyIdx = (historyIdx + 1).coerceAtMost(history.lastIndex)
                            query = history[historyIdx]
                        } else {
                            selected = (selected - 1).coerceAtLeast(0)
                        }
                        true
                    }
                    Key.Enter, Key.NumPadEnter -> {
                        if (nlMode) {
                            runLine(query)
                        } else {
                            val parsed = CommandParser.parse(query)
                            if (parsed != null && CommandRegistry.isValid(parsed.verb)) {
                                runLine(query)
                                                        } else {
                                val hit = results.getOrNull(selected)
                                if (hit != null) {
                                    query = hit.example.ifBlank { hit.id }
                                } else {
                                    runLine(query, closeOnSuccess = false)
                                }
                            }
                        }
                        true
                    }
                    else -> false
                }
            }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Commands", color = XText, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
            XChip("Commands", !nlMode) { nlMode = false }
            Spacer(Modifier.width(8.dp))
            XChip("Natural language", nlMode) { nlMode = true }
            Spacer(Modifier.width(8.dp))
            IconAction(Icons.Default.Close, "Close palette", onClick = onDismiss)
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                if (historyIdx != -1) historyIdx = -1
                if (tabMatches.isNotEmpty()) {
                    tabMatches = emptyList()
                    tabIdx = 0
                }
            },
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            placeholder = {
                Text(
                    if (nlMode) "e.g. make it cinematic, split at 5 seconds, add captions…"
                    else "Search ${CommandRegistry.specs.size} commands… (Tab=complete, ↑/↓=history, Enter=run)",
                    color = XMuted, fontSize = 13.sp
                )
            },
                        singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XCyan, unfocusedBorderColor = XLine),
            trailingIcon = {
                XChip(if (isListening) "…" else "Mic", isListening) {
                    if (isListening) {
                        recognizer?.cancel()
                        isListening = false
                    } else {
                        val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                        if (ok) startVoice() else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
            }
        )
        if (outputLine.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (outputOk) XGreen.copy(alpha = 0.14f) else XRed.copy(alpha = 0.16f))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    outputLine,
                    color = if (outputOk) XGreen else XRed,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        if (nlMode) {
            Button(
                onClick = { runLine(query) },
                colors = ButtonDefaults.buttonColors(containerColor = XCyan, contentColor = XBg),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Translate & preview", fontWeight = FontWeight.SemiBold) }
            EmptyHint(
                "Free offline translator: ~60 rules + 40 mood words. No key needed.\n" +
                    "Multi-step edits show a plan you approve before anything changes.\n\n" +
                    "Try: \"make this video cinematic\" · \"add warm colors\" · \"speed up this clip\" · " +
                    "\"make the music quieter\" · \"export in 1080p\" · \"create a dramatic intro\""
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(results, key = { _, s -> s.id }) { i, spec ->
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (i == selected) XSurface2 else XSurface)
                            .clickable { query = spec.example.ifBlank { spec.id } }
                            .padding(12.dp)
                    ) {
                        Row {
                            Text(spec.id, color = XCyan, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Spacer(Modifier.width(8.dp))
                            Text(spec.category, color = XOrange, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                        Text(spec.summary, color = XText, fontSize = 12.sp)
                        if (spec.args.isNotBlank()) Text("args: ${spec.args}", color = XMuted, fontSize = 11.sp)
                        if (spec.example.isNotBlank()) Text(spec.example, color = XMuted, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}
