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
    private val TOKEN = Regex("""[^\s="]+="(?:\\.|[^"\\])*"|"(?:\\.|[^"\\])*"|\S+""")
    private fun unquote(s: String): String {
        if (s.length >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            val inner = s.substring(1, s.length - 1)
            return inner.replace("\\\"", "\"")
        }
        return s
    }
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
        args[key] = unquote(tok.substring(eq + 1))
            } else {
         val v = unquote(tok)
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
    val example: String = "",
    val editable: Boolean = false
)

/** Single source of truth: palette, Jadoon AI copyable dictionary, agents, and validation read this. */
object CommandRegistry {
    val specs: List<CommandSpec> = listOf(
        // Project
        CommandSpec("project.new", "Project", "Create a new empty project", "name= ratio=16:9|9:16|1:1|4:5|21:9|3:4", "project.new name=\"Reel 1\" ratio=9:16"),
        CommandSpec("project.rename", "Project", "Rename current project", "name=", "project.rename name=\"Episode 1\"", editable = true),
        CommandSpec("project.ratio", "Project", "Set stage aspect ratio (6 presets)", "ratio=16:9|9:16|1:1|4:5|21:9|3:4", "project.ratio ratio=9:16", editable = true),
        CommandSpec("project.bg", "Project", "Set canvas background hex color", "hex=", "project.bg hex=#090412", editable = true),
        CommandSpec("project.fps", "Project", "Set project frame rate (24–60)", "v=", "project.fps v=60", editable = true),
        CommandSpec("project.duplicate", "Project", "Duplicate active project in memory", "", "project.duplicate"),
        CommandSpec("project.save", "Project", "Save project to device", "", "project.save"),
        CommandSpec("project.load", "Project", "Open a saved project", "id=", "project.load id=abc123"),
        CommandSpec("project.delete", "Project", "Delete a saved project", "id=", "project.delete id=abc123"),
        CommandSpec("project.list", "Project", "List saved projects", "", "project.list"),
        CommandSpec("project.meta", "Project", "Set project metadata (title, description, tags)", "key= value=", "project.meta key=title value=\"My Video\"", editable = true),
        CommandSpec("project.backup", "Project", "Backup project (.jdx.zip) with optional media", "id= media=true|false", "project.backup media=true"),
        CommandSpec("project.restore", "Project", "Restore project from .jdx.zip backup", "path=", "project.restore"),
        // Media
        CommandSpec("import.media", "Media", "Import video/audio/image from a content URI", "uri= kind= track= start=", "import.media uri=content://… kind=video", editable = true),
        CommandSpec("import.url", "Media", "Import direct HTTP/HTTPS progressive media clip (with optional start/end)", "url= start= end= quality=auto|high|medium|low", "import.url url=https://example.com/video.mp4 start=0 end=15s quality=auto", editable = true),
        // Clips & Batch
        CommandSpec("clip.add", "Clips", "Add a clip (text/shape need no media)", "kind= track= start= dur= text= uri= name=", "clip.add kind=text text=\"Hello\" start=0 dur=3000", editable = true),
        CommandSpec("clip.select", "Clips", "Select a clip by id, prefix or name", "id=", "clip.select id=9f2c"),
        CommandSpec("clip.delete", "Clips", "Delete clip (default: selected)", "id=", "clip.delete", editable = true),
        CommandSpec("clip.duplicate", "Clips", "Duplicate clip after itself", "id=", "clip.duplicate", editable = true),
        CommandSpec("clip.split", "Clips", "Split clip at timeline ms (default: playhead)", "id= at=", "clip.split at=2500", editable = true),
        CommandSpec("clip.split_all", "Clips", "Split all unlocked clips at playhead", "at=", "clip.split_all", editable = true),
        CommandSpec("clip.trim", "Clips", "Trim source window (absolute source ms)", "id= start= end=", "clip.trim start=1000 end=6000", editable = true),
        CommandSpec("clip.trim_left", "Clips", "Razor-cut left of playhead", "id= at=", "clip.trim_left", editable = true),
        CommandSpec("clip.trim_right", "Clips", "Razor-cut right of playhead", "id= at=", "clip.trim_right", editable = true),
        CommandSpec("clip.move", "Clips", "Move clip on timeline / to another track", "id= start= track=", "clip.move start=5000", editable = true),
        CommandSpec("clip.resize", "Clips", "Change timeline duration", "id= dur=", "clip.resize dur=2.5s", editable = true),
        CommandSpec("clip.speed", "Clips", "Per-clip speed 0.1–8.0x (pitch preserved)", "id= v=", "clip.speed v=0.5", editable = true),
        CommandSpec("clip.volume", "Clips", "Clip gain 0–2", "id= v=", "clip.volume v=0.8", editable = true),
        CommandSpec("clip.mute", "Clips", "Mute / unmute clip", "id= on=", "clip.mute on=true", editable = true),
        CommandSpec("clip.name", "Clips", "Rename clip", "id= name=", "clip.name name=\"Intro\"", editable = true),
        CommandSpec("clip.reset", "Clips", "Reset clip transforms, crop, color & FX", "id=", "clip.reset", editable = true),
        CommandSpec("clip.extract_audio", "Clips", "Detach audio from video onto Sound track", "id=", "clip.extract_audio", editable = true),
        CommandSpec("clip.group", "Clips", "Group clip with selected/all on track", "id= tag=", "clip.group tag=intro", editable = true),
        CommandSpec("clip.ungroup", "Clips", "Ungroup clip from its group", "id=", "clip.ungroup", editable = true),
        CommandSpec("clip.layer_up", "Clips", "Move clip one track up", "id=", "clip.layer_up", editable = true),
        CommandSpec("clip.layer_down", "Clips", "Move clip one track down", "id=", "clip.layer_down", editable = true),
        // Transform, Blend, Mask, Crop
        CommandSpec("clip.transform", "Transform", "Position, scale, rotate, opacity, flip", "id= x= y= scale= rot= opacity= fliph= flipv=", "clip.transform scale=1.2 rot=5", editable = true),
        CommandSpec("clip.crop", "Transform", "Crop edges in percent 0–45", "id= t= b= l= r=", "clip.crop l=10 r=10", editable = true),
        CommandSpec("clip.blend", "Transform", "Set blend mode (16 modes)", "id= mode=source-over|multiply|screen|overlay|darken|lighten|color-dodge|color-burn|hard-light|soft-light|difference|exclusion|hue|saturation|color|luminosity", "clip.blend mode=screen", editable = true),
        CommandSpec("clip.mask", "Transform", "Apply shape mask + feather & radius", "id= shape=none|circle|ellipse|roundrect|diamond|triangle|hexagon|star|heart|inset feather=0..40 radius=0..120", "clip.mask shape=circle feather=8", editable = true),
        CommandSpec("clip.shape", "Transform", "Set vector shape type (16) and fill color", "id= type=rect|roundrect|circle|ellipse|triangle|diamond|pentagon|hexagon|octagon|star|heart|arrow|badge|pill|frame|cross color= radius=0..120", "clip.shape type=star color=#9B5CFF", editable = true),
        // Text & Typography
        CommandSpec("clip.text", "Text", "Edit text, font (104), size, weight, color, glow, stroke, pill", "id= text= font= color= size=8..160 weight=300..900 bold=true|false italic=true|false align=left|center|right spacing=-4..24 lineheight=0.8..2.5 shadow=0..60 glow=0..60 glowcolor= stroke=0..12 strokecolor= bg=", "clip.text text=\"Title\" font=Anton color=#FFFFFF size=52 glow=24", editable = true),
        // Color & VFX
        CommandSpec("clip.color", "Color & FX", "Apply LUT (101 presets) + brightness/contrast/sat/temp/tint", "id= lut= brightness=0.2..2.5 contrast=0.2..2.5 saturation=0..3 temp=-100..100 tint=-100..100", "clip.color lut=cinema-pro contrast=1.15", editable = true),
        CommandSpec("clip.vfx", "Color & FX", "Set hue, blur, vignette, sharpen & film grain", "id= hue=-180..180 blur=0..20 vignette=0..100 sharpen=0..100 grain=0..100", "clip.vfx vignette=35 grain=12", editable = true),
        CommandSpec("clip.fx", "Color & FX", "Apply FX preset (100 presets)", "id= preset=", "clip.fx preset=rgb-split-mid", editable = true),
        CommandSpec("clip.chroma", "Color & FX", "Chroma key green/blue screen removal", "id= on=true|false hex= tol=1..100 feather=0..50 spill=0..100", "clip.chroma on=true hex=#00FF00 tol=38", editable = true),
        // Transitions, Animation & Motion
        CommandSpec("clip.transition", "Motion", "Set entry/exit transition (101 presets)", "id= in= out= dur=100..3000", "clip.transition in=slide-l-smooth dur=500", editable = true),
        CommandSpec("clip.anim", "Motion", "Apply animation style (14 styles)", "id= anim=none|fade|pop|slide-up|slide-down|slide-left|slide-right|zoom-in|zoom-out|spin|bounce|pulse|tilt-in|glitch", "clip.anim anim=pop", editable = true),
        CommandSpec("clip.fade", "Motion", "Fade in/out via opacity keyframes", "id= dir=in|out dur=600", "clip.fade dir=in dur=800", editable = true),
        CommandSpec("kf.add", "Motion", "Add keyframe at clip-local seconds", "id= at= x= y= scale= rot= opacity=", "kf.add at=0 scale=1 opacity=0", editable = true),
        CommandSpec("kf.clear", "Motion", "Remove all keyframes", "id=", "kf.clear", editable = true),
        CommandSpec("kf.list", "Motion", "List keyframes on clip", "id=", "kf.list"),
        CommandSpec("kf.remove", "Motion", "Remove keyframe at clip-local seconds", "id= at=", "kf.remove at=1.5", editable = true),
        CommandSpec("kf.update", "Motion", "Update keyframe near clip-local seconds", "id= at= x= y= scale= rot= opacity=", "kf.update at=1.5 scale=1.2", editable = true),
        CommandSpec("kf.easing", "Motion", "Set keyframe easing preset (10 curves)", "id= preset=smooth|snappy|overshoot|dramatic|spring", "kf.easing preset=smooth", editable = true),
        // Audio & SFX
        CommandSpec("audio.preset", "Audio", "Apply audio EQ/mastering preset (100 presets)", "id= preset=", "audio.preset preset=studio-voice-1", editable = true),
        CommandSpec("audio.eq", "Audio", "Set 3-band EQ Low / Mid / High (-12..+12 dB)", "id= low= mid= high=", "audio.eq low=2 mid=0 high=3", editable = true),
        CommandSpec("audio.pan", "Audio", "Set stereo pan (-100 L .. +100 R)", "id= v=", "audio.pan v=-20", editable = true),
        CommandSpec("audio.fade", "Audio", "Set audio fade in/out ms", "id= in= out=", "audio.fade in=300 out=400", editable = true),
        CommandSpec("audio.isolate", "Audio", "Voice / music isolation EQ mode", "id= mode=voice|music|flat", "audio.isolate mode=voice", editable = true),
        CommandSpec("audio.duck", "Audio", "Auto-duck background music under dialogue", "level=0.35", "audio.duck level=0.35", editable = true),
        CommandSpec("audio.normalize", "Audio", "Normalize clip loudness (target LUFS)", "id= target=-14", "audio.normalize target=-14", editable = true),
        CommandSpec("sfx.add", "Audio", "Add synthesized SFX clip (100 presets)", "preset= start=", "sfx.add preset=whoosh-tight", editable = true),
        // Tracks & Timeline
        CommandSpec("track.add", "Tracks", "Add a visual or audio track", "name= audio=true|false", "track.add name=\"BGM\" audio=true", editable = true),
        CommandSpec("track.rename", "Tracks", "Rename track", "id= name=", "track.rename id=L1 name=\"Titles\"", editable = true),
        CommandSpec("track.toggle", "Tracks", "Show / hide track", "id=", "track.toggle id=L1", editable = true),
        CommandSpec("track.lock", "Tracks", "Lock / unlock track", "id= on=", "track.lock id=V1 on=true", editable = true),
        CommandSpec("track.delete", "Tracks", "Delete track and its clips", "id=", "track.delete id=L2", editable = true),
        CommandSpec("track.reorder", "Tracks", "Move track up or down in timeline stack", "id= dir=up|down", "track.reorder id=L1 dir=up", editable = true),
        CommandSpec("timeline.ripple", "Timeline", "Close gaps between video clips", "", "timeline.ripple", editable = true),
        CommandSpec("timeline.snap", "Timeline", "Toggle magnetic timeline snap", "on=true|false", "timeline.snap on=true", editable = true),
        CommandSpec("timeline.beats", "Timeline", "Add beat-sync markers at BPM", "bpm=120 count=16", "timeline.beats bpm=120 count=16", editable = true),
        CommandSpec("chapters.export", "Timeline", "Format timeline markers as YouTube chapters starting at 00:00", "", "chapters.export"),
        CommandSpec("marker.add", "Timeline", "Add timeline marker at playhead or ms", "ms= label=", "marker.add label=\"Drop\"", editable = true),
        CommandSpec("marker.next", "Timeline", "Jump playhead to next marker", "", "marker.next"),
        CommandSpec("marker.prev", "Timeline", "Jump playhead to previous marker", "", "marker.prev"),
        CommandSpec("marker.clear", "Timeline", "Clear all timeline markers", "", "marker.clear", editable = true),
        CommandSpec("marker.delete", "Timeline", "Delete marker at ms or label", "ms= label=", "marker.delete label=\"Drop\"", editable = true),
        // Transport & View
        CommandSpec("playhead.seek", "Transport", "Seek playhead (ms, 2.5s or 1:02)", "ms=", "playhead.seek ms=1:02"),
        CommandSpec("playhead.nudge", "Transport", "Nudge playhead by delta ms", "ms=", "playhead.nudge ms=-500"),
        CommandSpec("playhead.next", "Transport", "Jump playhead to the next clip edge", "", "playhead.next"),
        CommandSpec("playhead.prev", "Transport", "Jump playhead to the previous clip edge", "", "playhead.prev"),
        CommandSpec("play", "Transport", "Start playback", "", "play"),
        CommandSpec("pause", "Transport", "Pause playback", "", "pause"),
        CommandSpec("toggle", "Transport", "Toggle play/pause", "", "toggle"),
        CommandSpec("view.zoom", "View", "Timeline zoom 0.2–8", "v=", "view.zoom v=1.5"),
        // Undo / Redo / Macros
        CommandSpec("undo", "Edit", "Undo last edit", "", "undo"),
        CommandSpec("redo", "Edit", "Redo last undone edit", "", "redo"),
        CommandSpec("macro.record", "Macros", "Start recording manual edits as a macro", "name=", "macro.record name=\"My Look\""),
        CommandSpec("macro.stop", "Macros", "Stop recording and save macro", "", "macro.stop"),
        CommandSpec("macro.run", "Macros", "Run a saved macro", "name=", "macro.run name=\"My Look\""),
        CommandSpec("macro.list", "Macros", "List saved macros", "", "macro.list"),
        CommandSpec("macro.delete", "Macros", "Delete a macro", "name=", "macro.delete name=\"My Look\""),
        // Captions
        CommandSpec("captions.import", "Captions", "Import SRT content as caption clips", "content=\"…\" track=", "captions.import content=\"1\\n00:00…\"", editable = true),
        CommandSpec("captions.script", "Captions", "Spread script lines across the timeline", "text=\"line1\\nline2\"", "captions.script text=\"Hook\\nStory\\nCTA\"", editable = true),
        CommandSpec("captions.style", "Captions", "Restyle all caption clips at once", "color= size= bold= bg=", "captions.style color=#FFD700 size=26 bold=true bg=#000000", editable = true),
        CommandSpec("captions.shift", "Captions", "Shift all caption clips by delta ms", "ms=", "captions.shift ms=250", editable = true),
        // Agents
        CommandSpec("agent.auto", "Agents", "Director pipeline: multi-agent auto-edit plan", "intent", "agent.auto punchy travel reel with captions"),
        CommandSpec("agent.list", "Agents", "List the 14-agent crew", "", "agent.list"),
        CommandSpec("agent.run", "Agents", "Ask an agent for a plan", "role= intent", "agent.run colorist make it moody teal"),
        CommandSpec("agent.approve", "Agents", "Apply a pending agent plan", "id=", "agent.approve id=p1"),
        CommandSpec("agent.reject", "Agents", "Discard a pending plan", "id=", "agent.reject id=p1"),
        // Export & Help
        CommandSpec("export.video", "Export", "Hardware MP4 export to Gallery", "height=720|1080|2160 fps=30|60", "export.video height=1080"),
        CommandSpec("export.srt", "Export", "Export captions as .srt to Downloads", "", "export.srt"),
        CommandSpec("export.frame", "Export", "Save current frame as PNG", "ms=", "export.frame ms=2500"),
        CommandSpec("export.meta", "Export", "Save title/description/tags as .txt", "", "export.meta"),
        CommandSpec("help", "Help", "Describe a command", "cmd=", "help cmd=clip.split"),
        CommandSpec("help.list", "Help", "List all commands", "", "help.list")
    )

