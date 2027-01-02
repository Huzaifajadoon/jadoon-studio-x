package com.jadoonstudio.x

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jadoonstudio.x.agents.AgentAccessMode
import com.jadoonstudio.x.agents.AgentPlan
import com.jadoonstudio.x.agents.BillingGroup
import com.jadoonstudio.x.agents.ChatTurn
import com.jadoonstudio.x.agents.Crew
import com.jadoonstudio.x.agents.Providers
import com.jadoonstudio.x.agents.SecretRedactor
import com.jadoonstudio.x.agents.chatMessages
import com.jadoonstudio.x.chat.ChatAssistant
import com.jadoonstudio.x.chat.ChatBlockStatus
import com.jadoonstudio.x.chat.ChatMessage
import com.jadoonstudio.x.core.ClipKind
import com.jadoonstudio.x.core.CmdResult
import com.jadoonstudio.x.core.Cue
import com.jadoonstudio.x.core.EditorState
import com.jadoonstudio.x.core.Engine
import com.jadoonstudio.x.core.EngineHost
import com.jadoonstudio.x.core.MacroStore
import com.jadoonstudio.x.core.Srt
import com.jadoonstudio.x.data.MacroStoreImpl
import com.jadoonstudio.x.data.ProjectStore
import com.jadoonstudio.x.data.SettingsStore
import com.jadoonstudio.x.media.ExportManager
import com.jadoonstudio.x.media.FrameGrab
import com.jadoonstudio.x.media.MediaProbe
import com.jadoonstudio.x.media.MediaSaver
import com.jadoonstudio.x.media.PreviewController
import com.jadoonstudio.x.media.UrlImporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The single EngineHost implementation: wires the pure engine to Android
 * (players, storage, exporters, agents). Every UI control, palette entry,
 * agent plan, deep link and broadcast funnels through [execute].
 */
class StudioViewModel(app: Application) : AndroidViewModel(app), EngineHost {

    val settings = SettingsStore(app)
    val projectStore = ProjectStore(app)
    val macroStore = MacroStoreImpl(app)

    val engine = Engine(this)

    private val _editorState = MutableStateFlow(engine.state)
    val editorState: StateFlow<EditorState> = _editorState

    private val _notifications = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val notifications: SharedFlow<String> = _notifications

    private val _lastResult = MutableStateFlow<CmdResult?>(null)
    val lastResult: StateFlow<CmdResult?> = _lastResult

    private val _plans = MutableStateFlow<List<AgentPlan>>(emptyList())
    val plans: StateFlow<List<AgentPlan>> = _plans

    val preview = PreviewController(app, engine, viewModelScope)
    val exporter = ExportManager(app, viewModelScope) { notify(it) }
    val crew: Crew = Crew(
        engine, viewModelScope,
        settings = { settings.crewSettings() },
        onPlan = { _plans.value = crew.plans() },
        onNote = { notify(it) }
    )

    private val _projectList = MutableStateFlow(projectStore.list())
    val projectList: StateFlow<List<ProjectStore.Entry>> = _projectList

        /** NL plan awaiting approval (substantial multi-command edits). */
    private val _nlPlan = MutableStateFlow<List<String>?>(null)
    val nlPlan: StateFlow<List<String>?> = _nlPlan

    /** Standalone Chat state (completely separate from Crew/Agents). */
    private val _chatMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages
    private val _chatBusy = MutableStateFlow(false)
    val chatBusy: StateFlow<Boolean> = _chatBusy
    private val _chatDraft = MutableStateFlow("")
    val chatDraft: StateFlow<String> = _chatDraft
    private var chatSeq = 0

        val exportState: StateFlow<ExportManager.State> = exporter.state
    private var autosaveJob: kotlinx.coroutines.Job? = null
    
    private val externalBridge: (String) -> Unit = { raw ->
        val lines = raw.lines().filter { it.isNotBlank() }
        val results = if (lines.size > 1) engine.executeBatch(lines, "external") else listOf(engine.execute(raw))
        results.firstOrNull { !it.ok }?.let { notify("External: ${it.message}") }
            ?: notify("External command applied (${lines.size})")
    }

