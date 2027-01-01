package com.jadoonstudio.x.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jadoonstudio.x.StudioViewModel
import com.jadoonstudio.x.agents.AgentAccessMode
import com.jadoonstudio.x.agents.Agents
import com.jadoonstudio.x.agents.BillingGroup
import com.jadoonstudio.x.agents.Providers
import com.jadoonstudio.x.agents.SecretRedactor
import com.jadoonstudio.x.agents.SpecialistAdapters
import com.jadoonstudio.x.agents.SpecialistResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import com.jadoonstudio.x.agents.test
import com.jadoonstudio.x.core.Catalogs
import com.jadoonstudio.x.core.CommandRegistry
import kotlinx.coroutines.launch

/**
 * Jadoon AI Studio — the uncluttered mobile command & agent hub.
 * 4 focused tabs:
 *  - Commands: ALL 104 commands with 1-tap Copy Single, Run, Copy Category, Copy All & Copy AI Prompt
 *  - Quick Run: Single/multi-line runner (exact commands execute directly; typos repair silently) + Recipes
 *  - AI Crew: 14 specialist agents + Director auto-edit + Plan approval
 *  - API Agents: 55 latest 2026 providers (Free, Free Limit, Paid, Video & Audio AI) + Autonomous Control toggle
 */
@Composable

fun AgentsPanel(vm: StudioViewModel, onDismiss: () -> Unit) {
    val tabs = listOf("Chat", "Commands", "Specialists")
    var tab by remember { mutableIntStateOf(0) }

    Column(
        Modifier.fillMaxSize().background(XBg).padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("✦ Jadoon AI", color = XText, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)
                Text(
                    "${CommandRegistry.specs.count { !it.id.startsWith("agent.") }} commands · Chat & Specialists",
                    color = XMuted, fontSize = 11.sp
                )
            }
            IconAction(Icons.Default.Close, "Close Jadoon AI", onClick = onDismiss)
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tabs.forEachIndexed { idx, label ->
                XChip(label, tab == idx) { tab = idx }
            }
        }
        Spacer(Modifier.height(10.dp))

        when (tab) {
            0 -> ChatTab(vm)
            1 -> CommandsTab(vm)
            2 -> ApiAgentsTab(vm)
        }
    }
}

