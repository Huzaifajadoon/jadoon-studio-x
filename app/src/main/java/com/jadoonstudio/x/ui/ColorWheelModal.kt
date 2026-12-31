package com.jadoonstudio.x.ui

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Custom HSV Color Wheel Modal matching the Deep Purple Glass theme.
 * Supports visual color picking, brightness slider, exact #RRGGBB hex editing,
 * and quick Jadoon Studio X brand swatches.
 */
@Composable
fun ColorWheelModal(
    title: String,
    initialHex: String,
    onDismiss: () -> Unit,
    onApply: (String) -> Unit
) {
    val startHsv = remember(initialHex) {
        val hsv = FloatArray(3)
        val parsed = runCatching { AndroidColor.parseColor(initialHex.ifBlank { "#9B5CFF" }) }
            .getOrDefault(AndroidColor.parseColor("#9B5CFF"))
        AndroidColor.colorToHSV(parsed, hsv)
        hsv
    }

    var hue by remember { mutableStateOf(startHsv[0]) }
    var sat by remember { mutableStateOf(startHsv[1]) }
    var value by remember { mutableStateOf(startHsv[2]) }
    var hexInput by remember {
        mutableStateOf(
            String.format("#%06X", 0xFFFFFF and AndroidColor.HSVToColor(startHsv))
        )
    }

    fun syncHex() {
        val rgb = AndroidColor.HSVToColor(floatArrayOf(hue, sat, value))
        hexInput = String.format("#%06X", 0xFFFFFF and rgb)
    }

    val previewColor = Color(AndroidColor.HSVToColor(floatArrayOf(hue, sat, value)))
    val quickSwatches = remember {
        listOf("#FFFFFF", "#000000", "#9B5CFF", "#D6BCFF", "#5B21B6", "#34D399", "#FBBF24", "#F87171", "#38BDF8", "#00FF00")
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(XGlassStrong)
                .border(1.dp, XLineStrong, RoundedCornerShape(22.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(title, color = XText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)

            // Hue + Saturation Wheel
            Canvas(
                modifier = Modifier
                    .size(196.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { pos ->
                            val r = min(size.width, size.height) / 2f
                            val dx = pos.x - size.width / 2f
                            val dy = pos.y - size.height / 2f
                            val dist = hypot(dx, dy).coerceAtMost(r)
                            var deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                            if (deg < 0f) deg += 360f
                            hue = deg
                            sat = (dist / r).coerceIn(0f, 1f)
                            syncHex()
                        }
                    }
            ) {
                val radius = size.minDimension / 2f
                val cx = size.width / 2f
                val cy = size.height / 2f
                val hueColors = (0..360 step 30).map { Color.hsv(it.toFloat(), 1f, 1f) }
                drawCircle(
                    brush = Brush.sweepGradient(hueColors, Offset(cx, cy)),
                    radius = radius,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White, Color.Transparent),
                        center = Offset(cx, cy),
                        radius = radius
                    ),
                    radius = radius,
                    center = Offset(cx, cy)
                )
                // Active reticle
                val rad = Math.toRadians(hue.toDouble())
                val hx = cx + cos(rad).toFloat() * sat * radius
                val hy = cy + sin(rad).toFloat() * sat * radius
                drawCircle(Color.Black, radius = 11f, center = Offset(hx, hy))
                drawCircle(Color.White, radius = 8f, center = Offset(hx, hy))
            }

            // Brightness slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Bright", color = XMuted, fontSize = 11.sp, modifier = Modifier.width(44.dp))
                Slider(
                    value = value,
                    onValueChange = { value = it; syncHex() },
                    valueRange = 0.05f..1f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = XPurple,
                        inactiveTrackColor = XLine
                    )
                )
            }

            // Quick Swatches
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                quickSwatches.forEach { hex ->
                    val c = Color(runCatching { AndroidColor.parseColor(hex) }.getOrDefault(AndroidColor.WHITE))
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(c)
                            .border(1.dp, XLineStrong, CircleShape)
                            .clickable {
                                val hsv = FloatArray(3)
                                AndroidColor.colorToHSV(AndroidColor.parseColor(hex), hsv)
                                hue = hsv[0]; sat = hsv[1]; value = hsv[2]
                                hexInput = hex
                            }
                    )
                }
            }

            // Preview + Hex input
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(previewColor)
                        .border(1.dp, XLineStrong, RoundedCornerShape(12.dp))
                )
                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { raw ->
                        hexInput = raw
                        val clean = if (raw.startsWith("#")) raw else "#$raw"
                        if (clean.length == 7) {
                            runCatching {
                                val parsed = AndroidColor.parseColor(clean)
                                val hsv = FloatArray(3)
                                AndroidColor.colorToHSV(parsed, hsv)
                                hue = hsv[0]; sat = hsv[1]; value = hsv[2]
                            }
                        }
                    },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = FontFamily.Monospace,
                        color = XText,
                        fontSize = 13.sp
                    ),
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .border(1.dp, XLine, RoundedCornerShape(999.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                ) {
                    Text("Cancel", color = XMuted, fontSize = 13.sp)
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(XPurple)
                        .clickable { onApply(hexInput.uppercase()) }
                        .padding(horizontal = 18.dp, vertical = 9.dp)
                ) {
                    Text("Apply", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

