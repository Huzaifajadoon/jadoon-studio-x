package com.jadoonstudio.x.agents

import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Dedicated BYOK REST adapters for specialist non-OpenAI-compatible video,
 * audio, voice, transcription, and cloud-render APIs (Phase 9).
 *
 * Uses only standard `HttpURLConnection` (zero new Gradle dependencies).
 * Every error message is passed through `SecretRedactor.redact(...)` so user
 * API keys can never leak into UI snackbars or copied command logs.
 */
data class SpecialistRequest(
    val url: String,
    val method: String = "POST",
    val headers: Map<String, String>,
    val jsonBody: String? = null
)

sealed class SpecialistResult {
    data class Json(val body: String) : SpecialistResult()
    data class AudioFile(val file: File) : SpecialistResult()
    data class Error(val message: String) : SpecialistResult()
}

object SpecialistAdapters {

    private fun esc(raw: String): String =
        raw.replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")

        /** Runway image-to-video task submission (supports baseUrl/model overrides). */
    fun buildRunwayRequest(
        apiKey: String,
        prompt: String,
        imageUrl: String,
        durationSec: Int = 5,
        baseUrl: String = "https://api.dev.runwayml.com/v1",
        model: String = "gen4_turbo"
    ): SpecialistRequest {
        val base = baseUrl.trim().trimEnd('/').ifBlank { "https://api.dev.runwayml.com/v1" }
        val mdl = model.trim().ifBlank { "gen4_turbo" }
        return SpecialistRequest(
            url = "$base/image_to_video",
            headers = mapOf(
                "Authorization" to "Bearer ${apiKey.trim()}",
                "X-Runway-Version" to "2024-11-06",
                "Content-Type" to "application/json"
            ),
            jsonBody = """{"model":"${esc(mdl)}","promptImage":"${esc(imageUrl)}","promptText":"${esc(prompt)}","duration":${durationSec.coerceIn(5, 10)},"ratio":"720:1280"}"""
        )
    }

    /** Kling AI text-to-video task submission (supports baseUrl/model overrides). */
    fun buildKlingRequest(
        apiKey: String,
        prompt: String,
        durationSec: Int = 5,
        aspectRatio: String = "9:16",
        baseUrl: String = "https://api.klingai.com/v1",
        model: String = "kling-v2"
    ): SpecialistRequest {
        val base = baseUrl.trim().trimEnd('/').ifBlank { "https://api.klingai.com/v1" }
        val mdl = model.trim().ifBlank { "kling-v2" }
        return SpecialistRequest(
            url = "$base/videos/text2video",
            headers = mapOf(
                "Authorization" to "Bearer ${apiKey.trim()}",
                "Content-Type" to "application/json"
            ),
            jsonBody = """{"model_name":"${esc(mdl)}","prompt":"${esc(prompt)}","duration":"${durationSec.coerceIn(5, 10)}","aspect_ratio":"${esc(aspectRatio)}"}"""
        )
    }

    /** ElevenLabs text-to-speech synthesis (returns raw MP3 audio bytes). */
    fun buildElevenLabsRequest(
        apiKey: String,
        voiceId: String,
        text: String,
        modelId: String = "eleven_multilingual_v2",
        baseUrl: String = "https://api.elevenlabs.io/v1"
    ): SpecialistRequest {
        val safeVoice = voiceId.trim().ifBlank { "21m00Tcm4TlvDq8ikWAM" }
        val base = baseUrl.trim().trimEnd('/').ifBlank { "https://api.elevenlabs.io/v1" }
        val mdl = modelId.trim().ifBlank { "eleven_multilingual_v2" }
        return SpecialistRequest(
            url = "$base/text-to-speech/$safeVoice",
            headers = mapOf(
                "xi-api-key" to apiKey.trim(),
                "Accept" to "audio/mpeg",
                "Content-Type" to "application/json"
            ),
            jsonBody = """{"text":"${esc(text)}","model_id":"${esc(mdl)}"}"""
        )
    }

    /** Deepgram transcription from a remote audio URL (supports baseUrl/model overrides). */
    fun buildDeepgramUrlRequest(
        apiKey: String,
        audioUrl: String,
        language: String = "",
        baseUrl: String = "https://api.deepgram.com/v1",
        model: String = "nova-3"
    ): SpecialistRequest {
        val base = baseUrl.trim().trimEnd('/').ifBlank { "https://api.deepgram.com/v1" }
        val mdl = model.trim().ifBlank { "nova-3" }
        val langParam = if (language.isNotBlank()) "&language=${language.trim()}" else "&detect_language=true"
        return SpecialistRequest(
            url = "$base/listen?model=$mdl&smart_format=true$langParam",
            headers = mapOf(
                "Authorization" to "Token ${apiKey.trim()}",
                "Content-Type" to "application/json"
            ),
            jsonBody = """{"url":"${esc(audioUrl)}"}"""
        )
    }

