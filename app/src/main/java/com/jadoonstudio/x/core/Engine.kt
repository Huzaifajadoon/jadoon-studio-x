package com.jadoonstudio.x.core

data class CmdResult(val ok: Boolean, val message: String)

internal fun ok(m: String) = CmdResult(true, m)
internal fun err(m: String) = CmdResult(false, m)

interface MacroStore {
    fun all(): Map<String, List<String>>
    fun put(name: String, lines: List<String>)
    fun delete(name: String)
}

/** Platform side-effects the pure engine cannot do itself (media, IO, agents). */
interface EngineHost {
    fun probeDurationMs(uri: String): Long
    fun probeKind(uri: String): ClipKind
    fun setPlaying(playing: Boolean)
    fun requestSeek(ms: Long)
    fun exportVideo(height: Int, fps: Int)
    fun exportSrt()
    fun exportFrame(ms: Long)
    fun exportMeta()
    fun saveProject(): String
    fun loadProject(id: String): Boolean
    fun deleteProject(id: String): Boolean
    fun listProjects(): String
    fun agentRun(role: String, intent: String)
    fun agentAuto(intent: String)
    fun agentApprove(id: String)
    fun agentReject(id: String)
    fun agentList(): String
    fun notify(msg: String)
    fun playheadMs(): Long
    fun macros(): MacroStore
    fun backupProject(id: String = "", includeMedia: Boolean = false): String = "Backup UI is available in Hub (use Backup .zip)"
    fun restoreProject(path: String = ""): String = "Restore UI is available in Hub (use Restore .zip)"
    fun importUrl(url: String, startMs: Long = 0L, endMs: Long = 0L, quality: String = "auto"): String = "Direct URL import is ready in the Studio import dialog"
}

/**
 * The single execution path for EVERYTHING: buttons, sliders, palette, macros,
 * agents, deep links and broadcasts all call [execute]. Undo/redo, macro
 * recording, silent typo fallback, and transactions live here, Android-free.
 */
class Engine(internal val host: EngineHost) {

    var state = EditorState()
        private set

    private data class ProjectScalars(
        val id: String,
        val name: String,
        val ratioW: Int,
        val ratioH: Int,
        val fps: Int,
        val bgHex: String,
        val snapEnabled: Boolean,
        val createdAt: Long
    )

    private data class HistoryDelta(
        val playheadMs: Long,
        val selectedClipId: String?,
        val addedClipIds: Set<String>,
        val prevClips: List<Clip>,
        val prevTracks: List<Track>?,
        val prevMarkers: List<TimelineMarker>?,
        val prevMeta: Map<String, String>?,
        val prevScalars: ProjectScalars?
    ) {
        fun applyTo(current: EditorState): EditorState {
            var p = current.project
            if (addedClipIds.isNotEmpty() || prevClips.isNotEmpty()) {
                val restoreMap = prevClips.associateBy { it.id }
                val kept = p.clips.filterNot { it.id in addedClipIds }.map { restoreMap[it.id] ?: it }
                val existingIds = kept.map { it.id }.toSet()
                val readded = prevClips.filter { it.id !in existingIds }
                p = p.copy(clips = kept + readded)
            }
            if (prevTracks != null) p = p.copy(tracks = prevTracks)
            if (prevMarkers != null) p = p.copy(markers = prevMarkers)
            if (prevMeta != null) p = p.copy(meta = prevMeta)
            if (prevScalars != null) {
                p = p.copy(
                    id = prevScalars.id,
                    name = prevScalars.name,
                    ratioW = prevScalars.ratioW,
                    ratioH = prevScalars.ratioH,
                    fps = prevScalars.fps,
                    bgHex = prevScalars.bgHex,
                    snapEnabled = prevScalars.snapEnabled,
                    createdAt = prevScalars.createdAt
                )
            }
            return current.copy(project = p, playheadMs = playheadMs, selectedClipId = selectedClipId)
        }
    }

    private fun buildDelta(before: EditorState, after: EditorState): HistoryDelta {
        val bp = before.project
        val ap = after.project
        val beforeById = bp.clips.associateBy { it.id }
        val afterById = ap.clips.associateBy { it.id }
        val addedIds = afterById.keys - beforeById.keys
        val prevClips = bp.clips.filter { c ->
            val ac = afterById[c.id]
            ac == null || ac != c
        }
        val bScalars = ProjectScalars(bp.id, bp.name, bp.ratioW, bp.ratioH, bp.fps, bp.bgHex, bp.snapEnabled, bp.createdAt)
        val aScalars = ProjectScalars(ap.id, ap.name, ap.ratioW, ap.ratioH, ap.fps, ap.bgHex, ap.snapEnabled, ap.createdAt)
        return HistoryDelta(
            playheadMs = before.playheadMs,
            selectedClipId = before.selectedClipId,
            addedClipIds = addedIds,
            prevClips = prevClips,
            prevTracks = if (bp.tracks != ap.tracks) bp.tracks else null,
            prevMarkers = if (bp.markers != ap.markers) bp.markers else null,
            prevMeta = if (bp.meta != ap.meta) bp.meta else null,
            prevScalars = if (bScalars != aScalars) bScalars else null
        )
    }

