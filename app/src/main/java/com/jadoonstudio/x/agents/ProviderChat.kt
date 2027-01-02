package com.jadoonstudio.x.agents

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Minimal HTTPS chat client for optional provider presets.
 * No SDKs, no extra dependencies: HttpURLConnection + org.json (on Android).
 *
 * SECURITY: the API key is only ever sent as an auth header (or Gemini's
 * required query param) to the configured endpoint. It is never logged,
 * never included in exception messages, and never persisted here.
 */

/** One chat round-trip. Throws IOException with a readable, key-free message. */
suspend fun Providers.chat(
    baseUrl: String,
    model: String,
    kind: ProviderKind,
    apiKey: String,
    system: String,
    user: String
): String = withContext(Dispatchers.IO) {
        val base = baseUrl.trim().trimEnd('/')
    val isLoopback = base.startsWith("http://127.0.0.1") || base.startsWith("http://localhost")
    require(apiKey.isNotBlank() || isLoopback) { "API key is empty — add one in Settings or use Jadoon Local" }

    require(base.startsWith("https://") || base.startsWith("http://")) {
        "Endpoint must start with https:// (got '${base.take(40)}')"
    }
        when (kind) {
        ProviderKind.OPENAI -> openAiChat(base, model, apiKey, system, user)
        ProviderKind.ANTHROPIC -> anthropicChat(base, model, apiKey, system, user)
        ProviderKind.GEMINI -> geminiChat(base, model, apiKey, system, user)
    }
}

/** One turn in a multi-turn chat conversation. role = "user" or "assistant". */
data class ChatTurn(val role: String, val text: String)

/** Multi-turn chat round-trip across OpenAI-compatible, Anthropic, and Gemini APIs. */
suspend fun Providers.chatMessages(
    baseUrl: String,
    model: String,
    kind: ProviderKind,
    apiKey: String,
    system: String,
    turns: List<ChatTurn>
): String = withContext(Dispatchers.IO) {
    val base = baseUrl.trim().trimEnd('/')
    val isLoopback = base.startsWith("http://127.0.0.1") || base.startsWith("http://localhost")
    require(apiKey.isNotBlank() || isLoopback) { "API key is empty — add one in Settings" }
    require(base.startsWith("https://") || base.startsWith("http://")) {
        "Endpoint must start with https:// (got '${base.take(40)}')"
    }
        val rawTurns = turns.filter { it.text.isNotBlank() }.takeLast(12)
    require(rawTurns.isNotEmpty()) { "Message is empty" }
    val safeTurns = mutableListOf<ChatTurn>()
    for (t in rawTurns) {
        val normRole = if (t.role == "assistant") "assistant" else "user"
        if (safeTurns.isNotEmpty() && safeTurns.last().role == normRole) {
            val prev = safeTurns.removeAt(safeTurns.lastIndex)
            safeTurns.add(ChatTurn(normRole, "${prev.text}\n\n${t.text}"))
        } else {
            safeTurns.add(ChatTurn(normRole, t.text))
        }
    }
    when (kind) {
        ProviderKind.OPENAI -> {
            val url = if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
            val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", system))
            safeTurns.forEach { msgs.put(JSONObject().put("role", if (it.role == "assistant") "assistant" else "user").put("content", it.text)) }
            val body = JSONObject().put("model", model).put("temperature", 0.3).put("max_tokens", 1400).put("messages", msgs)
            val headers = if (apiKey.isNotBlank()) mapOf("Authorization" to "Bearer $apiKey") else emptyMap()
            val json = post(url, body, headers)
            val content = json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content")
            if (content.isNullOrBlank()) throw IOException("provider returned an empty completion")
            content
        }
        ProviderKind.ANTHROPIC -> {
            val url = if (base.endsWith("/messages")) base else "$base/messages"
            val msgs = JSONArray()
            safeTurns.forEach { msgs.put(JSONObject().put("role", if (it.role == "assistant") "assistant" else "user").put("content", it.text)) }
            val body = JSONObject().put("model", model).put("max_tokens", 1400).put("temperature", 0.3).put("system", system).put("messages", msgs)
            val json = post(url, body, mapOf("x-api-key" to apiKey, "anthropic-version" to "2023-06-01"))
            val parts = json.optJSONArray("content") ?: throw IOException("provider returned no content")
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                if (part.optString("type") == "text") sb.append(part.optString("text"))
            }
            if (sb.isEmpty()) throw IOException("provider returned an empty completion")
            sb.toString()
        }
        ProviderKind.GEMINI -> {
            val url = "$base/models/${model}:generateContent"
            val contents = JSONArray()
            safeTurns.forEach {
                contents.put(
                    JSONObject()
                        .put("role", if (it.role == "assistant") "model" else "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", it.text)))
                )
            }
            val body = JSONObject()
                .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
                .put("contents", contents)
                .put("generationConfig", JSONObject().put("temperature", 0.3).put("maxOutputTokens", 1400))
            val json = post(url, body, mapOf("x-goog-api-key" to apiKey))
            val parts = json.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                ?: throw IOException("Gemini returned no candidates (safety block or bad model)")
            val sb = StringBuilder()
            for (i in 0 until parts.length()) sb.append(parts.optJSONObject(i)?.optString("text") ?: "")
            if (sb.isEmpty()) throw IOException("Gemini returned an empty completion")
            sb.toString()
        }
    }
}

