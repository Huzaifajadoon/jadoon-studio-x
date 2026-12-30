package com.jadoonstudio.x.core

/** One parsed command line: verb + named args + positional remainder ("_"). */
data class Parsed(
    val verb: String,
    val args: Map<String, String>,
    val raw: String
) {
    fun str(k: String, def: String = ""): String = args[k] ?: def
    fun has(k: String): Boolean = args.containsKey(k)
    fun f(k: String, def: Float): Float = args[k]?.toFloatOrNull() ?: def
    fun i(k: String, def: Int): Int = args[k]?.toIntOrNull() ?: def
    fun l(k: String, def: Long): Long = args[k]?.let { parseMs(it) } ?: def
    fun b(k: String, def: Boolean): Boolean = when (args[k]?.lowercase()) {
        "true", "1", "on", "yes" -> true
        "false", "0", "off", "no" -> false
        null -> def
        else -> def
    }
    val positional: String get() = args["_"] ?: ""
}

/** Accepts "2500" (ms), "2.5s", "1:02", "1:02.5", "0:01:02.25". */
fun parseMs(s: String): Long? {
    val t = s.trim().lowercase()
    if (t.isEmpty()) return null
    if (t.endsWith("s") && !t.contains(":")) {
        return t.dropLast(1).toFloatOrNull()?.let { (it * 1000f).toLong() }
    }
    t.toLongOrNull()?.let { return it }
    t.toFloatOrNull()?.let { return it.toLong() }
    if (t.contains(":")) {
        val parts = t.split(":")
        if (parts.size in 2..3) {
            val sec = parts.last().toFloatOrNull() ?: return null
            val min = parts[parts.size - 2].toLongOrNull() ?: return null
            val hr = if (parts.size == 3) parts[0].toLongOrNull() ?: return null else 0L
            return hr * 3600000L + min * 60000L + (sec * 1000f).toLong()
        }
    }
    return null
}

object CommandParser {
    private val TOKEN = Regex(""""[^"]*"|\S+""")

    fun parse(line: String): Parsed? {
        val raw = line.trim()
        if (raw.isEmpty() || raw.startsWith("#")) return null
        val tokens = TOKEN.findAll(raw).map { it.value }.toList()
        if (tokens.isEmpty()) return null
        val verb = tokens.first().lowercase()
        val args = mutableMapOf<String, String>()
        val positional = StringBuilder()
        for (tok in tokens.drop(1)) {
            val eq = tok.indexOf('=')
            if (eq > 0) {
                val key = tok.substring(0, eq).lowercase()
                var value = tok.substring(eq + 1)
                if (value.startsWith("\"") && value.endsWith("\"") && value.length >= 2) {
                    value = value.substring(1, value.length - 1)
                }
                args[key] = value
            } else {
                var v = tok
                if (v.startsWith("\"") && v.endsWith("\"") && v.length >= 2) {
                    v = v.substring(1, v.length - 1)
                }
                if (positional.isNotEmpty()) positional.append(' ')
                positional.append(v)
            }
        }
        if (positional.isNotEmpty()) args["_"] = positional.toString()
        return Parsed(verb, args, raw)
    }
}

data class CommandSpec(
    val id: String,
    val category: String,
    val summary: String,
    val args: String = "",
    val example: String = ""
)

