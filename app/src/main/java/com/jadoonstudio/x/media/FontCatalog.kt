package com.jadoonstudio.x.media

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * On-demand downloadable font catalog using Google Fonts GitHub raw `.ttf` files.
 * Downloads once into `context.filesDir/fonts/` and returns a `file:/...` URI
 * that plugs straight into StageView and OverlayBitmaps custom font loaders.
 *
 * Must be called on Dispatchers.IO.
 */
object FontCatalog {

    data class FontEntry(
        val id: String,
        val displayName: String,
        val category: String,
        val url: String
    )

    val entries: List<FontEntry> = listOf(
        FontEntry("montserrat", "Montserrat", "Sans", "https://github.com/google/fonts/raw/main/ofl/montserrat/Montserrat%5Bwght%5D.ttf"),
        FontEntry("poppins", "Poppins Bold", "Sans", "https://github.com/google/fonts/raw/main/ofl/poppins/Poppins-Bold.ttf"),
        FontEntry("inter", "Inter", "Sans", "https://github.com/google/fonts/raw/main/ofl/inter/Inter%5Bopsz%2Cwght%5D.ttf"),
        FontEntry("bebas-neue", "Bebas Neue", "Display", "https://github.com/google/fonts/raw/main/ofl/bebasneue/BebasNeue-Regular.ttf"),
        FontEntry("oswald", "Oswald", "Condensed", "https://github.com/google/fonts/raw/main/ofl/oswald/Oswald%5Bwght%5D.ttf"),
        FontEntry("anton", "Anton", "Display", "https://github.com/google/fonts/raw/main/ofl/anton/Anton-Regular.ttf"),
        FontEntry("playfair", "Playfair Display", "Serif", "https://github.com/google/fonts/raw/main/ofl/playfairdisplay/PlayfairDisplay%5Bwght%5D.ttf"),
        FontEntry("jetbrains-mono", "JetBrains Mono", "Mono", "https://github.com/google/fonts/raw/main/ofl/jetbrainsmono/JetBrainsMono%5Bwght%5D.ttf"),
        FontEntry("pacifico", "Pacifico", "Script", "https://github.com/google/fonts/raw/main/ofl/pacifico/Pacifico-Regular.ttf"),
        FontEntry("caveat", "Caveat", "Script", "https://github.com/google/fonts/raw/main/ofl/caveat/Caveat%5Bwght%5D.ttf")
    )

    private fun fontFile(context: Context, id: String): File {
        val dir = File(context.filesDir, "fonts").apply { mkdirs() }
        val safe = id.replace(Regex("[^a-zA-Z0-9_-]"), "")
        return File(dir, "$safe.ttf")
    }

    /** Returns `file:<path>` if the font is already cached locally, or null. */
    fun cachedFontRef(context: Context, id: String): String? {
        val f = fontFile(context, id)
        return if (f.exists() && f.length() > 1024L) "file:${f.absolutePath}" else null
    }

    /** Downloads [id] if missing and returns its `file:<path>` URI for Clip.fontFamily. */
    fun ensureDownloaded(context: Context, id: String): String? {
        cachedFontRef(context, id)?.let { return it }
        val entry = entries.firstOrNull { it.id == id } ?: return null
        val target = fontFile(context, id)
        val tmp = File(target.parentFile, "${target.name}.tmp")
        return runCatching {
            val conn = (URL(entry.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 12_000
                instanceFollowRedirects = true
            }
            try {
                if (conn.responseCode in 200..299) {
                    conn.inputStream.use { input ->
                        tmp.outputStream().use { out -> input.copyTo(out) }
                    }
                    if (tmp.length() > 1024L) {
                        if (target.exists()) target.delete()
                        tmp.renameTo(target)
                        "file:${target.absolutePath}"
                    } else {
                        tmp.delete()
                        null
                    }
                } else null
            } finally {
                conn.disconnect()
            }
        }.getOrElse {
            tmp.delete()
            null
        }
    }
}