/** Connection test used by Settings. Returns a short human-readable result. */
suspend fun Providers.test(
    baseUrl: String,
    model: String,
    kind: ProviderKind,
    apiKey: String
): String {
    val reply = chat(baseUrl, model, kind, apiKey, "You are a connection test.", "Reply with exactly: OK")
    return "Connected ✓ (${model.ifBlank { "default model" }}) — replied: ${reply.trim().take(40)}"
}

/**
 * Fetches live model IDs from the provider's /models endpoint where supported.
 * OpenAI-compatible: GET {base}/models
 * Gemini: GET {base}/models (x-goog-api-key header)
 * Throws IOException with a readable, key-free message on failure.
 */
suspend fun Providers.fetchModels(
    baseUrl: String,
    kind: ProviderKind,
    apiKey: String
): List<String> = withContext(Dispatchers.IO) {
    val base = baseUrl.trim().trimEnd('/')
    val isLoopback = base.startsWith("http://127.0.0.1") || base.startsWith("http://localhost")
    require(apiKey.isNotBlank() || isLoopback) { "API key is empty — add one first" }
    require(base.startsWith("https://") || base.startsWith("http://")) {
        "Endpoint must start with https://"
    }
    if (kind == ProviderKind.ANTHROPIC) {
        throw IOException("Anthropic does not expose a public model-list endpoint here — type the model ID manually")
    }
    val url = if (base.endsWith("/models")) base else "$base/models"
    val headers = when (kind) {
        ProviderKind.GEMINI -> mapOf("x-goog-api-key" to apiKey)
        else -> if (apiKey.isNotBlank()) mapOf("Authorization" to "Bearer $apiKey") else emptyMap()
    }
    val json = getJson(url, headers)
    val list = mutableListOf<String>()
    if (kind == ProviderKind.GEMINI) {
        val arr = json.optJSONArray("models") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val name = arr.optJSONObject(i)?.optString("name").orEmpty().removePrefix("models/").trim()
            if (name.isNotBlank()) list.add(name)
        }
    } else {
        val arr = json.optJSONArray("data") ?: json.optJSONArray("models") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val id = arr.optJSONObject(i)?.optString("id")?.ifBlank { null }
                ?: arr.optJSONObject(i)?.optString("name").orEmpty()
            if (id.isNotBlank()) list.add(id.trim())
        }
    }
    list.distinct().sorted().take(120)
}

/** Downloads an optional remote provider-presets JSON array from an HTTPS URL. */
suspend fun Providers.fetchRemotePresetsJson(jsonUrl: String): String = withContext(Dispatchers.IO) {
    val clean = jsonUrl.trim()
    require(clean.startsWith("https://")) { "Remote presets URL must start with https://" }
    val conn = (URL(clean).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 10_000
        readTimeout = 15_000
        setRequestProperty("Accept", "application/json")
    }
    try {
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        if (code !in 200..299) throw IOException("HTTP $code: failed to load remote presets")
        if (text.isBlank()) throw IOException("Remote presets file was empty")
        text
    } finally {
        conn.disconnect()
    }
}

private fun getJson(url: String, headers: Map<String, String>): JSONObject {
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 12_000
        readTimeout = 20_000
        setRequestProperty("Accept", "application/json")
        headers.forEach { (k, v) -> setRequestProperty(k, v) }
    }
    try {
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        if (code !in 200..299) throw IOException("HTTP $code: ${providerError(text, code)}")
        return runCatching { JSONObject(text) }.getOrElse { throw IOException("provider reply was not JSON") }
    } finally {
        conn.disconnect()
    }
}

