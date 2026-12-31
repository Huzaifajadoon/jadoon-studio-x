package com.jadoonstudio.x.agents

/**
 * Warp-inspired Secret Redaction helper.
 * Masks API keys and bearer tokens across UI badges, command blocks,
 * error messages, and copied logs so credentials never leak accidentally.
 */
object SecretRedactor {

    private val KEY_PATTERN = Regex(
        """\b((?:sk|pk|rk|AIza|hf|gsk|xai|nvapi|r8|fal|cpl|csk|tvly|ghp|gho)-[A-Za-z0-9_\-]{8,})\b"""
    )

    private val BEARER_PATTERN = Regex(
        """(?i)(Bearer\s+)([A-Za-z0-9._\-]{12,})"""
    )

    /** Masks a standalone API key for badge display (e.g. `sk-••••••••4a2d`). */
    fun maskKey(raw: String): String {
        val clean = raw.trim()
        if (clean.isEmpty()) return "Not set"
        if (clean.length <= 8) return "••••••••"
        val prefix = clean.take(4)
        val suffix = clean.takeLast(4)
        return "$prefix••••••••$suffix"
    }

    /** Redacts any accidental API keys or Bearer tokens embedded inside text logs. */
    fun redact(text: String): String {
        if (text.isBlank()) return text
        var out = KEY_PATTERN.replace(text) { m -> maskKey(m.groupValues[1]) }
        out = BEARER_PATTERN.replace(out) { m -> "${m.groupValues[1]}${maskKey(m.groupValues[2])}" }
        return out
    }
}

