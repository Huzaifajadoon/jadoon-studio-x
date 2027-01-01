package com.jadoonstudio.x.ui

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * Live 3-Channel RGB + Luma Histogram Scope (Phase 8).
 * Samples pixels off the main thread (`Dispatchers.Default`) into 64 bins so
 * scrolling and color grading stay smooth on budget Android phones.
 */
data class HistogramData(
    val r: FloatArray,
    val g: FloatArray,
    val b: FloatArray,
    val luma: FloatArray,
    val hasRealFrame: Boolean
)

private const val BINS = 64

private fun computeHistogram(bitmap: Bitmap?): HistogramData {
    val r = FloatArray(BINS)
    val g = FloatArray(BINS)
    val b = FloatArray(BINS)
    val luma = FloatArray(BINS)

    if (bitmap == null || bitmap.isRecycled) {
        // Gentle neutral reference curve when no frame is loaded yet
        for (i in 0 until BINS) {
            val x = (i - BINS * 0.48f) / 14f
            val base = kotlin.math.exp((-x * x * 0.5).toDouble()).toFloat()
            r[i] = base * 0.65f
            g[i] = base * 0.58f
            b[i] = base * 0.78f
            luma[i] = base * 0.85f
        }
        return HistogramData(r, g, b, luma, hasRealFrame = false)
    }

    val w = bitmap.width.coerceAtLeast(1)
    val h = bitmap.height.coerceAtLeast(1)
    val stepX = max(1, w / 48)
    val stepY = max(1, h / 48)

    var y = 0
    while (y < h) {
        var x = 0
        while (x < w) {
            val px = bitmap.getPixel(x, y)
            val rv = AndroidColor.red(px)
            val gv = AndroidColor.green(px)
            val bv = AndroidColor.blue(px)
            val lv = (0.299f * rv + 0.587f * gv + 0.114f * bv).toInt().coerceIn(0, 255)
            r[(rv * BINS) / 256] += 1f
            g[(gv * BINS) / 256] += 1f
            b[(bv * BINS) / 256] += 1f
            luma[(lv * BINS) / 256] += 1f
            x += stepX
        }
        y += stepY
    }

    val peak = max(
        max(r.maxOrNull() ?: 1f, g.maxOrNull() ?: 1f),
        max(b.maxOrNull() ?: 1f, luma.maxOrNull() ?: 1f)
    ).coerceAtLeast(1f)

    for (i in 0 until BINS) {
        r[i] /= peak
        g[i] /= peak
        b[i] /= peak
        luma[i] /= peak
    }
    return HistogramData(r, g, b, luma, hasRealFrame = true)
}

@Composable
fun RgbHistogramScope(
    sourceFrame: Bitmap?,
    modifier: Modifier = Modifier
) {
    val frameToken = remember(sourceFrame) { sourceFrame?.hashCode() ?: 0 }
    var data by remember(frameToken) { mutableStateOf<HistogramData?>(null) }

    LaunchedEffect(frameToken) {
        data = withContext(Dispatchers.Default) { computeHistogram(sourceFrame) }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(XBg)
            .border(1.dp, XLine, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "RGB HISTOGRAM SCOPE",
                color = XMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp
            )
            Text(
                if (data?.hasRealFrame == true) "LIVE" else "PREVIEW",
                color = if (data?.hasRealFrame == true) XGreen else XLavender,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold
            )
        }

        val hist = data
        Canvas(modifier = Modifier.fillMaxWidth().height(72.dp)) {
            val w = size.width
            val h = size.height
            // Subtle vertical exposure grid (Shadows / Mids / Highlights)
            for (i in 1..3) {
                val gx = w * i / 4f
                drawLine(XLine.copy(alpha = 0.45f), Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
            }
            if (hist == null) return@Canvas

            fun drawChannel(values: FloatArray, color: Color, stroke: Float) {
                val path = Path()
                val step = w / (BINS - 1).coerceAtLeast(1)
                for (i in values.indices) {
                    val x = i * step
                    val y = h - (values[i].coerceIn(0f, 1f) * (h - 4f)) - 2f
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color = color, style = Stroke(width = stroke))
            }

            drawChannel(hist.luma, XText.copy(alpha = 0.4f), 1.5f)
            drawChannel(hist.r, XRed.copy(alpha = 0.8f), 2f)
            drawChannel(hist.g, XGreen.copy(alpha = 0.8f), 2f)
            drawChannel(hist.b, Color(0xCC38BDF8), 2f)
        }
    }
}

