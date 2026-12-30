package com.jadoonstudio.x.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.OutputStream

/**
 * Saves exports where the user can actually find them:
 *  - Android 10+ : MediaStore (Gallery / Downloads), no permission needed.
 *  - Android 8–9 : app-specific external dir (no permission needed),
 *    reachable via any file manager under Android/data/com.jadoonstudio.x.
 */
object MediaSaver {

    data class Saved(val uri: Uri, val displayPath: String)

    private fun appDir(context: Context, kind: String): File =
        File(context.getExternalFilesDir(kind) ?: File(context.filesDir, kind), "JadoonStudioX")
            .apply { mkdirs() }

    private fun uniqueName(dir: File, name: String): String {
        if (!File(dir, name).exists()) return name
        val base = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.', "")
        var i = 2
        while (File(dir, "$base-$i.$ext").exists()) i++
        return "$base-$i.$ext"
    }

    private fun insertMediaStore(context: Context, collection: Uri, name: String, mime: String, relative: String, writer: (OutputStream) -> Unit): Uri? {
        if (Build.VERSION.SDK_INT < 29) return null
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relative)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(collection, values) ?: return null
        return try {
            resolver.openOutputStream(uri)?.use(writer) ?: throw IllegalStateException("cannot open output")
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }

    /** Copies the exported MP4 into Movies and (on 10+) into the Gallery. */
    fun saveVideo(context: Context, src: File, name: String): Saved {
        val dir = appDir(context, Environment.DIRECTORY_MOVIES)
        val fileName = uniqueName(dir, name)
        val dest = File(dir, fileName)
        src.copyTo(dest, overwrite = true)
        val media = insertMediaStore(
            context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, fileName, "video/mp4",
            "${Environment.DIRECTORY_MOVIES}/JadoonStudioX"
        ) { out -> dest.inputStream().use { it.copyTo(out) } }
        return Saved(media ?: Uri.fromFile(dest), media?.toString() ?: dest.absolutePath)
    }

    fun savePng(context: Context, bitmap: Bitmap, name: String): Saved {
        val dir = appDir(context, Environment.DIRECTORY_PICTURES)
        val fileName = uniqueName(dir, name)
        val dest = File(dir, fileName)
        dest.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val media = insertMediaStore(
            context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, fileName, "image/png",
            "${Environment.DIRECTORY_PICTURES}/JadoonStudioX"
        ) { out -> dest.inputStream().use { it.copyTo(out) } }
        return Saved(media ?: Uri.fromFile(dest), media?.toString() ?: dest.absolutePath)
    }

    fun saveText(context: Context, text: String, name: String, mime: String = "text/plain"): Saved {
        val dir = appDir(context, Environment.DIRECTORY_DOWNLOADS)
        val fileName = uniqueName(dir, name)
        val dest = File(dir, fileName)
        dest.writeText(text)
        val media = insertMediaStore(
            context, MediaStore.Downloads.EXTERNAL_CONTENT_URI, fileName, mime,
            "${Environment.DIRECTORY_DOWNLOADS}/JadoonStudioX"
        ) { out -> out.write(text.toByteArray(Charsets.UTF_8)) }
        return Saved(media ?: Uri.fromFile(dest), media?.toString() ?: dest.absolutePath)
    }
}
