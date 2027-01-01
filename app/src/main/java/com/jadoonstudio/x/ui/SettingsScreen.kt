package com.jadoonstudio.x.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jadoonstudio.x.StudioViewModel
import com.jadoonstudio.x.agents.AgentAccessMode
import com.jadoonstudio.x.agents.Agents
import com.jadoonstudio.x.agents.Providers
import com.jadoonstudio.x.agents.SecretRedactor
import com.jadoonstudio.x.agents.fetchModels
import com.jadoonstudio.x.agents.fetchRemotePresetsJson
import com.jadoonstudio.x.agents.test
import com.jadoonstudio.x.core.Catalogs
import com.jadoonstudio.x.core.CommandRegistry
import com.jadoonstudio.x.core.Luts
import kotlinx.coroutines.launch

/**
 * Zero-login settings. The ONLY credential in the whole app is an optional
 * provider API key: session-only by default, Keystore-encrypted when the
 * user explicitly opts into "remember key". Never logged, never in projects.
 */
@Composable
fun SettingsScreen(vm: StudioViewModel, onBack: () -> Unit) {
    val s = vm.settings
    val scope = rememberCoroutineScope()
    var providerId by remember { mutableStateOf(s.providerId) }
    var baseUrl by remember { mutableStateOf(s.baseUrl) }
    var model by remember { mutableStateOf(s.model) }
    var apiKey by remember { mutableStateOf(s.apiKey()) }
    var rememberKey by remember { mutableStateOf(s.rememberKey) }
    var aiTranslate by remember { mutableStateOf(s.aiTranslate) }
    var accessMode by remember { mutableStateOf(s.agentAccessMode) }
    var externalControl by remember { mutableStateOf(s.externalControlEnabled) }
    var height by remember { mutableIntStateOf(s.exportHeight) }
    var fps by remember { mutableIntStateOf(s.exportFps) }
    var menu by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var fetchingModels by remember { mutableStateOf(false) }
    var liveModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var remoteUrl by remember { mutableStateOf(s.remotePresetsUrl) }
    var syncingPresets by remember { mutableStateOf(false) }
    var presetsVersion by remember { mutableIntStateOf(0) }
    var macroVersion by remember { mutableIntStateOf(0) }
    val macros = remember(macroVersion) { vm.macroStore.all() }
    val activePresets = remember(presetsVersion) { Providers.activePresets() }
    val preset = remember(providerId, presetsVersion) { Providers.preset(providerId) }

    Column(Modifier.fillMaxSize().background(XBg)) {
        Row(
            Modifier.fillMaxWidth().background(XSurface).padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconAction(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = onBack)
            Text("Settings", color = XText, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.padding(horizontal = 8.dp))
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SectionTitle("AI provider — optional, everything works without a key")
            Box {
                OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(preset.label, color = XText, modifier = Modifier.weight(1f))
                    Text("▾", color = XCyan)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = XSurface2) {
                        activePresets.forEach { p ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(p.label, color = if (p.id == providerId) XCyan else XText, fontSize = 14.sp)
                                    if (p.freeTier.isNotBlank()) Text(p.freeTier, color = XGreen, fontSize = 11.sp)
                                }
                            },
                            onClick = {
                                providerId = p.id
                                s.providerId = p.id
                                baseUrl = s.baseUrl
                                model = s.model
                                apiKey = s.apiKey()
                                liveModels = emptyList()
                                menu = false
                            }
                        )
                    }
                }
            }
            if (providerId != "local") {
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it; s.baseUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Base URL override", fontSize = 11.sp) },
                    placeholder = { Text(preset.baseUrl.ifBlank { "https://your-endpoint/v1" }, color = XMuted, fontSize = 13.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XCyan, unfocusedBorderColor = XLine)
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it; s.model = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Model override", fontSize = 11.sp) },
                    placeholder = { Text(preset.model.ifBlank { "model-name" }, color = XMuted, fontSize = 13.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XCyan, unfocusedBorderColor = XLine)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                fetchingModels = true
                                val res = runCatching {
                                    Providers.fetchModels(baseUrl.ifBlank { preset.baseUrl }, preset.kind, apiKey)
                                }
                                res.onSuccess { list ->
                                    liveModels = list
                                    vm.notify(if (list.isEmpty()) "No models returned" else "Loaded ${list.size} models")
                                }.onFailure { err ->
                                    vm.notify("Refresh failed: ${SecretRedactor.redact(err.message.orEmpty()).take(120)}")
                                }
                                fetchingModels = false
                            }
                        },
                        enabled = !fetchingModels
                    ) { Text(if (fetchingModels) "Refreshing…" else "Refresh Models", color = XLavender, fontSize = 12.sp) }
                }
                if (liveModels.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        liveModels.forEach { m ->
                            XChip(m, model == m) {
                                model = m
                                s.model = m
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it; s.setApiKey(it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("API key (masked)", fontSize = 11.sp) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XCyan, unfocusedBorderColor = XLine)
                )
                Text(
                    "Stored preview: ${SecretRedactor.maskKey(apiKey)}",
                    color = if (apiKey.isBlank()) XMuted else XGreen,
                    fontSize = 11.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        AgentAccessMode.READ_ONLY to "Read Only",
                        AgentAccessMode.ASK_BEFORE_APPLY to "Ask First",
                        AgentAccessMode.AUTO_ALLOW to "Auto Allow"
                    ).forEach { (mode, label) ->
                        XChip(label, accessMode == mode) {
                            accessMode = mode
                            s.agentAccessMode = mode
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = rememberKey,
                        onCheckedChange = { v ->
                            rememberKey = v
                            s.rememberKey = v
                            if (v) s.setApiKey(apiKey)
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = XBg, checkedTrackColor = XCyan)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Remember key (encrypted via Android Keystore).\nOff = session-only, forgotten when the app closes.",
                        color = XMuted, fontSize = 12.sp
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = aiTranslate,
                        onCheckedChange = { aiTranslate = it; s.aiTranslate = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = XBg, checkedTrackColor = XCyan)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Use provider for natural language too (agents always use it when set)", color = XMuted, fontSize = 12.sp)
                }
                Button(
                    onClick = {
                        scope.launch {
                            testing = true
                            val result = runCatching {
                                Providers.test(
                                    baseUrl.ifBlank { preset.baseUrl },
                                    model.ifBlank { preset.model },
                                    preset.kind,
                                    apiKey
                                )
                            }.getOrElse { "Failed: ${SecretRedactor.redact(it.message.orEmpty()).take(160)}" }
                            vm.notify(result)
                            testing = false
                        }
                    },
                    enabled = !testing,
                    colors = ButtonDefaults.buttonColors(containerColor = XCyan, contentColor = XBg),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (testing) "Testing…" else "Test connection", fontWeight = FontWeight.SemiBold) }
            } else {
                    EmptyHint("Offline mode is selected: built-in rules handle simple edits with no key, no network, and no login. Select a provider above for full Chat.")
            }

                        SectionTitle("Remote provider presets (optional)")
            OutlinedTextField(
                value = remoteUrl,
                onValueChange = { remoteUrl = it; s.remotePresetsUrl = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Presets JSON URL (https://…)", fontSize = 11.sp) },
                placeholder = { Text("Optional — leave blank to use built-in defaults", color = XMuted, fontSize = 12.sp) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XCyan, unfocusedBorderColor = XLine)
            )
            OutlinedButton(
                onClick = {
                    scope.launch {
                        syncingPresets = true
                        val res = runCatching {
                            val raw = Providers.fetchRemotePresetsJson(remoteUrl)
                            val count = Providers.applyRemoteJson(raw)
                            if (count > 0) {
                                s.remotePresetsJson = raw
                                presetsVersion++
                            }
                            count
                        }
                        res.onSuccess { count ->
                            vm.notify(if (count > 0) "Synced $count preset(s)" else "No valid presets in JSON — using built-in defaults")
                        }.onFailure { err ->
                            vm.notify("Sync failed: ${SecretRedactor.redact(err.message.orEmpty()).take(120)} — using offline defaults")
                        }
                        syncingPresets = false
                    }
                },
                enabled = !syncingPresets && remoteUrl.isNotBlank()
            ) { Text(if (syncingPresets) "Syncing…" else "Sync Presets", color = XLavender, fontSize = 12.sp) }

            SectionTitle("Export defaults")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(480, 720, 1080, 2160).forEach { h ->
                    XChip(if (h == 2160) "4K" else "${h}p", height == h) { height = h; s.exportHeight = h }
                }
            }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Catalogs.FPS_LIST.forEach { f ->
                    XChip("$f fps", fps == f) { fps = f; s.exportFps = f }
                }
            }
                        Text("Default frame rate (24/25/30/48/50/60 fps) is applied during export.", color = XMuted, fontSize = 11.sp)

                        Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = externalControl,
                    onCheckedChange = { externalControl = it; s.externalControlEnabled = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = XBg, checkedTrackColor = XCyan)
                )
                Spacer(Modifier.width(8.dp))
                Text("Allow jadoonx://run deep links (external control)", color = XMuted, fontSize = 12.sp)
            }
            
            SectionTitle("Macros")
            if (macros.isEmpty()) {
                EmptyHint("No macros yet. Record any sequence of edits with macro.record name=\"My Look\", then macro.stop — replay it on any project.")
            } else {
                macros.forEach { (name, lines) ->
                    Row(
                        Modifier.fillMaxWidth().background(XSurface).padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(name, color = XText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text("${lines.size} commands", color = XMuted, fontSize = 11.sp)
                        }
                        IconAction(Icons.Default.PlayArrow, "Run macro", tint = XCyan) {
                            vm.execute("macro.run name=\"${name.replace("\"", "'")}\"")
                        }
                        IconAction(Icons.Default.Delete, "Delete macro", tint = XRed) {
                            vm.execute("macro.delete name=\"${name.replace("\"", "'")}\"")
                            macroVersion++
                        }
                    }
                }
            }

            SectionTitle("About")
            Text(
                "Jadoon Studio X v1.0.0 — native Kotlin + Jetpack Compose video editor.\n" +
                    "${CommandRegistry.specs.count { !it.id.startsWith("agent.") }} commands · ${Luts.all.size} procedural LUTs · ${Providers.presets.size} provider presets.\n" +
                    "Zero login. Zero ads. Your media never leaves the device unless you ask an optional AI provider for a plan.\n\n" +
                    "Credits: the command-engine concept descends from hzf-tv (web) and hzf-tv-android by Huzaifa Jadoon.",
                color = XMuted, fontSize = 12.sp, lineHeight = 18.sp
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

