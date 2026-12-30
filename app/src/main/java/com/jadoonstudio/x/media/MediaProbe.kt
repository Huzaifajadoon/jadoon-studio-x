package com.jadoonstudio.x.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.webkit.MimeTypeMap
import com.jadoonstudio.x.core.ClipKind
import java.io.File

/** Reads duration / kind / size from real media files. Never throws. */
object MediaProbe {

    fun uri(s: String): Uri =
        if (s.contains("://")) Uri.parse(s) else Uri.fromFile(File(s))

    fun kind(context: Context, uri: String): ClipKind {
        val u = runCatching { uri(uri) }.getOrNull() ?: return ClipKind.VIDEO
        val mime = runCatching { context.contentResolver.getType(u) }.getOrNull()
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(
                u.lastPathSegment?.substringAfterLast('.', "")?.lowercase() ?: ""
            )
        return when {
            mime == null -> ClipKind.VIDEO
            mime.startsWith("audio") -> ClipKind.AUDIO
            mime.startsWith("image") -> ClipKind.IMAGE
            else -> ClipKind.VIDEO
        }
    }

    /** 0 when unknown (images, unreadable streams). */
    fun durationMs(context: Context, uri: String): Long {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri(uri))
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
            0L
        } finally {
            runCatching { r.release() }
        }
    }

    /** Display size (rotation applied), or null for audio/unreadable. */
    fun videoSize(context: Context, uri: String): Pair<Int, Int>? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri(uri))
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: return null
            val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: return null
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) h to w else w to h
        } catch (e: Exception) {
            null
        } finally {
            runCatching { r.release() }
        }
    }

    fun hasAudio(context: Context, uri: String): Boolean {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri(uri))
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
        } catch (e: Exception) {
            false
        } finally {
            runCatching { r.release() }
        }
    }
}