    /** AssemblyAI transcript job submission from a remote audio URL. */
    fun buildAssemblyAiRequest(
        apiKey: String,
        audioUrl: String,
        baseUrl: String = "https://api.assemblyai.com/v2"
    ): SpecialistRequest {
        val base = baseUrl.trim().trimEnd('/').ifBlank { "https://api.assemblyai.com/v2" }
        return SpecialistRequest(
            url = "$base/transcript",
            headers = mapOf(
                "Authorization" to apiKey.trim(),
                "Content-Type" to "application/json"
            ),
            jsonBody = """{"audio_url":"${esc(audioUrl)}","speaker_labels":true}"""
        )
    }

    /** Shotstack cloud render job submission. */
    fun buildShotstackRequest(
        apiKey: String,
        timelineJson: String,
        outputFormat: String = "mp4",
        baseUrl: String = "https://api.shotstack.io/edit/v1"
    ): SpecialistRequest {
        val base = baseUrl.trim().trimEnd('/').ifBlank { "https://api.shotstack.io/edit/v1" }
        return SpecialistRequest(
            url = "$base/render",
            headers = mapOf(
                "x-api-key" to apiKey.trim(),
                "Content-Type" to "application/json"
            ),
            jsonBody = """{"timeline":$timelineJson,"output":{"format":"${esc(outputFormat)}","resolution":"hd"}}"""
        )
    }

    /** Executes a JSON specialist request off the main thread. */
    fun executeJson(req: SpecialistRequest, timeoutMs: Int = 25_000): SpecialistResult {
        return try {
            val conn = (URL(req.url).openConnection() as HttpURLConnection).apply {
                requestMethod = req.method
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                req.headers.forEach { (k, v) -> setRequestProperty(k, v) }
                if (req.jsonBody != null) {
                    doOutput = true
                    outputStream.use { it.write(req.jsonBody.toByteArray(Charsets.UTF_8)) }
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            conn.disconnect()
            if (code in 200..299) SpecialistResult.Json(body)
            else SpecialistResult.Error("HTTP $code: ${SecretRedactor.redact(body).take(240)}")
        } catch (e: Exception) {
            SpecialistResult.Error(SecretRedactor.redact(e.message ?: "Request failed").take(240))
        }
    }

    /** Executes an audio-returning specialist request (e.g. ElevenLabs) and saves to [outFile]. */
    fun executeAudio(req: SpecialistRequest, outFile: File, timeoutMs: Int = 30_000): SpecialistResult {
        return try {
            outFile.parentFile?.mkdirs()
            val conn = (URL(req.url).openConnection() as HttpURLConnection).apply {
                requestMethod = req.method
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                req.headers.forEach { (k, v) -> setRequestProperty(k, v) }
                if (req.jsonBody != null) {
                    doOutput = true
                    outputStream.use { it.write(req.jsonBody.toByteArray(Charsets.UTF_8)) }
                }
            }
            val code = conn.responseCode
            if (code in 200..299) {
                conn.inputStream.use { input ->
                    outFile.outputStream().use { output -> input.copyTo(output) }
                }
                conn.disconnect()
                SpecialistResult.AudioFile(outFile)
            } else {
                val err = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                conn.disconnect()
                SpecialistResult.Error("HTTP $code: ${SecretRedactor.redact(err).take(240)}")
            }
        } catch (e: Exception) {
            SpecialistResult.Error(SecretRedactor.redact(e.message ?: "Audio request failed").take(240))
        }
    }
        /** TwelveLabs video moment search request (supports baseUrl override). */
    fun buildTwelveLabsSearchRequest(
        apiKey: String,
        indexId: String,
        queryText: String,
        baseUrl: String = "https://api.twelvelabs.io/v1.3"
    ): SpecialistRequest {
        val base = baseUrl.trim().trimEnd('/').ifBlank { "https://api.twelvelabs.io/v1.3" }
        return SpecialistRequest(
            url = "$base/search",
            headers = mapOf(
                "x-api-key" to apiKey.trim(),
                "Content-Type" to "application/json"
            ),
            jsonBody = "{\"index_id\":\"${esc(indexId)}\",\"query_text\":\"${esc(queryText)}\",\"search_options\":[\"visual\",\"audio\"]}"
        )
    }
}
