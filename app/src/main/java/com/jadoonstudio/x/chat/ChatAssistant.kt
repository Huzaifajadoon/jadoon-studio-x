package com.jadoonstudio.x.chat

import com.jadoonstudio.x.agents.AgentAccessMode
import com.jadoonstudio.x.agents.AgentPermissions
import com.jadoonstudio.x.agents.GateDecision
import com.jadoonstudio.x.core.CommandParser
import com.jadoonstudio.x.core.CommandRegistry
import com.jadoonstudio.x.core.EditorState
import com.jadoonstudio.x.core.NaturalLanguage
import com.jadoonstudio.x.core.TypoCorrector

enum class ChatBlockStatus {
    NONE,
    PENDING_APPROVAL,
    APPLIED,
    DISCARDED
}

data class ChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val proposedCommands: List<String> = emptyList(),
    val status: ChatBlockStatus = ChatBlockStatus.NONE,
    val source: String = "",
    val diffSummary: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Standalone multi-turn Chat engine.
 * Strictly separated from Crew/Agents: NEVER calls Crew.run() or agent.* commands.
 * Reuses only pure core/ (CommandRegistry, CommandParser, TypoCorrector, NaturalLanguage)
 * and AgentPermissions gating.
 */
object ChatAssistant {

    private val FENCE_REGEX = Regex("""```(?:commands|cmd|sh|text)?\s*\n([\s\S]*?)```""", RegexOption.IGNORE_CASE)

    fun buildSystemPrompt(): String =
        "You are the built-in editing assistant inside Jadoon Studio X (a mobile video editor).\n" +
            "- If the user asks a question, answer clearly in plain text with NO command block.\n" +
            "- If the user asks to edit the video, write 1 short friendly sentence explaining the change, " +
            "followed by a fenced block using exactly ```commands on its own line, one valid editor command per line, and ``` on the closing line.\n" +
            "- Use ONLY commands from the catalog provided in the user context. Never invent verbs and never use agent.* commands.\n" +
            "- Times are in milliseconds (e.g. 2500) or seconds (e.g. 2.5s)."

    fun buildEditorContext(state: EditorState): String {
        val project = state.project
        val catalog = CommandRegistry.specs
            .filterNot { it.id.startsWith("agent.") }
            .joinToString("\n") { "${it.id} ${it.args}".trim() }
        val clips = project.clips.joinToString("\n") {
            "id=${it.id} kind=${it.kind} track=${it.trackId} name=\"${it.name}\" start=${it.startMs} dur=${it.durationMs}" +
                (if (it.text.isNotBlank()) " text=\"${it.text.take(40)}\"" else "")
        }
        return buildString {
            append("EDITOR STATE:\n")
            append("PROJECT: name=\"${project.name}\" ratio=${project.ratioW}:${project.ratioH} fps=${project.fps} durationMs=${project.durationMs}\n")
            append("PLAYHEAD_MS: ${state.playheadMs}\n")
            append("SELECTED_CLIP_ID: ${state.selectedClipId ?: "none"}\n")
            append("TRACKS: ").append(project.tracks.joinToString(", ") { "${it.id}${if (it.isAudio) "(audio)" else ""}" }).append("\n")
            append("CLIPS:\n").append(if (clips.isBlank()) "(empty)" else clips).append("\n\n")
            append("AVAILABLE COMMANDS:\n").append(catalog)
        }
    }

    /** Extracts valid non-agent commands strictly from fenced code blocks so Q&A never forces edits. */
    fun extractCommands(reply: String): List<String> {
        val blocks = FENCE_REGEX.findAll(reply).map { it.groupValues[1] }.toList()
        if (blocks.isEmpty()) return emptyList()
        return blocks
            .flatMap { it.lines() }
            .map { it.trim().replace(Regex("^[-*•]\\s*"), "").replace(Regex("^\\d+[.)]\\s*"), "") }
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .mapNotNull { line ->
                val parsed = CommandParser.parse(line) ?: return@mapNotNull null
                val candidate = if (CommandRegistry.isValid(parsed.verb)) line else TypoCorrector.repair(line) ?: return@mapNotNull null
                val verb = CommandParser.parse(candidate)?.verb ?: return@mapNotNull null
                if (CommandRegistry.isValid(verb) && !verb.startsWith("agent.")) candidate else null
            }
            .take(36)
    }

    /** Strips fenced command blocks from the displayed chat bubble text. */
    fun stripCommandBlock(reply: String): String =
        FENCE_REGEX.replace(reply, "").trim()

    /** Filters commands through AgentPermissions and builds a concise user-facing summary. */
    fun gateCommands(
        commands: List<String>,
        mode: AgentAccessMode
    ): Pair<List<String>, String> {
        if (commands.isEmpty()) return emptyList<String>() to ""
        val decisions = commands.map { it to AgentPermissions.evaluate(it, mode) }
        val allowed = decisions.filter { it.second != GateDecision.DENY }.map { it.first }
        val deniedCount = decisions.count { it.second == GateDecision.DENY }
        val destructiveCount = allowed.count { AgentPermissions.isDestructiveCommand(it) }
        val summary = buildString {
            append("${allowed.size} step(s)")
            if (destructiveCount > 0) append(" · $destructiveCount destructive")
            if (deniedCount > 0) append(" · $deniedCount blocked by permission mode")
        }
        return allowed to summary
    }

    /** Silent offline fallback: TypoCorrector -> NaturalLanguage rules (never calls Crew). */
    fun offlineFallback(userText: String, state: EditorState): List<String> {
        TypoCorrector.repair(userText)?.let { repaired ->
            val verb = CommandParser.parse(repaired)?.verb.orEmpty()
            if (CommandRegistry.isValid(verb) && !verb.startsWith("agent.")) return listOf(repaired)
        }
        return NaturalLanguage.translate(userText, state)
            .filter { line ->
                val verb = CommandParser.parse(line)?.verb.orEmpty()
                CommandRegistry.isValid(verb) && !verb.startsWith("agent.")
            }
    }
}
