package com.jadoonstudio.x.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jadoonstudio.x.StudioViewModel
import com.jadoonstudio.x.core.CommandParser
import com.jadoonstudio.x.core.CommandRegistry

/**
 * Ctrl+K palette: search every registry command, see args + examples, run them,
 * or flip to natural-language mode. Full keyboard navigation (arrows/Enter).
 */
@Composable
fun CommandPalette(vm: StudioViewModel, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var nlMode by remember { mutableStateOf(false) }
    var selected by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    val results = remember(query) { CommandRegistry.search(query).take(40) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(query) { selected = 0 }

    fun runLine(line: String) {
        val parsed = CommandParser.parse(line)
        if (parsed != null && CommandRegistry.isValid(parsed.verb)) {
            vm.execute(line)
            onDismiss()
        } else if (line.isNotBlank()) {
            vm.naturalLanguage(line)
            onDismiss()
        }
    }

    Column(
        Modifier.fillMaxSize().background(XBg.copy(alpha = 0.98f)).padding(16.dp)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.Escape -> { onDismiss(); true }
                    Key.DirectionDown -> { selected = (selected + 1).coerceAtMost((results.size - 1).coerceAtLeast(0)); true }
                    Key.DirectionUp -> { selected = (selected - 1).coerceAtLeast(0); true }
                    Key.Enter, Key.NumPadEnter -> {
                        if (nlMode) runLine(query)
                        else results.getOrNull(selected)?.let { runLine(it.example.ifBlank { it.id }) }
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
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            placeholder = {
                Text(
                    if (nlMode) "e.g. make it cinematic, split at 5 seconds, add captions…"
                    else "Search ${CommandRegistry.specs.size} commands… (type a full command to run it directly)",
                    color = XMuted, fontSize = 13.sp
                )
            },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XCyan, unfocusedBorderColor = XLine)
        )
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
                            .clickable { runLine(spec.example.ifBlank { spec.id }) }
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
