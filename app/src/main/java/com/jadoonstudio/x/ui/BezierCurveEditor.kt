package com.jadoonstudio.x.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jadoonstudio.x.core.EASING_PRESETS
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Interactive drag-handle Cubic Bezier Curve Graph Editor.
 * Lets users visually drag P1 and P2 handles with instant feedback,
 * or pick any of the 10 preset easing curves from EASING_PRESETS in one tap.
 */
@Composable
fun BezierCurveEditor(
    curve: List<Float>,
    onCurveChange: (List<Float>) -> Unit,
    modifier: Modifier = Modifier
) {
    val safe = if (curve.size == 4) curve else listOf(0.42f, 0f, 0.58f, 1f)
    var x1 by remember(safe) { mutableStateOf(safe[0].coerceIn(0f, 1f)) }
    var y1 by remember(safe) { mutableStateOf(safe[1].coerceIn(-0.4f, 1.6f)) }
    var x2 by remember(safe) { mutableStateOf(safe[2].coerceIn(0f, 1f)) }
    var y2 by remember(safe) { mutableStateOf(safe[3].coerceIn(-0.4f, 1.6f)) }
    var draggingHandle by remember { mutableStateOf(0) } // 0 = none, 1 = P1, 2 = P2

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(XSurface2)
            .border(1.dp, XLine, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("EASING CURVE", color = XMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
            Text(
                text = String.format("%.2f, %.2f, %.2f, %.2f", x1, y1, x2, y2),
                color = XLavender,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(170.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(XBg)
                .border(1.dp, XLine, RoundedCornerShape(10.dp))
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { pos ->
                            val pad = 22f
                            val w = (size.width - pad * 2).coerceAtLeast(1f)
                            val h = (size.height - pad * 2).coerceAtLeast(1f)
                            val p1 = Offset(pad + x1 * w, pad + (1f - y1) * h)
                            val p2 = Offset(pad + x2 * w, pad + (1f - y2) * h)
                            val d1 = hypot(pos.x - p1.x, pos.y - p1.y)
                            val d2 = hypot(pos.x - p2.x, pos.y - p2.y)
                            draggingHandle = if (d1 <= d2) 1 else 2
                        },
                        onDragEnd = {
                            draggingHandle = 0
                            onCurveChange(listOf(x1, y1, x2, y2))
                        },
                        onDragCancel = { draggingHandle = 0 },
                        onDrag = { change, _ ->
                            change.consume()
                            val pad = 22f
                            val w = (size.width - pad * 2).coerceAtLeast(1f)
                            val h = (size.height - pad * 2).coerceAtLeast(1f)
                            val nx = ((change.position.x - pad) / w).coerceIn(0f, 1f)
                            val ny = (1f - (change.position.y - pad) / h).coerceIn(-0.4f, 1.6f)
                            if (draggingHandle == 1) {
                                x1 = nx; y1 = ny
                            } else if (draggingHandle == 2) {
                                x2 = nx; y2 = ny
                            }
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxWidth().height(170.dp)) {
                val pad = 22f
                val w = size.width - pad * 2
                val h = size.height - pad * 2

                for (i in 0..4) {
                    val fx = pad + w * i / 4f
                    val fy = pad + h * i / 4f
                    drawLine(XLine, Offset(fx, pad), Offset(fx, pad + h), strokeWidth = 1f)
                    drawLine(XLine, Offset(pad, fy), Offset(pad + w, fy), strokeWidth = 1f)
                }

                val start = Offset(pad, pad + h)
                val end = Offset(pad + w, pad)
                val p1 = Offset(pad + x1 * w, pad + (1f - y1) * h)
                val p2 = Offset(pad + x2 * w, pad + (1f - y2) * h)

                drawLine(XLavender.copy(alpha = 0.55f), start, p1, strokeWidth = 2f)
                drawLine(XLavender.copy(alpha = 0.55f), end, p2, strokeWidth = 2f)

                val path = Path().apply {
                    moveTo(start.x, start.y)
                    cubicTo(p1.x, p1.y, p2.x, p2.y, end.x, end.y)
                }
                drawPath(path, color = XPurple, style = Stroke(width = 5f, cap = StrokeCap.Round))

                drawCircle(color = Color.White, radius = 6f, center = start)
                drawCircle(color = Color.White, radius = 6f, center = end)

                drawCircle(color = XPurple.copy(alpha = 0.3f), radius = 18f, center = p1)
                drawCircle(color = XPurple, radius = 10f, center = p1)
                drawCircle(color = Color.White, radius = 4f, center = p1)

                drawCircle(color = XPurple.copy(alpha = 0.3f), radius = 18f, center = p2)
                drawCircle(color = XPurple, radius = 10f, center = p2)
                drawCircle(color = Color.White, radius = 4f, center = p2)
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(EASING_PRESETS, key = { it.id }) { preset ->
                val vals = preset.curve
                val active = abs(x1 - vals[0]) < 0.02f &&
                    abs(y1 - vals[1]) < 0.02f &&
                    abs(x2 - vals[2]) < 0.02f &&
                    abs(y2 - vals[3]) < 0.02f
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (active) XPurple else XSurface)
                        .border(1.dp, if (active) XLavender else XLine, RoundedCornerShape(999.dp))
                        .clickable {
                            x1 = vals[0]; y1 = vals[1]; x2 = vals[2]; y2 = vals[3]
                            onCurveChange(vals)
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = preset.label,
                        color = if (active) Color.White else XText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