/** Single source of truth: palette, help, agent validation all read this. */
object CommandRegistry {
    val specs: List<CommandSpec> = listOf(
        CommandSpec("project.new", "Project", "Create a new empty project", "name=\"My Edit\" ratio=16:9", "project.new name=\"Trailer\" ratio=9:16"),
        CommandSpec("project.rename", "Project", "Rename current project", "name=", "project.rename name=\"Episode 1\""),
        CommandSpec("project.ratio", "Project", "Set stage aspect ratio", "ratio=16:9|9:16|1:1|4:5", "project.ratio ratio=9:16"),
        CommandSpec("project.save", "Project", "Save project to device", "", "project.save"),
        CommandSpec("project.load", "Project", "Open a saved project", "id=", "project.load id=abc123"),
        CommandSpec("project.list", "Project", "List saved projects", "", "project.list"),
        CommandSpec("project.meta", "Project", "Set project metadata (title, description, tags…)", "key= value=", "project.meta key=title value=\"My Video\""),
        CommandSpec("import.media", "Media", "Import video/audio/image from a content URI", "uri= kind= track= start=", "import.media uri=content://… kind=video"),
        CommandSpec("clip.add", "Clips", "Add a clip (text/shape need no media)", "kind= track= start= dur= text= uri= name=", "clip.add kind=text text=\"Hello\" start=0 dur=3000"),
        CommandSpec("clip.select", "Clips", "Select a clip by id, prefix or name", "id=", "clip.select id=9f2c"),
        CommandSpec("clip.delete", "Clips", "Delete clip (default: selected)", "id=", "clip.delete"),
        CommandSpec("clip.duplicate", "Clips", "Duplicate clip after itself", "id=", "clip.duplicate"),
        CommandSpec("clip.split", "Clips", "Split clip at timeline ms (default: playhead)", "id= at=", "clip.split at=2500"),
        CommandSpec("clip.trim", "Clips", "Trim source window (absolute source ms)", "id= start= end=", "clip.trim start=1000 end=6000"),
        CommandSpec("clip.move", "Clips", "Move clip on timeline / to another track", "id= start= track=", "clip.move start=5000"),
        CommandSpec("clip.resize", "Clips", "Change timeline duration", "id= dur=", "clip.resize dur=2.5s"),
        CommandSpec("clip.speed", "Clips", "Per-clip speed 0.25–4.0 (pitch preserved)", "id= v=", "clip.speed v=0.5"),
        CommandSpec("clip.volume", "Clips", "Clip gain 0–2", "id= v=", "clip.volume v=0.8"),
        CommandSpec("clip.mute", "Clips", "Mute / unmute", "id= on=", "clip.mute on=true"),
        CommandSpec("clip.text", "Clips", "Edit text content & style", "id= text= color= size= bold= bg=", "clip.text text=\"New title\" color=#FFD700 size=34"),
        CommandSpec("clip.shape", "Clips", "Set shape fill color", "id= color=", "clip.shape color=#F59E0B"),
        CommandSpec("clip.transform", "Clips", "Static transform (x/y are stage fractions)", "id= x= y= scale= rot= opacity= fliph= flipv=", "clip.transform scale=1.2 rot=5"),
        CommandSpec("clip.crop", "Clips", "Crop edges in percent 0–50", "id= t= b= l= r=", "clip.crop l=10 r=10"),
        CommandSpec("clip.color", "Clips", "LUT + grade", "id= lut= brightness= contrast= saturation=", "clip.color lut=cinema contrast=1.15"),
        CommandSpec("clip.name", "Clips", "Rename clip", "id= name=", "clip.name name=\"Intro\""),
        CommandSpec("clip.fade", "Clips", "Fade in/out via opacity keyframes", "id= dir=in|out dur=600", "clip.fade dir=in dur=800"),
        CommandSpec("kf.add", "Motion", "Add keyframe at clip-local seconds", "id= at= x= y= scale= rot= opacity=", "kf.add at=0 scale=1 opacity=0"),
        CommandSpec("kf.clear", "Motion", "Remove all keyframes", "id=", "kf.clear"),
        CommandSpec("kf.easing", "Motion", "Set keyframe easing preset", "id= preset=smooth|snappy|overshoot|…", "kf.easing preset=overshoot"),
        CommandSpec("track.add", "Tracks", "Add a track", "name= audio=true|false", "track.add name=\"BGM\" audio=true"),
        CommandSpec("track.rename", "Tracks", "Rename track", "id= name=", "track.rename id=L1 name=\"Titles\""),
        CommandSpec("track.toggle", "Tracks", "Show / hide track", "id=", "track.toggle id=L1"),
        CommandSpec("track.lock", "Tracks", "Lock / unlock track", "id= on=", "track.lock id=V1 on=true"),
        CommandSpec("track.delete", "Tracks", "Delete track and its clips", "id=", "track.delete id=L2"),
        CommandSpec("timeline.ripple", "Timeline", "Close gaps between video clips", "", "timeline.ripple"),
        CommandSpec("playhead.seek", "Transport", "Seek playhead (ms, 2.5s or 1:02)", "ms=", "playhead.seek ms=1:02"),
        CommandSpec("playhead.nudge", "Transport", "Nudge playhead by delta ms", "ms=", "playhead.nudge ms=-500"),
        CommandSpec("playhead.next", "Transport", "Jump playhead to the next clip edge", "", "playhead.next"),
        CommandSpec("playhead.prev", "Transport", "Jump playhead to the previous clip edge", "", "playhead.prev"),
        CommandSpec("play", "Transport", "Start playback", "", "play"),
        CommandSpec("pause", "Transport", "Pause playback", "", "pause"),
        CommandSpec("toggle", "Transport", "Toggle play/pause", "", "toggle"),
        CommandSpec("undo", "Edit", "Undo last edit", "", "undo"),
        CommandSpec("redo", "Edit", "Redo", "", "redo"),
        CommandSpec("macro.record", "Macros", "Start recording manual edits as a macro", "name=", "macro.record name=\"My Look\""),
        CommandSpec("macro.stop", "Macros", "Stop recording and save macro", "", "macro.stop"),
        CommandSpec("macro.run", "Macros", "Run a saved macro", "name=", "macro.run name=\"My Look\""),
        CommandSpec("macro.list", "Macros", "List macros", "", "macro.list"),
        CommandSpec("macro.delete", "Macros", "Delete a macro", "name=", "macro.delete name=\"My Look\""),
        CommandSpec("project.delete", "Project", "Delete a saved project", "id=", "project.delete id=abc123"),
        CommandSpec("agent.auto", "Agents", "Director pipeline: multi-agent auto-edit plan", "intent (free text)", "agent.auto punchy travel reel with captions"),
        CommandSpec("agent.list", "Agents", "List the 14-agent crew", "", "agent.list"),
        CommandSpec("agent.run", "Agents", "Ask an agent for a plan (local brain if no key)", "role= intent (free text)", "agent.run colorist make it moody teal"),
        CommandSpec("agent.approve", "Agents", "Apply a pending agent plan", "id=", "agent.approve id=p1"),
        CommandSpec("agent.reject", "Agents", "Discard a pending plan", "id=", "agent.reject id=p1"),
        CommandSpec("captions.import", "Captions", "Import SRT content as caption clips", "content=\"…\" track=", "captions.import content=\"1\\n00:00…\""),
        CommandSpec("captions.script", "Captions", "Spread script lines across the timeline", "text=\"line1\\nline2\"", "captions.script text=\"Hook\\nStory\\nCTA\""),
        CommandSpec("captions.style", "Captions", "Restyle all caption clips at once", "color= size= bold= bg=", "captions.style color=#FFD700 size=26 bold=true bg=#000000"),
        CommandSpec("captions.shift", "Captions", "Shift all caption clips by delta ms (clamped at 0)", "ms=", "captions.shift ms=250"),
        CommandSpec("export.video", "Export", "Hardware MP4 export to Gallery", "height=720|1080 fps=30", "export.video height=1080"),
        CommandSpec("export.srt", "Export", "Export captions as .srt to Downloads", "", "export.srt"),
        CommandSpec("export.frame", "Export", "Save current frame as PNG (thumbnail)", "ms=", "export.frame ms=2500"),
        CommandSpec("export.meta", "Export", "Save title/description/tags as .txt", "", "export.meta"),
        CommandSpec("view.zoom", "View", "Timeline zoom 0.2–8", "v=", "view.zoom v=1.5"),
        CommandSpec("help", "Help", "Describe a command", "cmd=", "help cmd=clip.split"),
        CommandSpec("help.list", "Help", "List all commands", "", "help.list")
    )

    fun find(verb: String): CommandSpec? = specs.firstOrNull { it.id == verb }
    fun isValid(verb: String): Boolean = find(verb) != null
    fun search(q: String): List<CommandSpec> {
        val t = q.trim().lowercase()
        if (t.isEmpty()) return specs
        return specs.filter {
            it.id.contains(t) || it.summary.lowercase().contains(t) || it.category.lowercase().contains(t)
        }
    }
}
