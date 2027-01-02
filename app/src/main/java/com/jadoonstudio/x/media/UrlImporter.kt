package com.jadoonstudio.x.media

import android.content.Context
import android.net.Uri
import android.os.StatFs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Direct HTTP/HTTPS progressive media downloader (zero new dependencies).
 * Supports direct video/audio file URLs (.mp4, .webm, .mov, .m4v, .mp3, .m4a, .wav, .aac).
 * Platform watch pages (YouTube, TikTok, Instagram, etc.) are explicitly rejected.
 */
object UrlImporter {
    sealed class State {
        data object Idle : State()
        data class Running(val progress: Float, val bytesRead: Long, val totalBytes: Long) : State()
        data class Done(val uri: String, val displayName: String) : State()
        data class Error(val message: String) : State()
        data object Cancelled : State()
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state
    private val cancelFlag = AtomicBoolean(false)

    const val MAX_DOWNLOAD_BYTES = 500L * 1024L * 1024L
    const val MIN_FREE_STORAGE_BYTES = 50L * 1024L * 1024L
    private val allowedExt = setOf("mp4", "webm", "mov", "m4v", "mp3", "m4a", "wav", "aac", "ogg")
    private val blockedHosts = listOf(
        "youtube.com", "youtu.be", "tiktok.com", "instagram.com",
        "facebook.com", "fb.watch", "twitter.com", "x.com", "vimeo.com"
    )

    fun cancel() {
        cancelFlag.set(true)
    }

    fun reset() {
        if (_state.value !is State.Running) _state.value = State.Idle
    }

    fun download(context: Context, rawUrl: String): Result<Pair<String, String>> {
        val cleanUrl = rawUrl.trim()
        val parsed = runCatching { URL(cleanUrl) }.getOrNull()
            ?: return fail("Invalid URL")
        val scheme = parsed.protocol.lowercase()
        if (scheme != "http" && scheme != "https") {
            return fail("Only direct http:// or https:// media links are supported")
        }
        val host = parsed.host.lowercase()
        if (blockedHosts.any { host == it || host.endsWith(".$it") }) {
            return fail("Direct media links only (.mp4, .webm, .mov, .mp3, .m4a) — platform pages are not supported")
        }

        cancelFlag.set(false)
        _state.value = State.Running(0f, 0L, -1L)

        var conn: HttpURLConnection? = null
        var outFile: File? = null
        return try {
            conn = (parsed.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "JadoonStudioX/1.0")
            }
            conn.connect()
            val code = conn.responseCode
            if (code !in 200..299) {
                return fail("Server returned HTTP $code")
            }

            val contentType = conn.contentType?.lowercase().orEmpty()
            val pathPart = parsed.path.substringAfterLast('/').substringBefore('?')
            val rawExt = pathPart.substringAfterLast('.', "").lowercase()
            val ext = when {
                rawExt in allowedExt -> rawExt
                contentType.contains("video/webm") -> "webm"
                contentType.contains("video/quicktime") -> "mov"
                contentType.contains("video/") -> "mp4"
                contentType.contains("audio/mpeg") -> "mp3"
                contentType.contains("audio/mp4") || contentType.contains("audio/aac") -> "m4a"
                contentType.contains("audio/wav") || contentType.contains("audio/x-wav") -> "wav"
                contentType.contains("audio/ogg") -> "ogg"
                else -> return fail("Link is not a supported direct video/audio file (type: ${contentType.ifBlank { "unknown" }})")
            }

            val safeBase = pathPart.substringBeforeLast('.')
                .replace(Regex("[^A-Za-z0-9_-]"), "_")
                .trim('_')
                .ifBlank { "url_clip" }
                .take(40)
            val dir = File(context.filesDir, "imports").apply { mkdirs() }
            val file = File(dir, "${safeBase}_${System.currentTimeMillis()}.$ext")
            outFile = file

            val total = conn.contentLengthLong
            if (total > MAX_DOWNLOAD_BYTES) return fail("File exceeds maximum allowed download size (500 MB)")
            val freeBytes = runCatching { StatFs(dir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
            if (freeBytes < MIN_FREE_STORAGE_BYTES || (total > 0L && freeBytes - total < MIN_FREE_STORAGE_BYTES)) return fail("Not enough free storage space")
            var readTotal = 0L
            val buf = ByteArray(16 * 1024)
            conn.inputStream.use { input ->
                file.outputStream().buffered().use { output ->
                    while (true) {
                        if (cancelFlag.get()) {
                            file.delete()
                            _state.value = State.Cancelled
                            return Result.failure(IllegalStateException("Download cancelled"))
                        }
                        val n = input.read(buf)
                        if (n <= 0) break
                        readTotal += n
                        if (readTotal > MAX_DOWNLOAD_BYTES) { file.delete(); return fail("Download exceeded 500 MB limit") }
                        output.write(buf, 0, n)
                        val prog = if (total > 0L) (readTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                        _state.value = State.Running(prog, readTotal, total)
                    }
                }
            }
            if (readTotal == 0L) {
                file.delete()
                return fail("Downloaded file was empty")
            }
            val uriStr = Uri.fromFile(file).toString()
            _state.value = State.Done(uriStr, "$safeBase.$ext")
            Result.success(uriStr to "$safeBase.$ext")
        } catch (e: Exception) {
            outFile?.delete()
            fail(e.message ?: "Download failed")
        } finally {
            conn?.disconnect()
        }
    }

    private fun fail(msg: String): Result<Pair<String, String>> {
        _state.value = State.Error(msg)
        return Result.failure(IllegalArgumentException(msg))
    }
}