    init {
        engine.addListener { s ->
            _editorState.value = s
            preview.refresh()
            val proj = s.project
            val isUntouchedBlank = proj.clips.isEmpty() && proj.name == "Untitled" && !engine.canUndo
            if (!isUntouchedBlank) {
                autosaveJob?.cancel()
                autosaveJob = viewModelScope.launch {
                    kotlinx.coroutines.delay(3000L)
                    val snapshot = engine.state.project
                    if (snapshot.clips.isNotEmpty() || snapshot.name != "Untitled" || engine.canUndo) {
                        withContext(Dispatchers.IO) { runCatching { projectStore.save(snapshot) } }
                        refreshProjects()
                    }
                }
            }
        }
        
        XApp.attach(externalBridge)
    }

    /** THE entry point for UI / palette / keyboard / macros. */
    fun execute(line: String): CmdResult {
        val r = engine.execute(line)
        _lastResult.value = r
        if (!r.ok && r.message.isNotBlank()) notify(r.message)
        return r
    }

    fun executeBatch(lines: List<String>, label: String = "batch"): List<CmdResult> =
        engine.executeBatch(lines, label)

    /** Free natural language: single simple commands run; big edits ask first. */
    fun naturalLanguage(input: String) {
        viewModelScope.launch {
            val cmds = crew.nlCommands(input)
            when {
                cmds.isEmpty() -> notify(
     "Could not understand \"$input\" — try 'make it cinematic', 'split at 5s', 'add captions', or open the Commands tab to browse all ${com.jadoonstudio.x.core.CommandRegistry.specs.size} commands."
                )
                cmds.size == 1 -> execute(cmds[0])
                else -> _nlPlan.value = cmds
            }
        }
    }

    fun approveNl() {
        val cmds = _nlPlan.value ?: return
        _nlPlan.value = null
        executeBatch(cmds, "natural language")
        notify("Applied ${cmds.size} commands (one undo step)")
    }

    fun rejectNl() {
        _nlPlan.value = null
        notify("Edit discarded")
    }

        /** SEND intent → Scriptwriter draft (plan, still needs approval). */
    fun shareToScriptwriter(text: String) {
        crew.run("scriptwriter", text)
        notify("Shared text sent to Scriptwriter — review the plan in Agents")
    }

    fun setChatDraft(text: String) {
        _chatDraft.value = text
    }

    fun clearChat() {
        _chatMessages.value = emptyList()
    }

    fun sendChat(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty() || _chatBusy.value) return
        _chatDraft.value = ""
        val userMsg = ChatMessage(id = "c${++chatSeq}", isUser = true, text = text)
        _chatMessages.value = _chatMessages.value + userMsg
        _chatBusy.value = true

