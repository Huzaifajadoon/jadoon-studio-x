package com.jadoonstudio.x.media

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

/**
 * On-Device Auto-Captions & Voice Dictation Engine (Phase 8).
 * Uses Android's built-in SpeechRecognizer (zero API key required) to convert
 * spoken phrases directly into `captions.script` commands for the timeline.
 *
 * Honest limit: accuracy on noisy or mixed Urdu/English audio depends on the
 * device's installed speech pack — Phase 9 adds optional cloud adapters
 * (Deepgram / AssemblyAI / Whisper) when the user supplies an API key.
 */
object AutoCaptions {

    fun isAvailable(context: Context): Boolean =
        runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)

    /** Builds a clean `captions.script` command from spoken lines. */
    fun toScriptCommand(lines: List<String>): String? {
        val cleaned = lines
            .map { it.trim().replace("\"", "'").replace("\n", " ") }
            .filter { it.isNotBlank() }
        if (cleaned.isEmpty()) return null
        val joined = cleaned.joinToString("\\n")
        return "captions.script text=\"$joined\""
    }

    /** Formats caption lines into basic SRT blocks for external players/exports. */
    fun toSrt(lines: List<String>, perLineMs: Long = 2200L): String {
        val clean = lines.map { it.trim() }.filter { it.isNotBlank() }
        return clean.mapIndexed { i, text ->
            val start = i * perLineMs
            val end = start + perLineMs
            "${i + 1}\n${fmtSrt(start)} --> ${fmtSrt(end)}\n$text\n"
        }.joinToString("\n")
    }

    /** Formats caption lines into WebVTT subtitles for YouTube/web players. */
    fun toVtt(lines: List<String>, perLineMs: Long = 2200L): String {
        val clean = lines.map { it.trim() }.filter { it.isNotBlank() }
        val body = clean.mapIndexed { i, text ->
            val start = i * perLineMs
            val end = start + perLineMs
            "${fmtSrt(start).replace(',', '.')} --> ${fmtSrt(end).replace(',', '.')}\n$text"
        }.joinToString("\n\n")
        return "WEBVTT\n\n$body\n"
    }

    /** Splits caption lines into evenly timed word-level SRT cues for kinetic captions. */
    fun toWordLevelSrt(lines: List<String>, perLineMs: Long = 2200L): String {
        val cleanLines = lines.map { it.trim() }.filter { it.isNotBlank() }
        val blocks = mutableListOf<String>()
        var idx = 1
        cleanLines.forEachIndexed { lineIdx, line ->
            val words = line.split(Regex("\\s+")).filter { it.isNotBlank() }
            if (words.isEmpty()) return@forEachIndexed
            val lineStart = lineIdx * perLineMs
            val wordDur = (perLineMs / words.size).coerceAtLeast(180L)
            words.forEachIndexed { wi, word ->
                val ws = lineStart + wi * wordDur
                val we = if (wi == words.lastIndex) lineStart + perLineMs else ws + wordDur
                blocks.add("$idx\n${fmtSrt(ws)} --> ${fmtSrt(we)}\n$word\n")
                idx++
            }
        }
        return blocks.joinToString("\n")
    }

    /** Formats timeline markers (timeMs, label) as YouTube chapters starting at 00:00. */
    fun formatYouTubeChapters(markers: List<Pair<Long, String>>): String {
        val sorted = markers.filter { it.first >= 0L }.sortedBy { it.first }.toMutableList()
        if (sorted.isEmpty() || sorted.first().first > 0L) {
            sorted.add(0, 0L to "Intro")
        }
        return sorted.joinToString("\n") { (ms, label) ->
            val totalSec = ms / 1000L
            val h = totalSec / 3600L
            val m = (totalSec % 3600L) / 60L
            val s = totalSec % 60L
            val stamp = if (h > 0L) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
                        else String.format(Locale.US, "%02d:%02d", m, s)
            "$stamp ${label.trim().ifBlank { "Chapter" }}"
        }
    }

    private fun fmtSrt(ms: Long): String {
        val h = ms / 3_600_000L
        val m = (ms % 3_600_000L) / 60_000L
        val s = (ms % 60_000L) / 1_000L
        val milli = ms % 1_000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", h, m, s, milli)
    }

    /**
     * Starts a single-utterance dictation session on the main thread.
     * Caller should ensure RECORD_AUDIO permission is granted first.
     */
    fun listenOnce(
        context: Context,
        languageTag: String = Locale.getDefault().toLanguageTag(),
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ): SpeechRecognizer? {
        if (!isAvailable(context)) {
            onError("Speech recognition isn't available on this device.")
            return null
        }
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onError(error: Int) {
                val msg = when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Mic permission denied"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error — try offline speech pack"
                    SpeechRecognizer.ERROR_NO_MATCH -> "No speech detected"
                    SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
                    else -> "Speech error ($error)"
                }
                runCatching { recognizer.destroy() }
                onError(msg)
            }

            override fun onResults(results: Bundle?) {
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                runCatching { recognizer.destroy() }
                if (text.isNotBlank()) onResult(text) else onError("No speech detected")
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        recognizer.startListening(intent)
        return recognizer
    }
}