@Composable
private fun CommandsTab(vm: StudioViewModel) {
    val clipboard = LocalClipboardManager.current
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("All") }
        val categories = remember { listOf("All") + CommandRegistry.categories().filterNot { it == "Agents" } }
    val visibleCount = remember { CommandRegistry.specs.count { !it.id.startsWith("agent.") } }
    val items = remember(query, category) {
        CommandRegistry.search(query)
            .filterNot { it.id.startsWith("agent.") }
            .filter { category == "All" || it.category == category }
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search $visibleCount commands…", color = XMuted, fontSize = 13.sp) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XLavender, unfocusedBorderColor = XLine)
        )
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            categories.forEach { cat -> XChip(cat, category == cat) { category = cat } }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(
                label = if (category == "All") "Copy All (${items.size})" else "Copy $category",
                accent = true,
                modifier = Modifier.weight(1f)
            ) {
                clipboard.setText(AnnotatedString(CommandRegistry.exportCommandSet(category)))
                vm.notify("Copied ${items.size} commands")
            }
            PillButton(
                label = "Copy AI Prompt",
                primary = true,
                modifier = Modifier.weight(1f)
            ) {
                clipboard.setText(AnnotatedString(CommandRegistry.externalAiPrompt()))
                vm.notify("Copied full AI instructions")
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            items(items, key = { it.id }) { spec ->
                val sample = spec.example.ifBlank { spec.id }
                GlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(spec.id, color = XLavender, fontWeight = FontWeight.Bold, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                                Text(spec.category, color = XOrange, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Text(spec.summary, color = XText, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
                            if (spec.args.isNotBlank()) {
                                Text(sample, color = XMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(top = 3.dp))
                            }
                        }
                        IconAction(Icons.Default.ContentCopy, "Copy command", tint = XLavender) {
                            clipboard.setText(AnnotatedString(sample))
                            vm.notify("Copied: $sample")
                        }
                        IconAction(Icons.Default.PlayArrow, "Run command", tint = XGreen) {
                            vm.execute(sample)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun QuickRunTab(vm: StudioViewModel) {
    val clipboard = LocalClipboardManager.current
    var input by remember { mutableStateOf("") }
    var blocks by remember { mutableStateOf<List<CommandBlock>>(emptyList()) }
    var blockSeq by remember { mutableIntStateOf(0) }

    var blockSnapshots by remember { mutableStateOf(mapOf<String, com.jadoonstudio.x.core.Project>()) }

    fun pushBlock(cmdText: String, outText: String, ok: Boolean, label: String, before: com.jadoonstudio.x.core.Project? = null) {
        val id = "b${++blockSeq}"
        val status = if (ok) CommandBlockStatus.APPLIED else CommandBlockStatus.FAILED
        blocks = listOf(CommandBlock(id, cmdText, outText, status, label)) + blocks.take(19)
        if (before != null) blockSnapshots = blockSnapshots + (id to before)
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            GlassCard {
                Text("Run Commands (Single or Multi-Line)", color = XText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text("Type one command per line. Exact commands run instantly.", color = XMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.fillMaxWidth().height(112.dp),
                    placeholder = { Text("project.ratio ratio=9:16\nclip.color lut=cinema-pro\nsfx.add preset=whoosh-tight", color = XMuted, fontSize = 12.sp, fontFamily = FontFamily.Monospace) },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XLavender, unfocusedBorderColor = XLine)
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("Run Batch", primary = true, modifier = Modifier.weight(1f)) {
                        val lines = input.lines().map { it.trim() }.filter { it.isNotBlank() }
                        if (lines.isEmpty()) vm.notify("Enter a command first")
                        else {
                            val results = vm.engine.executeBatch(lines, "Jadoon AI")
                            val okCount = results.count { it.ok }
                            pushBlock(
                                lines.joinToString("\n"),
                                results.joinToString("\n") { if (it.ok) "✓ ${it.message}" else "✗ ${it.message}" },
                                okCount == results.size,
                                "Quick Run"
                            )
                            vm.notify("Applied $okCount/${results.size} command(s)")
                        }
                    }
                    PillButton("Copy", accent = true) {
                        clipboard.setText(AnnotatedString(input))
                        vm.notify("Copied command block")
                    }
                }
            }
        }
        item { SectionTitle("1-Tap Starter Recipes") }
        items(Catalogs.AI_RECIPES, key = { it.id }) { recipe ->
            val block = recipe.commands.joinToString("\n")
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(recipe.label, color = XText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(recipe.description, color = XMuted, fontSize = 11.sp)
                    }
                    IconAction(Icons.Default.ContentCopy, "Copy recipe", tint = XLavender) {
                        clipboard.setText(AnnotatedString(block))
                        vm.notify("Copied ${recipe.label}")
                    }
                    PillButton("Run", primary = true) {
                        val before = vm.editorState.value.project
                        val results = vm.engine.executeBatch(recipe.commands, recipe.label)
                        val after = vm.editorState.value.project
                        val okCount = results.count { it.ok }
                        val clipDiff = after.clips.size - before.clips.size
                        val diffLabel = if (clipDiff == 0) "modified" else if (clipDiff > 0) "+$clipDiff clip(s)" else "$clipDiff clip(s)"
                        pushBlock(
                            block,
                            "[$diffLabel]\n" + results.joinToString("\n") { if (it.ok) "✓ ${it.message}" else "✗ ${it.message}" },
                            okCount == results.size,
                            recipe.label,
                            before
                        )
                        vm.notify("${recipe.label}: $okCount/${results.size} applied ($diffLabel)")
                    }
                }
                Text(
                    block,
                    color = XLavender.copy(alpha = 0.85f),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
        item {
            CommandBlocksView(
                blocks = blocks,
                modifier = Modifier.height(260.dp),
                onApprove = { blk ->
                    val lines = blk.command.lines().map { it.trim() }.filter { it.isNotBlank() }
                    val res = vm.engine.executeBatch(lines, blk.sourceLabel)
                    blocks = blocks.map {
                        if (it.id == blk.id) it.copy(
                            status = if (res.all { r -> r.ok }) CommandBlockStatus.APPLIED else CommandBlockStatus.FAILED,
                            output = res.joinToString("\n") { r -> if (r.ok) "✓ ${r.message}" else "✗ ${r.message}" }
                        ) else it
                    }
                },
                onUndo = { blk ->
                    val snap = blockSnapshots[blk.id]
                    if (snap != null) {
                        vm.engine.adoptProject(snap, resetHistory = false)
                        blockSnapshots = blockSnapshots - blk.id
                    } else {
                        vm.execute("undo")
                    }
                    blocks = blocks.map { if (it.id == blk.id) it.copy(status = CommandBlockStatus.UNDONE) else it }
                },
                onRerun = { blk ->
                    val lines = blk.command.lines().map { it.trim() }.filter { it.isNotBlank() }
                    val res = vm.engine.executeBatch(lines, blk.sourceLabel)
                    pushBlock(
                        blk.command,
                        res.joinToString("\n") { r -> if (r.ok) "✓ ${r.message}" else "✗ ${r.message}" },
                        res.all { r -> r.ok },
                        "Re-run"
                    )
                }
            )
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun CrewTab(vm: StudioViewModel) {
    val plans by vm.plans.collectAsState()
    var intent by remember { mutableStateOf("") }
    val safeIntent = intent.replace("\"", "'")

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = intent,
            onValueChange = { intent = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Goal: e.g. punchy travel reel, moody teal, vertical…", color = XMuted, fontSize = 13.sp) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XLavender, unfocusedBorderColor = XLine)
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { vm.execute("agent.auto $safeIntent") },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = XPurple, contentColor = XText),
            shape = RoundedCornerShape(14.dp)
        ) { Text("🎬 Director Auto-Edit Pipeline", fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(8.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (plans.isNotEmpty()) {
                item { SectionTitle("Pending Plans") }
                items(plans, key = { it.id }) { plan ->
                    GlassCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(plan.title, color = XText, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Text(plan.source, color = XOrange, fontSize = 10.sp)
                        }
                        Text(plan.summary, color = XMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
                        Column(
                            Modifier.fillMaxWidth().padding(top = 8.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(XSurface)
                                .border(1.dp, XLine, RoundedCornerShape(10.dp))
                                .padding(8.dp)
                        ) {
                            plan.commands.forEach { line ->
                                Text(line, color = XLavender, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { vm.execute("agent.approve id=${plan.id}") },
                                colors = ButtonDefaults.buttonColors(containerColor = XGreen, contentColor = XBg),
                                enabled = plan.commands.isNotEmpty()
                            ) { Text("Approve (${plan.commands.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                            OutlinedButton(onClick = { vm.execute("agent.reject id=${plan.id}") }) {
                                Text("Reject", color = XRed, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
            item { SectionTitle("14 Specialist Agents") }
            items(Agents.roles, key = { it.id }) { role ->
                GlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(role.emoji, fontSize = 20.sp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(role.label, color = XText, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(role.tagline, color = XMuted, fontSize = 11.sp)
                        }
                        PillButton("Ask", accent = true) {
                            vm.execute("agent.run role=${role.id} intent=\"$safeIntent\"")
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ApiAgentsTab(vm: StudioViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = vm.settings
    var group by remember { mutableStateOf<BillingGroup?>(BillingGroup.VIDEO_AI) }
    var selectedId by remember { mutableStateOf(s.providerId) }
    var apiKey by remember { mutableStateOf(s.apiKey()) }
    var modelOverride by remember { mutableStateOf(s.model) }
    var rememberKey by remember { mutableStateOf(s.rememberKey) }
    var accessMode by remember { mutableStateOf(s.agentAccessMode) }
    var testing by remember { mutableStateOf(false) }
    var specPrompt by remember { mutableStateOf("") }
    var specMediaUrl by remember { mutableStateOf("") }
    var specRunning by remember { mutableStateOf(false) }
    val specialistIds = remember { setOf("runway", "kling", "elevenlabs", "deepgram", "assemblyai", "shotstack", "twelvelabs") }
    val selected = Providers.preset(selectedId)
    val list = remember(group) { Providers.byGroup(group) }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            GlassCard {
                Text("Active Agent: ${selected.label}", color = XLavender, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(selected.description.ifBlank { selected.model }, color = XMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
                Spacer(Modifier.height(8.dp))
                if (selected.id != "local") {
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it; s.setApiKey(it) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("API Key (encrypted if saved)", fontSize = 11.sp) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XLavender, unfocusedBorderColor = XLine)
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = modelOverride,
                        onValueChange = { modelOverride = it; s.model = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Model (default: ${selected.model})", fontSize = 11.sp) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XLavender, unfocusedBorderColor = XLine)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                        Switch(
                            checked = rememberKey,
                            onCheckedChange = { rememberKey = it; s.rememberKey = it; if (it) s.setApiKey(apiKey) },
                            colors = SwitchDefaults.colors(checkedThumbColor = XText, checkedTrackColor = XPurple)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Remember key on device (Keystore encrypted)", color = XMuted, fontSize = 11.sp)
                    }
                    Text(
                        "Key badge: ${SecretRedactor.maskKey(apiKey)}",
                        color = if (apiKey.isBlank()) XMuted else XGreen,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    Spacer(Modifier.height(6.dp))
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                        PillButton(if (testing) "Testing…" else "Verify Key", primary = true, modifier = Modifier.weight(1f)) {
                            if (!testing) scope.launch {
                                testing = true
                                val res = runCatching {
                                Providers.test(s.baseUrl.ifBlank { selected.baseUrl }, modelOverride.ifBlank { selected.model }, selected.kind, apiKey)
                                }.getOrElse { "Failed: ${SecretRedactor.redact(it.message.orEmpty()).take(140)}" }
                                vm.notify(res)
                                testing = false
                            }
                        }
                        if (selected.signupUrl.isNotBlank()) {
                                IconAction(Icons.AutoMirrored.Filled.OpenInNew, "Get API Key", tint = XLavender) {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(selected.signupUrl))) }
                            }
                        }
                    }
                    if (selected.id.lowercase() in specialistIds) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = specPrompt,
                            onValueChange = { specPrompt = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = {
                                Text(
                                    when (selected.id.lowercase()) {
                                        "elevenlabs" -> "Voice script text"
                                        "shotstack" -> "Timeline JSON"
                                        else -> "Prompt (video/caption)"
                                    },
                                    fontSize = 11.sp
                                )
                            },
                            singleLine = false,
                            maxLines = 3,
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XLavender, unfocusedBorderColor = XLine)
                        )
                            if (selected.id.lowercase() in setOf("runway", "deepgram", "assemblyai", "twelvelabs")) {
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = specMediaUrl,
                                onValueChange = { specMediaUrl = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Media URL (https://…)", fontSize = 11.sp) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XLavender, unfocusedBorderColor = XLine)
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        PillButton(
                            if (specRunning) "Running…" else "Run ${selected.label}",
                            accent = true,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (!specRunning && apiKey.isNotBlank()) scope.launch {
                                specRunning = true
                                val res = withContext(Dispatchers.IO) {
                                    when (selected.id.lowercase()) {
                                        "runway" -> SpecialistAdapters.executeJson(
                                            SpecialistAdapters.buildRunwayRequest(apiKey, specPrompt, specMediaUrl)
                                        )
                                        "kling" -> SpecialistAdapters.executeJson(
                                            SpecialistAdapters.buildKlingRequest(apiKey, specPrompt)
                                        )
                                        "elevenlabs" -> {
                                            val outMp3 = File(context.cacheDir, "eleven_${System.currentTimeMillis()}.mp3")
                                            SpecialistAdapters.executeAudio(
                                                SpecialistAdapters.buildElevenLabsRequest(apiKey, "", specPrompt),
                                                outMp3
                                            )
                                        }
                                        "deepgram" -> SpecialistAdapters.executeJson(
                                            SpecialistAdapters.buildDeepgramUrlRequest(apiKey, specMediaUrl)
                                        )
                                        "assemblyai" -> SpecialistAdapters.executeJson(
                                            SpecialistAdapters.buildAssemblyAiRequest(apiKey, specMediaUrl)
                                        )
                                        "twelvelabs" -> SpecialistAdapters.executeJson(
                                            SpecialistAdapters.buildTwelveLabsSearchRequest(apiKey, specMediaUrl, specPrompt)
                                        )
                                            else -> SpecialistAdapters.executeJson(
                                            SpecialistAdapters.buildShotstackRequest(apiKey, specPrompt.ifBlank { "{\"tracks\":[]}" })
                                        )
                                    }
                                }
                                when (res) {
                                    is SpecialistResult.Json -> vm.notify("${selected.label}: ${res.body.take(120)}")
                                    is SpecialistResult.AudioFile -> vm.notify("Saved voiceover: ${res.file.name}")
                                    is SpecialistResult.Error -> vm.notify("${selected.label} error: ${res.message}")
                                }
                                specRunning = false
                            } else if (apiKey.isBlank()) {
                                vm.notify("Paste your ${selected.label} API key first")
                            }
                        }
                    }
                } else {
                    Text("No API key required — runs 100% free & offline with built-in local brains.", color = XGreen, fontSize = 11.sp)
                }
            }
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                XChip("All (${Providers.presets.size})", group == null) { group = null }
                BillingGroup.entries.forEach { bg ->
                    val count = Providers.byGroup(bg).size
                    XChip("${bg.label} ($count)", group == bg) { group = bg }
                }
            }
        }
        items(list, key = { it.id }) { p ->
            val isSel = p.id == selectedId
            GlassCard(
                modifier = Modifier.clickable {
                    selectedId = p.id
                    s.providerId = p.id
                    modelOverride = ""
                    s.model = ""
                }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.label, color = if (isSel) XLavender else XText, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(p.description.ifBlank { p.model }, color = XMuted, fontSize = 11.sp)
                    }
                    Text(
                        p.freeTier.ifBlank { p.billingGroup.label },
                        color = when (p.billingGroup) {
                            BillingGroup.FREE -> XGreen
                            BillingGroup.FREE_LIMIT -> XLavender
                            BillingGroup.VIDEO_AI -> XOrange
                            BillingGroup.PAID -> XMuted
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

