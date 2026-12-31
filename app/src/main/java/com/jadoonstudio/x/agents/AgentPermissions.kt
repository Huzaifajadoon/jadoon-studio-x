package com.jadoonstudio.x.agents

/**
 * Claude Code / OpenChatCut-inspired Permission Gate Engine.
 * Evaluation order is strictly DENY -> ASK -> ALLOW.
 * Ensures external AI agents can never run destructive or paid actions silently
 * unless the user explicitly enables AUTO_ALLOW.
 */
enum class AgentAccessMode {
    READ_ONLY,         // Q&A / planning only — blocks every mutating command
    ASK_BEFORE_APPLY,  // Default — previews proposed command block for 1-tap approval
    AUTO_ALLOW         // Autonomous full control (user explicitly opted in)
}

enum class GateDecision {
    ALLOW,
    ASK,
    DENY
}

object AgentPermissions {

    private val READ_VERBS = setOf(
        "help", "list", "info", "status", "inspect", "stats", "find", "search", "explain", "preview"
    )

    private val DESTRUCTIVE_VERBS = setOf(
        "delete", "remove", "clear", "reset", "wipe", "export", "render", "replace"
    )

    fun isReadOnlyCommand(commandLine: String): Boolean {
        val head = commandLine.trim().lowercase().substringBefore(" ")
        val prefix = head.substringBefore(".")
        val suffix = head.substringAfter(".", "")
        return prefix in READ_VERBS || suffix in READ_VERBS
    }

    fun isDestructiveCommand(commandLine: String): Boolean {
        val first = commandLine.trim().lowercase().substringBefore(" ")
        return DESTRUCTIVE_VERBS.any { first == it || first.startsWith("$it.") || first.endsWith(".$it") }
    }

    fun evaluate(
        commandLine: String,
        mode: AgentAccessMode,
        deniedVerbs: Set<String> = emptySet(),
        alwaysAskDestructive: Boolean = true
    ): GateDecision {
        val clean = commandLine.trim().lowercase()
        if (clean.isEmpty()) return GateDecision.DENY

        val head = clean.substringBefore(" ")
        // 1. Explicit DENY always wins
        if (deniedVerbs.any { head == it.lowercase() || head.startsWith("${it.lowercase()}.") }) {
            return GateDecision.DENY
        }

        // 2. Read-only inspection commands always allowed
        if (isReadOnlyCommand(clean)) return GateDecision.ALLOW

        // 3. Mode check
        return when (mode) {
            AgentAccessMode.READ_ONLY -> GateDecision.DENY
            AgentAccessMode.ASK_BEFORE_APPLY -> GateDecision.ASK
            AgentAccessMode.AUTO_ALLOW -> {
                if (alwaysAskDestructive && isDestructiveCommand(clean)) GateDecision.ASK
                else GateDecision.ALLOW
            }
        }
    }
}