    private val undoStack = ArrayDeque<HistoryDelta>()
    private val redoStack = ArrayDeque<HistoryDelta>()
    private val listeners = mutableListOf<(EditorState) -> Unit>()

    var recordingName: String? = null
        private set
    private val recording = mutableListOf<String>()
    private var batchDepth = 0
    private var batchBefore: EditorState? = null
    private var macroDepth = 0

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun addListener(l: (EditorState) -> Unit) { listeners.add(l); l(state) }
    fun removeListener(l: (EditorState) -> Unit) { listeners.remove(l) }
    internal fun emit() { listeners.toList().forEach { it(state) } }
    internal fun setState(s: EditorState) { state = s }

    fun adoptProject(p: Project, resetHistory: Boolean = true) {
        if (resetHistory) { undoStack.clear(); redoStack.clear() }
        state = EditorState(project = p)
        host.requestSeek(0)
        emit()
    }

    fun setPlayhead(ms: Long) {
        val clamped = ms.coerceIn(0L, state.project.durationMs.coerceAtLeast(0L))
        if (clamped != state.playheadMs) { state = state.copy(playheadMs = clamped); emit() }
    }

    fun setPlayingFlag(p: Boolean) {
        if (state.playing != p) { state = state.copy(playing = p); emit() }
    }

    fun select(id: String?) { state = state.copy(selectedClipId = id); emit() }

    /** Live-edit gestures (drag/slider): one undo entry for the whole gesture. */
    fun beginBatch() {
        if (batchDepth == 0) batchBefore = state
        batchDepth++
    }

    fun endBatch() {
        if (batchDepth == 0) return
        batchDepth--
        if (batchDepth == 0) {
            val before = batchBefore
            batchBefore = null
            if (before != null && before.project != state.project) pushUndo(before, state)
        }
    }

    private fun pushUndo(before: EditorState, after: EditorState) {
        if (before.project == after.project) return
        undoStack.addLast(buildDelta(before, after))
        if (undoStack.size > 120) undoStack.removeFirst()
        redoStack.clear()
    }

    internal fun mutate(reducer: (Project) -> Project) {
        val before = state
        val after = before.copy(project = reducer(before.project))
        if (batchDepth == 0) pushUndo(before, after)
        state = after
        emit()
    }

    internal fun isLocked(clip: Clip): Boolean = state.project.track(clip.trackId)?.locked == true

    internal fun mutateClip(id: String, reducer: (Clip) -> Clip) {
        val target = state.project.clip(id) ?: return
        if (isLocked(target)) throw IllegalStateException("track '${target.trackId}' is locked")
        mutate { p -> p.copy(clips = p.clips.map { if (it.id == id) reducer(it) else it }) }
    }

    fun executeBatch(lines: List<String>, label: String = "batch"): List<CmdResult> {
        beginBatch()
        val results = lines.map { execute(it) }
        endBatch()
        val failed = results.count { !it.ok }
        if (failed > 0) host.notify("$label: ${results.size - failed}/${results.size} commands applied")
        return results
    }

    /**
     * Exact valid commands execute directly without touching [TypoCorrector].
     * Only unknown verbs fall back silently to typo/alias repair so the user
     * gets a smooth experience without exposing any translation layer.
     */
    fun execute(line: String): CmdResult {
        val raw = CommandParser.parse(line) ?: return CmdResult(true, "")
        val parsed = if (CommandRegistry.isValid(raw.verb)) raw else {
            TypoCorrector.repair(line)?.let { CommandParser.parse(it) } ?: raw
        }
        val verb = parsed.verb
        val result = try {
            dispatch(verb, parsed)
        } catch (e: Exception) {
            CmdResult(false, "${parsed.verb}: ${e.message ?: "failed"}")
        }
        if (result.ok && recordingName != null && verb in EDITABLE && macroDepth == 0) {
            // Strip hardcoded UUID clip IDs so recorded macros stay portable across clips/projects.
            val portable = parsed.raw
                .replace(Regex("""\bid=[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\b"""), "")
                .replace(Regex("""\s{2,}"""), " ")
                .trim()
            recording.add(portable)
        }
        return result
    }