    fun categories(): List<String> = specs.map { it.category }.distinct()
    fun find(verb: String): CommandSpec? = specs.firstOrNull { it.id == verb }
    fun isValid(verb: String): Boolean = find(verb) != null
    fun editableVerbs(): Set<String> = specs.filter { it.editable }.map { it.id }.toSet()

    fun search(q: String): List<CommandSpec> {
        val t = q.trim().lowercase()
        if (t.isEmpty()) return specs
        return specs.filter {
            it.id.contains(t) || it.summary.lowercase().contains(t) || it.category.lowercase().contains(t)
        }
    }

    /** Ready-to-copy full command set (all or filtered by category). */
    fun exportCommandSet(category: String? = null): String {
        val items = if (category.isNullOrBlank() || category == "All") specs else specs.filter { it.category == category }
        return items.joinToString("\n") { spec ->
            spec.example.ifBlank { "${spec.id} ${spec.args}".trim() } + "   # ${spec.summary}"
        }
    }

    /** Ready-to-copy instruction block for any external AI assistant. */
    fun externalAiPrompt(): String = buildString {
        appendLine("You control Jadoon Studio X (Android video editor) using ONLY these exact commands, one per line:")
        appendLine()
        specs.forEach { spec ->
            val args = if (spec.args.isNotBlank()) " ${spec.args}" else ""
            appendLine("${spec.id}$args — ${spec.summary}")
        }
        appendLine()
        appendLine("Rules: times are in milliseconds (or 2.5s). Return ONLY command lines, one per line, no explanations.")
    }
}

