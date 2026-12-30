package com.jadoonstudio.x.agents

enum class ProviderKind { OPENAI, ANTHROPIC, GEMINI }

data class ProviderPreset(
    val id: String,
    val label: String,
    val baseUrl: String,
    val model: String,
    val kind: ProviderKind,
    val freeTier: String = ""
)

/** The ONLY place a "login" exists: an optional API key, stored on-device. */
object Providers {
    val presets: List<ProviderPreset> = listOf(
        ProviderPreset("local", "Jadoon Local (no key, offline)", "", "", ProviderKind.OPENAI, "always free"),
        ProviderPreset("openrouter", "OpenRouter", "https://openrouter.ai/api/v1", "meta-llama/llama-3.3-70b-instruct:free", ProviderKind.OPENAI, "free models"),
        ProviderPreset("groq", "Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile", ProviderKind.OPENAI, "free tier"),
        ProviderPreset("gemini", "Google Gemini", "https://generativelanguage.googleapis.com/v1beta", "gemini-2.0-flash", ProviderKind.GEMINI, "free tier"),
        ProviderPreset("openai", "OpenAI", "https://api.openai.com/v1", "gpt-4o-mini", ProviderKind.OPENAI),
        ProviderPreset("anthropic", "Anthropic", "https://api.anthropic.com/v1", "claude-3-5-haiku-latest", ProviderKind.ANTHROPIC),
        ProviderPreset("deepseek", "DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat", ProviderKind.OPENAI),
        ProviderPreset("mistral", "Mistral", "https://api.mistral.ai/v1", "mistral-small-latest", ProviderKind.OPENAI, "free tier"),
        ProviderPreset("together", "Together", "https://api.together.xyz/v1", "meta-llama/Llama-3.3-70B-Instruct-Turbo", ProviderKind.OPENAI),
        ProviderPreset("xai", "xAI Grok", "https://api.x.ai/v1", "grok-2-latest", ProviderKind.OPENAI),
        ProviderPreset("cerebras", "Cerebras", "https://api.cerebras.ai/v1", "llama-3.3-70b", ProviderKind.OPENAI, "free tier"),
        ProviderPreset("fireworks", "Fireworks", "https://api.fireworks.ai/inference/v1", "accounts/fireworks/models/llama-v3p3-70b-instruct", ProviderKind.OPENAI),
        ProviderPreset("sambanova", "SambaNova", "https://api.sambanova.ai/v1", "Meta-Llama-3.3-70B-Instruct", ProviderKind.OPENAI, "free tier"),
        ProviderPreset("github", "GitHub Models", "https://models.github.ai/inference", "openai/gpt-4o-mini", ProviderKind.OPENAI, "free tier"),
        ProviderPreset("custom", "Custom (OpenAI-compatible)", "", "", ProviderKind.OPENAI)
    )

    fun preset(id: String): ProviderPreset = presets.firstOrNull { it.id == id } ?: presets[0]
}
