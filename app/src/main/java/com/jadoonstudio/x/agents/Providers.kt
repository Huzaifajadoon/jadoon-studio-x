package com.jadoonstudio.x.agents

enum class ProviderKind { OPENAI, ANTHROPIC, GEMINI }

enum class BillingGroup(val label: String) {
    FREE("Free"),
    FREE_LIMIT("Free Limit"),
    PAID("Paid"),
    VIDEO_AI("Video & Audio AI")
}

data class ProviderPreset(
    val id: String,
    val label: String,
    val baseUrl: String,
    val model: String,
    val kind: ProviderKind,
    val billingGroup: BillingGroup,
    val freeTier: String = "",
    val signupUrl: String = "",
    val description: String = "",
    val needsKey: Boolean = true
)

/**
 * The ONLY place authentication exists in Jadoon Studio X: an optional agent
 * API key, stored session-only (or Keystore-encrypted if remembered).
 * Lists 46+ latest 2026 providers spanning free/local, free-tier cloud,
 * frontier paid SOTA, and video/audio editing specialist APIs.
 */
object Providers {
    val presets: List<ProviderPreset> = listOf(
        // === FREE / NO KEY / LOCAL (Unlimited, private, offline-first) ===
        ProviderPreset("local", "Jadoon Local (Built-in)", "", "", ProviderKind.OPENAI, BillingGroup.FREE, "Unlimited offline", "", "14 deterministic local agent brains + offline NL engine", needsKey = false),
        ProviderPreset("ollama", "Ollama Local", "http://127.0.0.1:11434/v1", "llama3.2", ProviderKind.OPENAI, BillingGroup.FREE, "Unlimited local", "https://ollama.com/download", "Self-hosted open-weight models on your PC/LAN", needsKey = false),
        ProviderPreset("lmstudio", "LM Studio Local", "http://127.0.0.1:1234/v1", "local-model", ProviderKind.OPENAI, BillingGroup.FREE, "Unlimited local", "https://lmstudio.ai/", "Local desktop GUI inference server", needsKey = false),
        ProviderPreset("jan", "Jan Local", "http://127.0.0.1:1337/v1", "local-model", ProviderKind.OPENAI, BillingGroup.FREE, "Unlimited offline", "https://jan.ai/", "Privacy-first offline desktop AI", needsKey = false),
        ProviderPreset("vllm", "vLLM Server", "http://127.0.0.1:8000/v1", "Qwen/Qwen3-32B", ProviderKind.OPENAI, BillingGroup.FREE, "Unlimited local", "https://docs.vllm.ai/", "High-throughput self-hosted GPU server", needsKey = false),
        ProviderPreset("litellm", "LiteLLM Proxy", "http://127.0.0.1:4000/v1", "gpt-4.1-mini", ProviderKind.OPENAI, BillingGroup.FREE, "Self-hosted", "https://docs.litellm.ai/", "Unified gateway across 100+ LLMs", needsKey = false),
        ProviderPreset("custom", "Custom Webhook (OpenAI API)", "", "", ProviderKind.OPENAI, BillingGroup.FREE, "Custom endpoint", "", "Any OpenAI-compatible REST endpoint", needsKey = false),

        // === FREE TIER / GENEROUS QUOTA CLOUD ===
        ProviderPreset("gemini", "Google Gemini", "https://generativelanguage.googleapis.com/v1beta", "gemini-2.5-flash", ProviderKind.GEMINI, BillingGroup.FREE_LIMIT, "Free tier (1M ctx)", "https://aistudio.google.com/apikey", "Multimodal video/audio/text understanding + fast Flash"),
        ProviderPreset("openrouter", "OpenRouter", "https://openrouter.ai/api/v1", "deepseek/deepseek-r1:free", ProviderKind.OPENAI, BillingGroup.FREE_LIMIT, "20+ :free models", "https://openrouter.ai/keys", "Single key to 300+ free & paid models with failover"),
        ProviderPreset("groq", "Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile", ProviderKind.OPENAI, BillingGroup.FREE_LIMIT, "Fast free RPM", "https://console.groq.com/keys", "Ultra-fast LPU inference for real-time editing agents"),
        ProviderPreset("cerebras", "Cerebras", "https://api.cerebras.ai/v1", "llama-3.3-70b", ProviderKind.OPENAI, BillingGroup.FREE_LIMIT, "1M tok/day free", "https://cloud.cerebras.ai/", "Wafer-scale high-throughput open models"),
        ProviderPreset("sambanova", "SambaNova", "https://api.sambanova.ai/v1", "Meta-Llama-3.3-70B-Instruct", ProviderKind.OPENAI, BillingGroup.FREE_LIMIT, "Free tier RPM", "https://cloud.sambanova.ai/apis", "Fast RDU cloud inference"),
        ProviderPreset("nvidia", "NVIDIA NIM", "https://integrate.api.nvidia.com/v1", "meta/llama-3.3-70b-instruct", ProviderKind.OPENAI, BillingGroup.FREE_LIMIT, "Free dev credits", "https://build.nvidia.com/", "Nemotron & Llama hosted NIM endpoints"),
        ProviderPreset("huggingface", "Hugging Face Router", "https://router.huggingface.co/v1", "Qwen/Qwen2.5-72B-Instruct", ProviderKind.OPENAI, BillingGroup.FREE_LIMIT, "Open-source router", "https://huggingface.co/settings/tokens", "Access open-weight models via one token"),
        ProviderPreset("cohere", "Cohere", "https://api.cohere.ai/compatibility/v1", "command-r-plus", ProviderKind.OPENAI, BillingGroup.FREE_LIMIT, "Trial key (1K/mo)", "https://dashboard.cohere.com/api-keys", "Command R+ with strong instruction following"),
        ProviderPreset("qwen", "Alibaba Qwen (DashScope)", "https://dashscope-intl.aliyuncs.com/compatible-mode/v1", "qwen-plus", ProviderKind.OPENAI, BillingGroup.FREE_LIMIT, "Free starter quota", "https://dashscope.console.aliyun.com/apiKey", "Strong multilingual & coding/command models"),
        ProviderPreset("zhipu", "Z.ai / Zhipu GLM", "https://open.bigmodel.cn/api/paas/v4", "glm-4-flash", ProviderKind.OPENAI, BillingGroup.FREE_LIMIT, "Flash free tier", "https://open.bigmodel.cn/usercenter/apikeys", "Fast GLM-4 Flash / Plus series"),
        ProviderPreset("siliconflow", "SiliconFlow", "https://api.siliconflow.cn/v1", "deepseek-ai/DeepSeek-V3", ProviderKind.OPENAI, BillingGroup.FREE_LIMIT, "Free small models", "https://cloud.siliconflow.cn/account/ak", "Fast open-weight model hub"),
        ProviderPreset("chutes", "Chutes AI", "https://llm.chutes.ai/v1", "deepseek-ai/DeepSeek-V3", ProviderKind.OPENAI, BillingGroup.FREE_LIMIT, "Open AI cloud", "https://chutes.ai/", "Decentralized open-model endpoints"),
        ProviderPreset("cloudflare", "Cloudflare Workers AI", "https://api.cloudflare.com/client/v4/accounts/ACCOUNT_ID/ai/v1", "@cf/meta/llama-3.3-70b-instruct-fp8-fast", ProviderKind.OPENAI, BillingGroup.FREE_LIMIT, "10K neurons/day", "https://dash.cloudflare.com/", "Edge AI inference (replace ACCOUNT_ID in Base URL)"),
        ProviderPreset("github", "GitHub Models", "https://models.github.ai/inference", "openai/gpt-4.1-mini", ProviderKind.OPENAI, BillingGroup.FREE_LIMIT, "Check availability", "https://github.com/marketplace/models", "GitHub-hosted endpoint (legacy/account-dependent)"),

        // === PAID FRONTIER & SOTA (2026) ===
        ProviderPreset("openai", "OpenAI (GPT / Codex)", "https://api.openai.com/v1", "gpt-4.1-mini", ProviderKind.OPENAI, BillingGroup.PAID, "Pay-per-token", "https://platform.openai.com/api-keys", "GPT-4.1 / GPT-4o / o3-mini / Codex editing agents"),
        ProviderPreset("anthropic", "Anthropic Claude", "https://api.anthropic.com/v1", "claude-sonnet-4-20250514", ProviderKind.ANTHROPIC, BillingGroup.PAID, "Pay-per-token", "https://console.anthropic.com/settings/keys", "Top reasoning for multi-step timeline edits & script pacing"),
        ProviderPreset("xai", "xAI Grok", "https://api.x.ai/v1", "grok-3-mini", ProviderKind.OPENAI, BillingGroup.PAID, "Pay-per-token", "https://console.x.ai/", "Fast reasoning & real-time cultural trend awareness"),
        ProviderPreset("deepseek", "DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat", ProviderKind.OPENAI, BillingGroup.PAID, "Low-cost API", "https://platform.deepseek.com/api_keys", "DeepSeek Chat & R1 reasoning at very low token cost"),
        ProviderPreset("mistral", "Mistral AI", "https://api.mistral.ai/v1", "mistral-small-latest", ProviderKind.OPENAI, BillingGroup.PAID, "Pay-as-you-go", "https://console.mistral.ai/api-keys/", "Mistral Large / Small / Codestral"),
        ProviderPreset("perplexity", "Perplexity Sonar", "https://api.perplexity.ai", "sonar", ProviderKind.OPENAI, BillingGroup.PAID, "Pay-per-request", "https://www.perplexity.ai/settings/api", "Web-grounded research for trending hooks & metadata"),
        ProviderPreset("together", "Together AI", "https://api.together.xyz/v1", "meta-llama/Llama-3.3-70B-Instruct-Turbo", ProviderKind.OPENAI, BillingGroup.PAID, "Pay-per-token", "https://api.together.xyz/settings/api-keys", "Open-weight frontier cloud"),
        ProviderPreset("fireworks", "Fireworks AI", "https://api.fireworks.ai/inference/v1", "accounts/fireworks/models/llama-v3p3-70b-instruct", ProviderKind.OPENAI, BillingGroup.PAID, "Pay-per-token", "https://fireworks.ai/account/api-keys", "Ultra-fast open model hosting"),
        ProviderPreset("deepinfra", "DeepInfra", "https://api.deepinfra.com/v1/openai", "deepseek-ai/DeepSeek-V3", ProviderKind.OPENAI, BillingGroup.PAID, "Pay-as-you-go", "https://deepinfra.com/dash/api_keys", "Serverless GPU open models"),
        ProviderPreset("novita", "Novita AI", "https://api.novita.ai/v3/openai", "meta-llama/llama-3.3-70b-instruct", ProviderKind.OPENAI, BillingGroup.PAID, "Pay-per-token", "https://novita.ai/settings/key-management", "OpenAI-compatible GPU endpoints"),
        ProviderPreset("hyperbolic", "Hyperbolic", "https://api.hyperbolic.xyz/v1", "deepseek-ai/DeepSeek-R1", ProviderKind.OPENAI, BillingGroup.PAID, "Low-cost GPU", "https://app.hyperbolic.xyz/", "Affordable open-weight inference"),
        ProviderPreset("featherless", "Featherless AI", "https://api.featherless.ai/v1", "meta-llama/Llama-3.3-70B-Instruct", ProviderKind.OPENAI, BillingGroup.PAID, "Flat plan", "https://featherless.ai/", "Serverless open weights"),
        ProviderPreset("moonshot", "Moonshot Kimi", "https://api.moonshot.ai/v1", "moonshot-v1-8k", ProviderKind.OPENAI, BillingGroup.PAID, "Trial credit", "https://platform.moonshot.ai/console/api-keys", "Long-context Kimi assistant"),
        ProviderPreset("minimax", "MiniMax", "https://api.minimaxi.chat/v1", "abab6.5s-chat", ProviderKind.OPENAI, BillingGroup.PAID, "Pay-per-token", "https://www.minimaxi.com/platform", "Multimodal MiniMax models"),
        ProviderPreset("yi", "01.AI Yi", "https://api.lingyiwanwu.com/v1", "yi-lightning", ProviderKind.OPENAI, BillingGroup.PAID, "Starter credit", "https://platform.lingyiwanwu.com/apikeys", "Fast Yi Lightning series"),
        ProviderPreset("ai21", "AI21 Labs", "https://api.ai21.com/studio/v1", "jamba-mini", ProviderKind.OPENAI, BillingGroup.PAID, "Trial limit", "https://studio.ai21.com/account/api-key", "Jamba enterprise long-context"),
        ProviderPreset("baichuan", "Baichuan", "https://api.baichuan-ai.com/v1", "Baichuan4", ProviderKind.OPENAI, BillingGroup.PAID, "Trial credit", "https://platform.baichuan-ai.com/console/apikey", "Baichuan 4 model family"),
        ProviderPreset("stepfun", "StepFun", "https://api.stepfun.com/v1", "step-2-16k", ProviderKind.OPENAI, BillingGroup.PAID, "Trial credit", "https://platform.stepfun.com/interface-key", "Step-2 multimodal series"),
        ProviderPreset("anyscale", "Anyscale", "https://api.endpoints.anyscale.com/v1", "meta-llama/Meta-Llama-3-70B-Instruct", ProviderKind.OPENAI, BillingGroup.PAID, "Pay-per-token", "https://console.anyscale.com/", "Ray-backed enterprise endpoints"),
        ProviderPreset("baseten", "Baseten", "https://inference.baseten.co/v1", "deepseek-ai/DeepSeek-V3", ProviderKind.OPENAI, BillingGroup.PAID, "Trial credit", "https://app.baseten.co/settings/api_keys", "Dedicated open-model deployments"),
        ProviderPreset("vertex", "Google Vertex AI", "", "gemini-2.5-flash", ProviderKind.GEMINI, BillingGroup.PAID, "Enterprise GCP", "https://console.cloud.google.com/vertex-ai", "Custom regional Vertex endpoint"),
        ProviderPreset("azure", "Azure OpenAI", "", "gpt-4o-mini", ProviderKind.OPENAI, BillingGroup.PAID, "Enterprise Azure", "https://portal.azure.com/", "Custom Azure deployment URL"),
        ProviderPreset("bedrock", "AWS Bedrock", "", "anthropic.claude-sonnet-4", ProviderKind.OPENAI, BillingGroup.PAID, "Enterprise AWS", "https://console.aws.amazon.com/bedrock/", "Proxy endpoint for AWS Bedrock"),
        ProviderPreset("ibm", "IBM watsonx", "", "ibm/granite-3-8b-instruct", ProviderKind.OPENAI, BillingGroup.PAID, "Enterprise IBM", "https://cloud.ibm.com/iam/apikeys", "Enterprise Granite gateway"),
        ProviderPreset("databricks", "Databricks Mosaic AI", "", "databricks-meta-llama-3-3-70b-instruct", ProviderKind.OPENAI, BillingGroup.PAID, "Enterprise", "https://accounts.cloud.databricks.com/", "Databricks workspace serving URL"),
        ProviderPreset("snowflake", "Snowflake Cortex AI", "", "llama3.3-70b", ProviderKind.OPENAI, BillingGroup.PAID, "Enterprise", "https://app.snowflake.com/", "Snowflake Cortex endpoint"),
        ProviderPreset("replicate", "Replicate", "https://api.replicate.com/v1", "meta/meta-llama-3-70b-instruct", ProviderKind.OPENAI, BillingGroup.PAID, "Pay-per-run", "https://replicate.com/account/api-tokens", "Hosted open video & LLM models"),

        // === VIDEO & AUDIO SPECIALIST APIs (Key Vault Ready) ===
        ProviderPreset("twelvelabs", "TwelveLabs (Video AI)", "https://api.twelvelabs.io/v1.3", "marengo3.0", ProviderKind.OPENAI, BillingGroup.VIDEO_AI, "600 min free", "https://playground.twelvelabs.io/", "Video-native moment search (Marengo) & analysis (Pegasus)"),
        ProviderPreset("shotstack", "Shotstack (Cloud Render)", "https://api.shotstack.io/edit/v1", "render", ProviderKind.OPENAI, BillingGroup.VIDEO_AI, "10 min free", "https://dashboard.shotstack.io/", "JSON timeline rendering + AI captions & voiceover"),
        ProviderPreset("assemblyai", "AssemblyAI (ASR/Captions)", "https://api.assemblyai.com/v2", "universal-2", ProviderKind.OPENAI, BillingGroup.VIDEO_AI, "Free starter credit", "https://www.assemblyai.com/dashboard/", "Accurate speech-to-text, diarization & chapter markers"),
        ProviderPreset("deepgram", "Deepgram (Fast ASR)", "https://api.deepgram.com/v1", "nova-3", ProviderKind.OPENAI, BillingGroup.VIDEO_AI, "Free credit", "https://console.deepgram.com/", "Real-time low-latency captions & transcripts"),
        ProviderPreset("elevenlabs", "ElevenLabs (Voice & SFX)", "https://api.elevenlabs.io/v1", "eleven_multilingual_v2", ProviderKind.OPENAI, BillingGroup.VIDEO_AI, "Free monthly tier", "https://elevenlabs.io/app/settings/api-keys", "Studio AI voiceovers, dubbing & sound effects"),
        ProviderPreset("runway", "Runway (Gen Video VFX)", "https://api.dev.runwayml.com/v1", "gen4_turbo", ProviderKind.OPENAI, BillingGroup.VIDEO_AI, "Paid API", "https://dev.runwayml.com/", "AI B-roll generation, inpainting & video extensions"),
        ProviderPreset("kling", "Kling AI (Gen Video)", "https://api.klingai.com/v1", "kling-v2", ProviderKind.OPENAI, BillingGroup.VIDEO_AI, "Paid / trial", "https://klingai.com/", "High-motion text/image-to-video generation")
    )

    fun byGroup(group: BillingGroup?): List<ProviderPreset> =
        if (group == null) presets else presets.filter { it.billingGroup == group }

    fun preset(id: String): ProviderPreset = presets.firstOrNull { it.id == id } ?: presets[0]
}