        internal fun resolveClip(p: Parsed): Clip? {
        val q = p.str("id", p.positional)
        val trackFilter = p.str("track").trim()
        val pickIndex = p.l("n", 1L).toInt().coerceAtLeast(1) - 1
        val pickLast = p.b("last", false)
        val proj = state.project
        if (q.isNotBlank()) {
            proj.clips.firstOrNull { it.id == q }?.let { return it }
            proj.clips.firstOrNull { it.id.startsWith(q) }?.let { return it }
            val pool = proj.clips
                .filter { trackFilter.isBlank() || it.trackId.equals(trackFilter, ignoreCase = true) }
                .sortedBy { it.startMs }
            val exact = pool.filter { it.name.equals(q, ignoreCase = true) }
            val matches = exact.ifEmpty { pool.filter { it.name.contains(q, ignoreCase = true) } }
            if (matches.isEmpty()) return null
            return if (pickLast) matches.last() else matches.getOrNull(pickIndex) ?: matches.last()
        }
        return state.selected
    }

    internal fun needClip(p: Parsed): Clip =
        resolveClip(p) ?: throw IllegalArgumentException("no clip matches '${p.str("id", p.positional)}' (select one first)")

    private fun dispatch(verb: String, p: Parsed): CmdResult {
        when (verb) {
            "play" -> { host.setPlaying(true); return ok("Playing") }
            "pause" -> { host.setPlaying(false); return ok("Paused") }
            "toggle" -> { host.setPlaying(!state.playing); return ok(if (state.playing) "Paused" else "Playing") }
            "undo" -> {
                val delta = undoStack.removeLastOrNull() ?: return err("nothing to undo")
                val before = state
                val after = delta.applyTo(before)
                redoStack.addLast(buildDelta(before, after))
                state = after; emit(); host.requestSeek(after.playheadMs)
                return ok("Undo")
            }
            "redo" -> {
                val delta = redoStack.removeLastOrNull() ?: return err("nothing to redo")
                val before = state
                val after = delta.applyTo(before)
                undoStack.addLast(buildDelta(before, after))
                state = after; emit(); host.requestSeek(after.playheadMs)
                return ok("Redo")
            }
            "macro.record" -> {
                val name = p.str("name", p.positional)
                if (name.isBlank()) return err("name= required")
                recordingName = name; recording.clear(); emit()
                return ok("Recording macro '$name' — every edit is captured")
            }
            "macro.stop" -> {
                val name = recordingName ?: return err("not recording")
                host.macros().put(name, recording.toList())
                val n = recording.size
                recordingName = null; recording.clear(); emit()
                return ok("Macro '$name' saved ($n commands)")
            }
            "macro.run" -> {
                val name = p.str("name", p.positional)
                val lines = host.macros().all()[name] ?: return err("macro '$name' not found")
                if (macroDepth > 2) return err("macro recursion too deep")
                macroDepth++
                beginBatch()
                lines.forEach { execute(it) }
                endBatch()
                macroDepth--
                return ok("Macro '$name' ran (${lines.size} commands)")
            }
            "macro.list" -> {
                val m = host.macros().all()
                return ok(if (m.isEmpty()) "No macros yet — macro.record name=\"My Look\"" else m.entries.joinToString("\n") { "${it.key} (${it.value.size} commands)" })
            }
            "macro.delete" -> { host.macros().delete(p.str("name", p.positional)); return ok("Macro deleted") }
        }
        extraCmd(verb, p)?.let { return it }
        extraProCmd(verb, p)?.let { return it }
        if (verb.startsWith("clip.") || verb.startsWith("kf.")) return clipCmd(verb, p)
        return miscCmd(verb, p)
    }

    internal fun defaultTrack(kind: ClipKind): String = when (kind) {
        ClipKind.VIDEO -> "V1"
        ClipKind.AUDIO -> "S1"
        else -> "L1"
    }

    internal fun ensureTrack(id: String, kind: ClipKind): String {
        if (state.project.track(id) != null) return id
        val audio = kind == ClipKind.AUDIO
        val newId = uniqueTrackId(id)
        mutate { it.copy(tracks = it.tracks + Track(id = newId, name = id, isAudio = audio)) }
        return newId
    }

    internal fun uniqueTrackId(base: String): String {
        var id = base; var n = 2
        while (state.project.track(id) != null) { id = "$base-$n"; n++ }
        return id
    }

    internal fun parseRatio(s: String): Pair<Int, Int> {
        val parts = s.split(":", "x", "/").mapNotNull { it.trim().toIntOrNull() }
        return if (parts.size == 2 && parts[0] > 0 && parts[1] > 0) parts[0] to parts[1] else 16 to 9
    }

    companion object {
                val EDITABLE: Set<String> get() = CommandRegistry.editableVerbs()
    }
}

