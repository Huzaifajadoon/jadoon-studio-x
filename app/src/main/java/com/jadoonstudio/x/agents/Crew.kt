package com.jadoonstudio.x.agents

import com.jadoonstudio.x.core.CommandParser
import com.jadoonstudio.x.core.CommandRegistry
import com.jadoonstudio.x.core.Engine
import com.jadoonstudio.x.core.NaturalLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

data class CrewSettings(
    val providerId: String = "local",
    val baseUrl: String = "",
    val model: String = "",
    val apiKey: String = "",
    val aiTranslate: Boolean = true
) {
    val preset: ProviderPreset get() = Providers.preset(providerId)
    val hasRemote: Boolean get() = providerId != "local" && apiKey.isNotBlank() &&
        (baseUrl.isNotBlank() || preset.baseUrl.isNotBlank())
    val effectiveBase: String get() = baseUrl.ifBlank { preset.baseUrl }
    val effectiveModel: String get() = model.ifBlank { preset.model }
}

/**
 * Plan → preview → approve → apply. Every agent (LLM or free local brain)
 * emits ONLY registry commands, validated before the user ever sees them.
 */
class Crew(
    private val engine: Engine,
    private val scope: CoroutineScope,
    private val settings: () -> CrewSettings,
    private val onPlan: (AgentPlan) -> Unit,
    private val onNote: (String) -> Unit
) {
    private val pending = LinkedHashMap<String, AgentPlan>()
    private var counter = 0

    fun plans(): List<AgentPlan> = pending.values.toList()

    fun run(roleId: String, intent: String) {
        val role = Agents.role(roleId)
        if (role == null) { onNote("Unknown agent '$roleId' — try agent.list"); return }
        scope.launch {
            val state = engine.state
            var source = "free local brain"
            var cmds: List<String>? = null
            val s = settings()
            if (s.hasRemote) {
                try {
                    val reply = Providers.chat(
                        s.effectiveBase, s.effectiveModel, s.preset.kind, s.apiKey,
                        role.systemPrompt + " You control a video editor through commands.",
                        Agents.llmContext(state.project, state.selectedClipId) + "\n\nINTENT: " + intent
                    )
                    cmds = sanitize(reply)
                    source = s.preset.label
                    if (cmds.isEmpty()) { onNote("${role.label}: provider returned no valid commands — using local brain"); cmds = null }
                } catch (e: Exception) {
                    onNote("${role.label}: ${e.message?.take(120)} — using free local brain")
                }
            }
            if (cmds == null) {
                cmds = localBrain1(role.id, intent, state.project, state.selectedClipId)
                    ?: localBrain2(role.id, intent, state.project, state.selectedClipId)
                    ?: emptyList()
                source = "free local brain"
            }
            val plan = AgentPlan(
                id = "p${++counter}", roleId = role.id,
                title = "${role.emoji} ${role.label}",
                summary = if (source == "free local brain") localSummary(role.id, cmds, state.project)
                else "${cmds.size} commands from ${s.preset.label}. Review, then approve.",
                commands = cmds, source = source
            )
            pending[plan.id] = plan
            onPlan(plan)
        }
    }

    /** Director pipeline: full local auto-edit + reviewer lint in one plan. */
    fun auto(intent: String) {
        scope.launch {
            val p = engine.state.project
            val cmds = (localBrain1("director", intent, p, null) ?: emptyList()) +
                (localBrain2("reviewer", intent, p, null) ?: emptyList())
            val plan = AgentPlan(
                id = "p${++counter}", roleId = "director", title = "🎬 Director pipeline",
                summary = "Multi-agent auto-edit: pacing, look, fades, title, captions, music + technical review (${cmds.size} steps).",
                commands = cmds.distinct(), source = "free local crew"
            )
            pending[plan.id] = plan
            onPlan(plan)
        }
    }

    fun approve(id: String) {
        val plan = pending.remove(id)
        if (plan == null) { onNote("Plan '$id' not found (already applied or rejected)"); return }
        if (plan.commands.isEmpty()) { onNote("${plan.title}: nothing to apply"); return }
        val results = engine.executeBatch(plan.commands, plan.title)
        val okCount = results.count { it.ok }
        onNote("${plan.title}: applied $okCount/${plan.commands.size} commands (one undo step)")
    }

    fun reject(id: String) {
        val plan = pending.remove(id)
        onNote(if (plan != null) "${plan.title} rejected" else "Plan '$id' not found")
    }

    fun list(): String = Agents.roles.joinToString("\n") { "${it.emoji} ${it.id} — ${it.tagline}" }

    /** NL → commands: provider when configured, otherwise the free offline translator. */
    suspend fun nlCommands(input: String): List<String> {
        val s = settings()
        if (s.hasRemote && s.aiTranslate) {
            try {
                val reply = Providers.chat(
                    s.effectiveBase, s.effectiveModel, s.preset.kind, s.apiKey,
                    "Translate the user request into editor commands. Reply ONLY command lines.",
                    Agents.llmContext(engine.state.project, engine.state.selectedClipId) + "\n\nREQUEST: " + input
                )
                val cmds = sanitize(reply)
                if (cmds.isNotEmpty()) return cmds
            } catch (_: Exception) {
            }
        }
        return NaturalLanguage.translate(input, engine.state)
    }

    private fun sanitize(reply: String): List<String> {
        return reply.lines()
            .map { it.trim().removePrefix("```").trim() }
            .map { it.replace(Regex("^[-*•]\\s*"), "").replace(Regex("^\\d+[.)]\\s*"), "") }
            .filter { it.isNotBlank() && !it.startsWith("```") && !it.startsWith("#") }
            .mapNotNull { line ->
                val parsed = CommandParser.parse(line) ?: return@mapNotNull null
                if (CommandRegistry.isValid(parsed.verb) && !parsed.verb.startsWith("agent.")) line else null
            }
            .take(24)
    }
}
