package com.jadoonstudio.x.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jadoonstudio.x.StudioViewModel

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier = modifier.padding(horizontal = 4.dp, vertical = 6.dp),
        color = XMuted,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.1.sp
    )
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(XGlass)
            .border(1.dp, XLine, RoundedCornerShape(18.dp))
            .padding(14.dp),
        content = content
    )
}

@Composable
fun XChip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) Brush.linearGradient(listOf(XPurple.copy(alpha = 0.65f), XViolet.copy(alpha = 0.85f)))
                else Brush.linearGradient(listOf(XSurface2, XSurface2))
            )
            .border(1.dp, if (selected) XLavender.copy(alpha = 0.85f) else XLine, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) XText else XMuted,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
fun PillButton(
    label: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    primary: Boolean = false,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val bg = when {
        primary -> Brush.linearGradient(listOf(Color.White, Color(0xFFEDE9FE)))
        accent -> Brush.linearGradient(listOf(XPurple.copy(alpha = 0.45f), XViolet.copy(alpha = 0.65f)))
        else -> Brush.linearGradient(listOf(Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.06f)))
    }
    val border = when {
        primary -> Color.White
        accent -> XLavender.copy(alpha = 0.48f)
        danger -> XRed.copy(alpha = 0.35f)
        else -> XLine
    }
    val fg = when {
        primary -> XSurface
        danger -> XRed
        else -> XText
    }
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun IconAction(
    icon: ImageVector,
    description: String,
    modifier: Modifier = Modifier,
    tint: Color = XText,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(22.dp))
    }
}

/**
 * Universal Purple-Glass Gear Slider matching hzf-tv's `.gsl` control:
 * fine-step -/+ buttons, crisp white knob, lavender readout, and single-undo batching.
 */
@Composable
fun CommandSlider(
    vm: StudioViewModel,
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    display: (Float) -> String = { "%.2f".format(it) },
    command: (Float) -> String
) {
    var dragging by remember { mutableStateOf(false) }
    var live by remember(value) { mutableStateOf(value) }
    val step = ((range.endInclusive - range.start) / 40f).coerceAtLeast(0.01f)

    fun commit(next: Float) {
        val clamped = next.coerceIn(range.start, range.endInclusive)
        live = clamped
        vm.execute(command(clamped))
    }

    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = XMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            Text(display(live), color = XLavender, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                Modifier.size(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(XSurface2)
                    .border(1.dp, XLine, RoundedCornerShape(8.dp))
                    .clickable { commit(live - step) },
                contentAlignment = Alignment.Center
            ) {
                Text("−", color = XText, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            }
            Slider(
                value = live,
                onValueChange = { v ->
                    if (!dragging) { vm.engine.beginBatch(); dragging = true }
                    live = v
                    vm.execute(command(v))
                },
                onValueChangeFinished = {
                    if (dragging) { vm.engine.endBatch(); dragging = false }
                },
                valueRange = range,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = XPurple,
                    inactiveTrackColor = XLine
                )
            )
            Box(
                Modifier.size(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(XSurface2)
                    .border(1.dp, XLine, RoundedCornerShape(8.dp))
                    .clickable { commit(live + step) },
                contentAlignment = Alignment.Center
            ) {
                Text("+", color = XText, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
fun EmptyHint(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.padding(14.dp),
        color = XMuted,
        fontSize = 12.sp,
        lineHeight = 18.sp
    )
}

