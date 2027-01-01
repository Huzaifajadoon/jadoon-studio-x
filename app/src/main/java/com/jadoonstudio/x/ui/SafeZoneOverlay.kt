package com.jadoonstudio.x.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke

/**
 * Toggleable Reels / TikTok / Shorts Safe-Zone Guide Overlay.
 * Prevents captions, titles, and hooks from getting hidden behind social app UI buttons.
 */
@Composable
fun SafeZoneOverlay(
    visible: Boolean,
    mode: String = "reels", // reels | title | center
    modifier: Modifier = Modifier
) {
    if (!visible) return
    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val line = XLavender.copy(alpha = 0.6f)
        val danger = XRed.copy(alpha = 0.16f)

        when (mode.lowercase()) {
            "center" -> {
                drawLine(line, Offset(w / 3f, 0f), Offset(w / 3f, h), strokeWidth = 1.5f, pathEffect = dash)
                drawLine(line, Offset(w * 2f / 3f, 0f), Offset(w * 2f / 3f, h), strokeWidth = 1.5f, pathEffect = dash)
                drawLine(line, Offset(0f, h / 3f), Offset(w, h / 3f), strokeWidth = 1.5f, pathEffect = dash)
                drawLine(line, Offset(0f, h * 2f / 3f), Offset(w, h * 2f / 3f), strokeWidth = 1.5f, pathEffect = dash)
            }
            "title" -> {
                val mx = w * 0.1f
                val my = h * 0.1f
                drawRoundRect(
                    color = line,
                    topLeft = Offset(mx, my),
                    size = Size(w - mx * 2, h - my * 2),
                    cornerRadius = CornerRadius(12f, 12f),
                    style = Stroke(width = 2f, pathEffect = dash)
                )
            }
            else -> {
                val topDanger = h * 0.12f
                val bottomDanger = h * 0.22f
                val rightDanger = w * 0.16f
                drawRect(danger, topLeft = Offset.Zero, size = Size(w, topDanger))
                drawRect(danger, topLeft = Offset(0f, h - bottomDanger), size = Size(w, bottomDanger))
                drawRect(danger, topLeft = Offset(w - rightDanger, topDanger), size = Size(rightDanger, h - topDanger - bottomDanger))
                drawRoundRect(
                    color = line,
                    topLeft = Offset(w * 0.05f, topDanger),
                    size = Size(w - w * 0.05f - rightDanger, h - topDanger - bottomDanger),
                    cornerRadius = CornerRadius(14f, 14f),
                    style = Stroke(width = 2f, pathEffect = dash)
                )
            }
        }
    }
}