        viewModelScope.launch {
            val preset = Providers.preset(settings.providerId)
            val key = settings.apiKey()
            val baseUrl = settings.baseUrl.ifBlank { preset.baseUrl }
            val model = settings.model.ifBlank { preset.model }
            val canCallRemote = settings.providerId != "local" &&
                preset.billingGroup != BillingGroup.VIDEO_AI &&
                (key.isNotBlank() || !preset.needsKey) &&
                baseUrl.isNotBlank()

            val turns = buildList {
                add(ChatTurn("user", ChatAssistant.buildEditorContext(engine.state)))
                _chatMessages.value.takeLast(10).forEach { m ->
                    add(ChatTurn(if (m.isUser) "user" else "assistant", m.text))
                }
            }

            var replyText = ""
            var rawCmds: List<String> = emptyList()
            var sourceLabel = "Offline rules"
            var fallbackNote: String? = null

            if (canCallRemote) {
                runCatching {
                    Providers.chatMessages(
                        baseUrl = baseUrl,
                        model = model,
                        kind = preset.kind,
                        apiKey = key,
                        system = ChatAssistant.buildSystemPrompt(),
                        turns = turns
                    )
                }.onSuccess { reply ->
                    rawCmds = ChatAssistant.extractCommands(reply)
                    replyText = ChatAssistant.stripCommandBlock(reply)
                    sourceLabel = preset.label
                }.onFailure { err ->
                    fallbackNote = "Provider error: ${SecretRedactor.redact(err.message.orEmpty()).take(100)} — used offline fallback."
                }
            }

            if (sourceLabel == "Offline rules") {
                rawCmds = ChatAssistant.offlineFallback(text, engine.state)
                replyText = when {
                    rawCmds.isNotEmpty() -> fallbackNote ?: "Offline match ready to review."
                    fallbackNote != null -> fallbackNote
                    else -> "No provider key set. Try a simple edit (e.g. 'make it cinematic', 'split at 5s') or add a provider key in Settings for full chat."
                }
            }

            val (allowedCmds, diffSummary) = ChatAssistant.gateCommands(rawCmds, settings.agentAccessMode)
            val status = if (allowedCmds.isNotEmpty()) ChatBlockStatus.PENDING_APPROVAL else ChatBlockStatus.NONE
            val botMsg = ChatMessage(
                id = "c${++chatSeq}",
                isUser = false,
                text = replyText.ifBlank { if (allowedCmds.isNotEmpty()) "Here's the edit plan — tap Approve to apply." else "Done." },
                proposedCommands = allowedCmds,
                status = status,
                source = sourceLabel,
                diffSummary = diffSummary
            )
            _chatMessages.value = _chatMessages.value + botMsg
            _chatBusy.value = false
        }
    }

    fun approveChatMessage(id: String) {
        if (settings.agentAccessMode == AgentAccessMode.READ_ONLY) {
            notify("Read-Only mode is ON — switch to Ask First or Auto Allow in Settings to apply edits")
            return
        }
        val target = _chatMessages.value.firstOrNull { it.id == id } ?: return
        if (target.proposedCommands.isEmpty() || target.status != ChatBlockStatus.PENDING_APPROVAL) return
        val results = executeBatch(target.proposedCommands, "Chat")
        val okCount = results.count { it.ok }
        _chatMessages.value = _chatMessages.value.map {
            if (it.id == id) it.copy(status = ChatBlockStatus.APPLIED) else it
        }
        notify("Chat: applied $okCount/${target.proposedCommands.size} command(s) (one undo step)")
    }

    fun discardChatMessage(id: String) {
        _chatMessages.value = _chatMessages.value.map {
            if (it.id == id) it.copy(status = ChatBlockStatus.DISCARDED) else it
        }
    }

        fun flushAutosave() {
        autosaveJob?.cancel()
        autosaveJob = null
        val snapshot = engine.state.project
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { projectStore.save(snapshot) }
        }
    }

    fun refreshProjects() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { projectStore.list() }
            _projectList.value = loaded
        }
    }

    // ---- EngineHost -------------------------------------------------------

    private val durationCache = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val kindCache = java.util.concurrent.ConcurrentHashMap<String, ClipKind>()

    /** Pre-probes media metadata on Dispatchers.IO before executing import.media on the main thread. */
    fun importMediaAsync(uris: List<String>, rippleVideo: Boolean = false) {
        viewModelScope.launch {
            val probed = withContext(Dispatchers.IO) {
                uris.map { uri ->
                    val k = MediaProbe.kind(getApplication(), uri)
                    val d = MediaProbe.durationMs(getApplication(), uri)
                    kindCache[uri] = k
                    durationCache[uri] = d
                    uri to k
                }
            }
            var hasVideo = false
            probed.forEach { (uri, kind) ->
                if (kind == ClipKind.VIDEO) hasVideo = true
                execute("import.media uri=\"$uri\"")
            }
            if (rippleVideo && hasVideo) execute("timeline.ripple")
        }
    }

    override fun probeDurationMs(uri: String): Long =
        durationCache.getOrPut(uri) { MediaProbe.durationMs(getApplication(), uri) }

    override fun probeKind(uri: String): ClipKind =
        kindCache.getOrPut(uri) { MediaProbe.kind(getApplication(), uri) }
    override fun setPlaying(playing: Boolean) = preview.setPlaying(playing)
    override fun requestSeek(ms: Long) = preview.seek(ms)

    override fun exportVideo(height: Int, fps: Int) {
        settings.exportHeight = height
        settings.exportFps = fps
        exporter.exportVideo(engine.state.project, height, fps)
    }

    override fun exportSrt() {
        viewModelScope.launch {
            val cues = engine.state.project.clips
                .filter { it.isCaption && it.text.isNotBlank() }
                .sortedBy { it.startMs }
                .mapIndexed { i, c -> Cue(i + 1, c.startMs, c.endMs, c.text) }
            if (cues.isEmpty()) { notify("No captions to export — add captions first"); return@launch }
            val saved = withContext(Dispatchers.IO) {
                MediaSaver.saveText(getApplication(), Srt.serialize(cues), "${engine.state.project.name}.srt", "application/x-subrip")
            }
            notify("SRT saved ✓ ${saved.displayPath}")
        }
    }

    override fun exportFrame(ms: Long) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                val bmp = FrameGrab.grab(getApplication(), engine.state.project, ms)
                MediaSaver.savePng(getApplication(), bmp, "${engine.state.project.name}_frame_$ms.png")
            }
            notify("Frame saved ✓ ${saved.displayPath}")
        }
    }

    override fun exportMeta() {
        viewModelScope.launch {
            val meta = engine.state.project.meta
            if (meta.isEmpty()) { notify("No metadata yet — ask the Metadata agent"); return@launch }
            val text = meta.entries.joinToString("\n\n") { "${it.key.uppercase()}\n${it.value}" }
            val saved = withContext(Dispatchers.IO) {
                MediaSaver.saveText(getApplication(), text, "${engine.state.project.name}_meta.txt")
            }
            notify("Metadata saved ✓ ${saved.displayPath}")
        }
    }

    override fun saveProject(): String {
        val id = projectStore.save(engine.state.project)
        refreshProjects()
        return "Saved '${engine.state.project.name}' (id ${id.take(8)})"
    }

        override fun loadProject(id: String): Boolean {
        val clean = id.trim()
        if (clean.isEmpty()) return false
        val full = projectStore.list().firstOrNull { it.id == clean || it.id.startsWith(clean) }?.id ?: clean
        val p = projectStore.load(full) ?: return false
        engine.adoptProject(p)
        return true
    }

    override fun deleteProject(id: String): Boolean {
        val clean = id.trim()
        if (clean.isEmpty()) return false
        val full = projectStore.list().firstOrNull { it.id == clean || it.id.startsWith(clean) }?.id ?: clean
        val ok = projectStore.delete(full)
        refreshProjects()
        return ok
    }
    
    override fun listProjects(): String {
        val l = projectStore.list()
        return if (l.isEmpty()) "No saved projects yet"
        else l.joinToString("\n") { "${it.id.take(8)} — ${it.name} (${it.clips} clips)" }
    }

    override fun agentRun(role: String, intent: String) = crew.run(role, intent)
    override fun agentAuto(intent: String) = crew.auto(intent)
    override fun agentApprove(id: String) {
        crew.approve(id)
        _plans.value = crew.plans()
    }
    override fun agentReject(id: String) {
        crew.reject(id)
        _plans.value = crew.plans()
    }
    override fun agentList(): String = crew.list()

    val urlImportState: StateFlow<UrlImporter.State> = UrlImporter.state

    fun cancelUrlImport() {
        UrlImporter.cancel()
        notify("URL import cancelled")
    }

    override fun importUrl(url: String, startMs: Long, endMs: Long, quality: String): String {
        if (UrlImporter.state.value is UrlImporter.State.Running) {
            return "A URL download is already running"
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                UrlImporter.download(getApplication(), url)
            }
            res.onSuccess { (uri, name) ->
                val kind = withContext(Dispatchers.IO) { MediaProbe.kind(getApplication(), uri) }
                val dur = withContext(Dispatchers.IO) { MediaProbe.durationMs(getApplication(), uri) }
                kindCache[uri] = kind
                durationCache[uri] = dur
                val beforeIds = engine.state.project.clips.map { it.id }.toSet()
                execute("import.media uri=\"$uri\"")
                val added = engine.state.project.clips.firstOrNull { it.id !in beforeIds }
                if (added != null) {
                    val safeStart = startMs.coerceAtLeast(0L)
                    if (safeStart > 0L) {
                    execute("clip.trim_left id=${added.id} at=${added.startMs + safeStart}")
                    }
                    if (endMs > safeStart) {
                        execute("clip.resize id=${added.id} dur=${endMs - safeStart}")
                    }
                }
                notify("Imported from URL: $name")
            }.onFailure { err ->
                notify("URL import failed: ${err.message?.take(120)}")
            }
        }
        return "Downloading direct media link..."
    }

    override fun notify(msg: String) {
        _notifications.tryEmit(msg)
    }

    override fun playheadMs(): Long = engine.state.playheadMs
    override fun macros(): MacroStore = macroStore

    override fun onCleared() {
        XApp.detach(externalBridge)
        preview.release()
        super.onCleared()
    }
}
