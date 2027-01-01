package com.jadoonstudio.x.agents

data class AgentRole(
    val id: String,
    val label: String,
    val emoji: String,
    val tagline: String,
    val systemPrompt: String
)

data class AgentPlan(
    val id: String,
    val roleId: String,
    val title: String,
    val summary: String,
    val commands: List<String>,
    val source: String,
    val createdAt: Long = System.currentTimeMillis()
)

object Agents {
    val roles: List<AgentRole> = listOf(
        AgentRole("director", "Director", "🎬", "Runs the whole crew: pacing, look, titles, captions", "You are the Director. Plan a complete edit: pacing, aspect ratio, color look, title, captions, music balance."),
        AgentRole("scriptwriter", "Scriptwriter", "✍️", "Hook → story → CTA script from any topic", "You are the Scriptwriter. Write a short punchy script: hook, 2-3 beats, call to action."),
        AgentRole("storyboard", "Storyboard", "🗂️", "Scene cards laid across the timeline", "You are the Storyboard artist. Break the edit into labeled scenes."),
        AgentRole("cutter", "Cutter", "✂️", "Splits, trims and closes gaps for pacing", "You are the Cutter. Tighten pacing: split long takes, remove dead air, close gaps."),
        AgentRole("colorist", "Colorist", "🎨", "101 looks: cinema, teal-orange, noir, vintage…", "You are the Colorist. Choose LUTs and grade values that match the requested mood."),
        AgentRole("motion", "Motion", "🌀", "Fades, Ken Burns, keyframes with bezier easing", "You are the Motion designer. Add fades, slow zooms and keyframe animation."),
        AgentRole("typography", "Typography", "🔠", "Titles and lower-thirds that read on any screen", "You are the Typography designer. Style titles for readability and impact."),
        AgentRole("captions", "Captions", "💬", "SRT import, script spread, one-shot restyle", "You are the Caption specialist. Create and style readable captions."),
        AgentRole("sound", "Sound", "🎚️", "Levels, music ducking under dialogue", "You are the Sound mixer. Balance dialogue and music levels."),
        AgentRole("sfx", "SFX", "🔊", "Places sound-effect cue markers at cut points", "You are the SFX editor. Mark cut points where sound effects should land."),
        AgentRole("thumbnail", "Thumbnail", "🖼️", "Grabs the strongest frame as PNG", "You are the Thumbnail artist. Pick the most striking frame."),
        AgentRole("metadata", "Metadata", "🏷️", "Title, description and tags ready to publish", "You are the Metadata writer. Produce publish-ready title, description, tags."),
        AgentRole("scout", "Scout", "🔭", "Finds what's missing before you publish", "You are the Scout. Audit the edit for missing captions, music, hook and structure."),
        AgentRole("reviewer", "Reviewer", "✅", "Lints overlaps, gaps, loud audio, off-canvas", "You are the Reviewer. Find and fix technical problems in the timeline.")
    )

    fun role(id: String): AgentRole? = roles.firstOrNull { it.id == id.lowercase() }

    /** Compact catalog + project context for LLM providers. */
    fun llmContext(project: com.jadoonstudio.x.core.Project, selectedId: String?): String {
        val catalog = com.jadoonstudio.x.core.CommandRegistry.specs.joinToString("\n") { "${it.id} ${it.args}" }
        val clips = project.clips.joinToString("\n") {
            "id=${it.id.take(8)} kind=${it.kind} track=${it.trackId} name=\"${it.name}\" start=${it.startMs} dur=${it.durationMs}" +
                (if (it.text.isNotBlank()) " text=\"${it.text.take(40)}\"" else "")
        }
        return buildString {
            append("COMMAND CATALOG (verb + allowed args):\n").append(catalog)
            append("\n\nPROJECT: name=\"${project.name}\" ratio=${project.ratioW}:${project.ratioH} durationMs=${project.durationMs}")
            append("\nTRACKS: ").append(project.tracks.joinToString(", ") { "${it.id}${if (it.isAudio) "(audio)" else ""}" })
            append("\nCLIPS:\n").append(if (clips.isBlank()) "(empty)" else clips)
            append("\nSELECTED: ").append(selectedId?.take(8) ?: "none")
            append("\nPLAYHEAD rules: times are milliseconds. Reply ONLY with command lines, one per line, no prose, no code fences. Use only catalog verbs. Max 24 lines.")
        }
    }
}
