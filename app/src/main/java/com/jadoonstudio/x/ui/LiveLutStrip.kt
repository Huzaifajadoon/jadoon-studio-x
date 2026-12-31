package com.jadoonstudio.x.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jadoonstudio.x.core.Lut
import com.jadoonstudio.x.core.Luts
import com.jadoonstudio.x.media.LutBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Live Visual LUT Thumbnail Strip:
 * Renders the ACTUAL current video frame through LutBitmap.renderLutPreview()
 * asynchronously with an LRU cache so scrolling stays smooth on budget phones.
 */
object LutPreviewCache {
    private val cache = LruCache<String, Bitmap>(64)

    fun get(key: String): Bitmap? = cache.get(key)
    fun put(key: String, bmp: Bitmap) { cache.put(key, bmp) }

    fun fallbackFrame(width: Int = 128, height: Int = 96): Bitmap {
        val key = "__fallback_${width}x$height"
        cache.get(key)?.let { return it }
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(
            0f, 0f, width.toFloat(), height.toFloat(),
            intArrayOf(0xFF1E1B4B.toInt(), 0xFF9B5CFF.toInt(), 0xFFF59E0B.toInt(), 0xFF0EA5E9.toInt()),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
        p.shader = null
        p.color = 0x55FFFFFF
        canvas.drawCircle(width * 0.68f, height * 0.34f, height * 0.16f, p)
        p.color = 0x8807030D.toInt()
        canvas.drawRect(0f, height * 0.68f, width.toFloat(), height.toFloat(), p)
        cache.put(key, bmp)
        return bmp
    }
}

@Composable
fun LiveLutStrip(
    sourceFrame: Bitmap?,
    selectedLut: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val baseFrame = remember(sourceFrame) { sourceFrame ?: LutPreviewCache.fallbackFrame() }
    val frameToken = remember(sourceFrame) { sourceFrame?.hashCode() ?: 0 }
    val lutItems: List<Lut> = remember { Luts.all }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "LIVE LUT PREVIEWS",
            color = XMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.1.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(lutItems, key = { it.id }) { item ->
                val isSelected = selectedLut.equals(item.id, ignoreCase = true) ||
                    (selectedLut.isBlank() && item.id == "none")
                LutThumbnailCard(
                    lutId = item.id,
                    label = item.label,
                    baseFrame = baseFrame,
                    frameToken = frameToken,
                    selected = isSelected,
                    onClick = { onSelect(item.id) }
                )
            }
        }
    }
}

@Composable
private fun LutThumbnailCard(
    lutId: String,
    label: String,
    baseFrame: Bitmap,
    frameToken: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    val cacheKey = "$frameToken|$lutId"
    var thumb by remember(cacheKey) { mutableStateOf(LutPreviewCache.get(cacheKey)) }

    LaunchedEffect(cacheKey) {
        if (thumb == null) {
            val rendered = withContext(Dispatchers.Default) {
                runCatching {
                    if (lutId == "none") baseFrame
                    else LutBitmap.renderLutPreview(baseFrame, lutId, thumbSize = 108)
                }.getOrDefault(baseFrame)
            }
            LutPreviewCache.put(cacheKey, rendered)
            thumb = rendered
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(68.dp)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .width(68.dp)
                .height(52.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(XSurface2)
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) XPurple else XLine,
                    shape = RoundedCornerShape(10.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            val bmp = thumb
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Text(
            text = label,
            color = if (selected) XLavender else XMuted,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

