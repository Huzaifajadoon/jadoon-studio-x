package com.jadoonstudio.x.core

/** In-memory EngineHost: records every platform side-effect for assertions. */
class FakeHost : EngineHost {
    var engine: Engine? = null

    val notifications = mutableListOf<String>()
    val seeks = mutableListOf<Long>()
    val exports = mutableListOf<String>()
    val agentRuns = mutableListOf<Pair<String, String>>()
    val autoRuns = mutableListOf<String>()
    val approvals = mutableListOf<String>()
    val rejections = mutableListOf<String>()
    val saved = LinkedHashMap<String, Project>()
    val durations = mutableMapOf<String, Long>()
    val kinds = mutableMapOf<String, ClipKind>()
     @set:JvmName("setPlayingState")
    var playing = false
    var playhead = 0L
    private val macroStore = FakeMacros()

    override fun probeDurationMs(uri: String): Long = durations[uri] ?: 5000L
    override fun probeKind(uri: String): ClipKind = kinds[uri] ?: ClipKind.VIDEO
    override fun setPlaying(playing: Boolean) { this.playing = playing }
    override fun requestSeek(ms: Long) { seeks.add(ms); playhead = ms }
    override fun exportVideo(height: Int, fps: Int) { exports.add("video:$height:$fps") }
    override fun exportSrt() { exports.add("srt") }
    override fun exportFrame(ms: Long) { exports.add("frame:$ms") }
    override fun exportMeta() { exports.add("meta") }

    override fun saveProject(): String {
        val p = engine!!.state.project
        saved[p.id] = p
        return "Saved ${p.name}"
    }

    override fun loadProject(id: String): Boolean {
        val p = saved[id] ?: return false
        engine!!.adoptProject(p)
        return true
    }

    override fun deleteProject(id: String): Boolean = saved.remove(id) != null
    override fun listProjects(): String =
        if (saved.isEmpty()) "No saved projects yet"
        else saved.values.joinToString("\n") { "${it.id.take(8)} — ${it.name}" }

    override fun agentRun(role: String, intent: String) { agentRuns.add(role to intent) }
    override fun agentAuto(intent: String) { autoRuns.add(intent) }
    override fun agentApprove(id: String) { approvals.add(id) }
    override fun agentReject(id: String) { rejections.add(id) }
    override fun agentList(): String = "14 agents"
    override fun notify(msg: String) { notifications.add(msg) }
    override fun playheadMs(): Long = playhead
    override fun macros(): MacroStore = macroStore
}

class FakeMacros : MacroStore {
    val map = LinkedHashMap<String, List<String>>()
    override fun all(): Map<String, List<String>> = LinkedHashMap(map)
    override fun put(name: String, lines: List<String>) { map[name] = lines }
    override fun delete(name: String) { map.remove(name) }
}

fun freshEngine(): Pair<Engine, FakeHost> {
    val host = FakeHost()
    val engine = Engine(host)
    host.engine = engine
    return engine to host
}

/** Two videos with a 2s gap, one music clip, one title. Deterministic ids. */
fun populatedProject(): Project = Project(
    id = "proj-demo",
    name = "Demo",
    clips = listOf(
        Clip(id = "vid1", trackId = "V1", kind = ClipKind.VIDEO, name = "A", uri = "content://media/v1", startMs = 0, durationMs = 6000),
        Clip(id = "vid2", trackId = "V1", kind = ClipKind.VIDEO, name = "B", uri = "content://media/v2", startMs = 8000, durationMs = 5000),
        Clip(id = "aud1", trackId = "S1", kind = ClipKind.AUDIO, name = "Music", uri = "content://media/a1", startMs = 0, durationMs = 13000, volume = 0.5f),
        Clip(id = "txt1", trackId = "L1", kind = ClipKind.TEXT, name = "Title", text = "Hello", startMs = 0, durationMs = 2500)
    ),
    createdAt = 1_700_000_000_000L
)
