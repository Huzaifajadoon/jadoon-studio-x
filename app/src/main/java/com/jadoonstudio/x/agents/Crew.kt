package com.jadoonstudio.x.agents

import com.jadoonstudio.x.core.CommandParser
import com.jadoonstudio.x.core.CommandRegistry
import com.jadoonstudio.x.core.Engine
import com.jadoonstudio.x.core.NaturalLanguage
import com.jadoonstudio.x.core.TypoCorrector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

data class CrewSettings(
    val providerId: String = "local",
    val baseUrl: String = "",
    val model: String = "",
    val apiKey: String = "",
    val aiTranslate: Boolean = true,
    val autoApply: Boolean = false,
    val accessMode: AgentAccessMode = AgentAccessMode.ASK_BEFORE_APPLY
) {
    val preset: ProviderPreset get() = Providers.preset(providerId)
    val isSpecialist: Boolean get() = preset.billingGroup == BillingGroup.VIDEO_AI
    val hasRemote: Boolean get() = providerId != "local" &&
        !isSpecialist &&
        (apiKey.isNotBlank() || !preset.needsKey) &&
        (baseUrl.isNotBlank() || preset.baseUrl.isNotBlank())
    val effectiveBase: String get() = baseUrl.ifBlank { preset.baseUrl }
    val effectiveModel: String get() = model.ifBlank { preset.model }
}

/**
 * Plan → preview → approve → apply (default), OR full autonomous control when
 * an authenticated remote API agent is active and [CrewSettings.autoApply] is ON
 * (always executed as a single undoable batch so the user can revert in 1 tap).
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
            if (s.isSpecialist) {
                onNote("${s.preset.label} is a media specialist API — open the Specialist tab to use it directly (falling back to local brain)")
            }
            if (s.hasRemote) {
                try {
                    val reply = Providers.chat(
                        s.effectiveBase, s.effectiveModel, s.preset.kind, s.apiKey,
                        role.systemPrompt + " You control a video editor through commands.",
                        Agents.llmContext(state.project, state.selectedClipId) + "\n\nINTENT: " + intent
                    )
                    cmds = sanitize(reply)
                    source = s.preset.label
                    if (cmds.isEmpty()) { onNote("${role.label}: no valid commands returned — using local brain"); cmds = null }
                } catch (e: Exception) {
                    onNote("${role.label}: ${SecretRedactor.redact(e.message.orEmpty()).take(120)} — using local brain")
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
                else "${cmds.size} commands from ${s.preset.label}.",
                commands = cmds, source = source
            )
            val effectiveMode = if (s.autoApply && s.accessMode == AgentAccessMode.ASK_BEFORE_APPLY) AgentAccessMode.AUTO_ALLOW else s.accessMode
            val decisions = cmds.map { it to AgentPermissions.evaluate(it, effectiveMode) }
            val deniedCount = decisions.count { it.second == GateDecision.DENY }
            val allowedCmds = decisions.filter { it.second != GateDecision.DENY }.map { it.first }
            val allAutoAllow = decisions.isNotEmpty() && decisions.all { it.second == GateDecision.ALLOW }

            if (effectiveMode == AgentAccessMode.READ_ONLY) {
                pending[plan.id] = plan.copy(summary = "${plan.summary} (Read-only mode — preview only)")
                onPlan(pending[plan.id]!!)
                onNote("${plan.title}: Read-Only mode blocked execution (${cmds.size} previewed)")
            } else if (allAutoAllow && s.hasRemote && source != "free local brain" && allowedCmds.isNotEmpty()) {
                val results = engine.executeBatch(allowedCmds, plan.title)
                val okCount = results.count { it.ok }
                onNote("${plan.title} (auto): applied $okCount/${allowedCmds.size} commands — Undo reverts all")
            } else {
                val gatedPlan = plan.copy(
                    commands = allowedCmds,
                    summary = if (deniedCount > 0) "${plan.summary} ($deniedCount blocked by permission gate)" else plan.summary
                )
                pending[gatedPlan.id] = gatedPlan
                onPlan(gatedPlan)
            }
        }
    }

    /** Director pipeline: full local auto-edit + reviewer lint in one plan. */
    fun auto(intent: String) {
        scope.launch {
            val s = settings()
            if (s.isSpecialist) {
                onNote("${s.preset.label} is a media specialist API — open the Specialist tab to use it directly (falling back to local crew)")
            }
            val p = engine.state.project
            val cmds = if (s.hasRemote) {
                runCatching {
                    val reply = Providers.chat(
                        s.effectiveBase, s.effectiveModel, s.preset.kind, s.apiKey,
                        "You are the Director. Produce a complete video edit using commands only.",
                        Agents.llmContext(p, engine.state.selectedClipId) + "\n\nINTENT: " + intent
                    )
                    sanitize(reply).takeIf { it.isNotEmpty() }
                }.getOrNull()
            } else null

            val finalCmds = cmds ?: ((localBrain1("director", intent, p, null) ?: emptyList()) +
                (localBrain2("reviewer", intent, p, null) ?: emptyList())).distinct()
            val src = if (cmds != null) s.preset.label else "free local crew"
            val plan = AgentPlan(
                id = "p${++counter}", roleId = "director", title = "🎬 Director pipeline",
                summary = "Multi-agent auto-edit (${finalCmds.size} steps) via $src.",
                commands = finalCmds, source = src
            )
            val effectiveMode = if (s.autoApply && s.accessMode == AgentAccessMode.ASK_BEFORE_APPLY) AgentAccessMode.AUTO_ALLOW else s.accessMode
            val decisions = finalCmds.map { it to AgentPermissions.evaluate(it, effectiveMode) }
            val allowedCmds = decisions.filter { it.second != GateDecision.DENY }.map { it.first }
                        if (effectiveMode == AgentAccessMode.READ_ONLY) {
                onNote("${plan.title}: Read-Only mode blocked execution (${finalCmds.size} previewed)")
                onPlan(plan.copy(summary = "${plan.summary} (Read-only mode — preview only)"))
                return@launch
                        }
            
            val allAutoAllow = decisions.isNotEmpty() && decisions.all { it.second == GateDecision.ALLOW }

            if (allAutoAllow && s.hasRemote && cmds != null && allowedCmds.isNotEmpty()) {
                val results = engine.executeBatch(allowedCmds, plan.title)
                onNote("🎬 Director (auto): applied ${results.count { it.ok }}/${allowedCmds.size} commands — Undo reverts all")
            } else {
                val gatedPlan = plan.copy(commands = allowedCmds)
                pending[gatedPlan.id] = gatedPlan
                onPlan(gatedPlan)
            }
        }
    }

    fun approve(id: String) {
                if (settings().accessMode == AgentAccessMode.READ_ONLY) {
            onNote("Read-Only mode is ON — switch to Ask First or Auto Allow in Settings to apply plans")
            return
                }
            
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

    /** NL → commands: remote provider when configured, otherwise silent typo/offline engine. */
    suspend fun nlCommands(input: String): List<String> {
        TypoCorrector.repair(input)?.let { return listOf(it) }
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
                val candidate = if (CommandRegistry.isValid(parsed.verb)) line else TypoCorrector.repair(line) ?: return@mapNotNull null
                val v = CommandParser.parse(candidate)?.verb ?: return@mapNotNull null
                if (CommandRegistry.isValid(v) && !v.startsWith("agent.")) candidate else null
            }
            .take(36)
    }
}

