package com.jadoonstudio.x.agents

import com.jadoonstudio.x.core.ClipKind
import com.jadoonstudio.x.core.Project

/** Deterministic FREE brains, part 2. */
internal fun localBrain2(role: String, intent: String, p: Project, sel: String?): List<String>? {
    val t = intent.lowercase()
    val vids = p.videoSequence()
    when (role) {
        "captions" -> {
            val out = mutableListOf<String>()
            val script = when {
                intent.contains("\n") -> intent
                p.meta["script"]?.isNotBlank() == true -> p.meta["script"]!!
                intent.isNotBlank() && !intent.contains("auto") -> intent
                else -> listOf("This is ${p.name}", "Here is the key moment", "Stay till the end", "Follow for more").joinToString("\n")
            }
            out.add("captions.script text=\"${script.replace("\n", "\\n").replace("\"", "'")}\"")
            out.add("captions.style size=24 bold=true color=#FFFFFF bg=#000000")
            return out
        }
        "sound" -> {
            val out = mutableListOf<String>()
            val musicVol = if (t.contains("loud")) 0.7f else 0.35f
            vids.forEach { out.add("clip.volume id=${it.id} v=1.0") }
            p.clips.filter { it.kind == ClipKind.AUDIO }.forEach {
                out.add("clip.volume id=${it.id} v=$musicVol")
                out.add("clip.mute id=${it.id} on=false")
            }
            return out
        }
        "sfx" -> {
            return vids.drop(1).mapIndexed { i, v ->
                "clip.add kind=text text=\"🔊 SFX: whoosh\" start=${v.startMs} dur=900 size=16 color=#F59E0B name=\"SFX cue ${i + 1}\""
            }
        }
        "thumbnail" -> {
            val first = vids.firstOrNull()
            val at = if (first != null) first.startMs + first.durationMs / 3 else p.durationMs / 3
            return listOf(
                "playhead.seek ms=$at",
                "export.frame ms=$at",
                "project.meta key=title value=\"${(intent.ifBlank { p.name }).take(60).replace("\"", "'")}\""
            )
        }
        "metadata" -> {
            val topic = (intent.ifBlank { p.name }).trim().replace("\"", "'")
            val tags = topic.lowercase().split(Regex("\\W+")).filter { it.length > 3 }.take(6).joinToString(",")
            return listOf(
                "project.meta key=title value=\"$topic\"",
                "project.meta key=description value=\"$topic — edited in Jadoon Studio X. Watch till the end and subscribe for more.\"",
                "project.meta key=tags value=\"${tags.ifBlank { "video,edit,jadoon" }}\"",
                "export.meta"
            )
        }
        "scout" -> {
            val out = mutableListOf<String>()
            if (p.clips.none { it.name.startsWith("Caption") }) {
                out.add("captions.script text=\"Hook: why this matters\\nThe key moment\\nWhat to do next\\nFollow for more\"")
                out.add("captions.style size=24 bold=true bg=#000000")
            }
            if (p.clips.none { it.kind == ClipKind.AUDIO }) out.add("track.add name=\"Music\" audio=true")
            if (vids.size > 1) out.add("timeline.ripple")
            if (p.clips.none { it.kind == ClipKind.TEXT && !it.name.startsWith("Caption") && !it.name.startsWith("Scene") }) {
                out.add("clip.add kind=text text=\"${p.name.take(40).replace("\"", "'")}\" start=0 dur=2200 name=Title")
                out.add("clip.text name=Title size=34 bold=true bg=#000000")
            }
            return out
        }
        "reviewer" -> {
            val out = mutableListOf<String>()
            val sorted = vids
            var overlap = false
            for (i in 1 until sorted.size) if (sorted[i].startMs < sorted[i - 1].endMs) overlap = true
            if (overlap || (sorted.size > 1 && sorted.zipWithNext().any { (a, b) -> b.startMs > a.endMs })) out.add("timeline.ripple")
            p.clips.filter { it.durationMs < 200 }.forEach { out.add("clip.delete id=${it.id}") }
            p.clips.filter { it.kind == ClipKind.TEXT && it.text.isBlank() }.forEach { out.add("clip.delete id=${it.id}") }
            p.clips.filter { it.volume > 1.5f }.forEach { out.add("clip.volume id=${it.id} v=1.5") }
            p.clips.filter { kotlin.math.abs(it.offsetX) > 0.6f || kotlin.math.abs(it.offsetY) > 0.6f }
                .forEach { out.add("clip.transform id=${it.id} x=0 y=0") }
            return out
        }
    }
    return null
}

/** Human-readable plan summary for local brains. */
internal fun localSummary(role: String, cmds: List<String>, p: Project): String = when (role) {
    "director" -> "Full auto-edit: pacing, look, fades, title, captions and music balance (${cmds.size} steps)."
    "scriptwriter" -> "Hook → story → CTA script written into captions and project metadata."
    "storyboard" -> "${cmds.size} scene cards laid across the timeline."
    "cutter" -> "Pacing pass: gaps closed, long takes split (${cmds.size} steps)."
    "colorist" -> "Look applied to ${cmds.size} clip(s). 36 looks available via clip.color lut=…"
    "motion" -> "Fades / keyframe motion added to ${cmds.size} target(s)."
    "typography" -> "Titles styled for readability; captions restyled in one shot."
    "captions" -> "Captions spread across ${p.durationMs}ms and styled."
    "sound" -> "Dialogue at 100%, music ducked. Adjust with clip.volume."
    "sfx" -> "${cmds.size} SFX cue markers placed at cut points (drop real SFX audio on the Sound track)."
    "thumbnail" -> "Strongest frame saved as PNG + title metadata set."
    "metadata" -> "Publish-ready title, description and tags saved."
    "scout" -> "Missing pieces fixed: ${cmds.size} improvement(s). Empty plan = already complete."
    "reviewer" -> if (cmds.isEmpty()) "No technical problems found. ✔" else "${cmds.size} problem(s) fixed: overlaps, gaps, tiny/empty clips, loud audio, off-canvas."
    else -> "${cmds.size} commands."
}

/** Script helper used by share-intent entry. */
internal fun scriptFromShare(text: String): List<String> {
    val clean = text.trim().replace("\"", "'")
    val lines = if (clean.contains("\n")) clean else clean.split(Regex("(?<=[.!?])\\s+")).joinToString("\n")
    return listOf(
        "project.meta key=script value=\"${lines.replace("\n", "\\n")}\"",
        "captions.script text=\"${lines.replace("\n", "\\n")}\"",
        "captions.style size=24 bold=true bg=#000000"
    )
}