private fun openAiChat(base: String, model: String, key: String, system: String, user: String): String {
    val url = if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
    val body = JSONObject()
        .put("model", model)
        .put("temperature", 0.3)
        .put("max_tokens", 1400)
        .put("messages", JSONArray()
            .put(JSONObject().put("role", "system").put("content", system))
            .put(JSONObject().put("role", "user").put("content", user)))
        val headers = if (key.isNotBlank()) mapOf("Authorization" to "Bearer $key") else emptyMap()
    val json = post(url, body, headers)
    
    val choices = json.optJSONArray("choices")
    val content = choices?.optJSONObject(0)?.optJSONObject("message")?.optString("content")
    if (content.isNullOrBlank()) throw IOException("provider returned an empty completion")
    return content
}

private fun anthropicChat(base: String, model: String, key: String, system: String, user: String): String {
    val url = if (base.endsWith("/messages")) base else "$base/messages"
    val body = JSONObject()
        .put("model", model)
        .put("max_tokens", 1400)
        .put("temperature", 0.3)
        .put("system", system)
        .put("messages", JSONArray()
            .put(JSONObject().put("role", "user").put("content", user)))
    val json = post(url, body, mapOf(
        "x-api-key" to key,
        "anthropic-version" to "2023-06-01"
    ))
    val parts = json.optJSONArray("content") ?: throw IOException("provider returned no content")
    val sb = StringBuilder()
    for (i in 0 until parts.length()) {
        val part = parts.optJSONObject(i) ?: continue
        if (part.optString("type") == "text") sb.append(part.optString("text"))
    }
    if (sb.isEmpty()) throw IOException("provider returned an empty completion")
    return sb.toString()
}

private fun geminiChat(base: String, model: String, key: String, system: String, user: String): String {
    // Gemini auth is a query param; never echo this URL in errors.
    val url = "$base/models/${model}:generateContent"
    val body = JSONObject()
        .put("system_instruction", JSONObject().put("parts", JSONArray()
            .put(JSONObject().put("text", system))))
        .put("contents", JSONArray()
            .put(JSONObject().put("role", "user").put("parts", JSONArray()
                .put(JSONObject().put("text", user)))))
        .put("generationConfig", JSONObject()
            .put("temperature", 0.3)
            .put("maxOutputTokens", 1400))
    val json = post(url, body, mapOf("x-goog-api-key" to key))
    val parts = json.optJSONArray("candidates")?.optJSONObject(0)
        ?.optJSONObject("content")?.optJSONArray("parts")
        ?: throw IOException("Gemini returned no candidates (safety block or bad model)")
    val sb = StringBuilder()
    for (i in 0 until parts.length()) sb.append(parts.optJSONObject(i)?.optString("text") ?: "")
    if (sb.isEmpty()) throw IOException("Gemini returned an empty completion")
    return sb.toString()
}

private fun post(url: String, body: JSONObject, headers: Map<String, String>): JSONObject {
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 15_000
        readTimeout = 60_000
        doOutput = true
        setRequestProperty("Content-Type", "application/json; charset=utf-8")
        setRequestProperty("Accept", "application/json")
        headers.forEach { (k, v) -> setRequestProperty(k, v) }
    }
    try {
        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        if (code !in 200..299) throw IOException("HTTP $code: ${providerError(text, code)}")
        return runCatching { JSONObject(text) }.getOrElse { throw IOException("provider reply was not JSON") }
    } catch (e: IOException) {
        throw e
    } catch (e: Exception) {
        throw IOException(e.message?.take(160) ?: "network error")
    } finally {
        conn.disconnect()
    }
}

/** Extract a readable provider error WITHOUT ever echoing keys or full URLs. */
private fun providerError(text: String, code: Int): String {
    val fromJson = runCatching {
        val j = JSONObject(text)
        j.optJSONObject("error")?.optString("message")?.ifBlank { null }
            ?: j.optString("message").ifBlank { null }
            ?: j.optJSONArray("error")?.optJSONObject(0)?.optString("message")?.ifBlank { null }
    }.getOrNull()
    val msg = fromJson ?: text.take(160).ifBlank {
        when (code) {
            401, 403 -> "invalid or missing API key"
            404 -> "wrong endpoint or model name"
            429 -> "rate limited — try again shortly"
            in 500..599 -> "provider server error"
            else -> "request failed"
        }
    }
    // Scrub anything that looks like a key or token, just in case.
    return msg.replace(Regex("""(?i)(key|token|bearer)[=: ]*\S+"""), "$1=<redacted>").take(200)
}
