package com.jadoonstudio.x.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Locked visual direction.
val XBg = Color(0xFF0B0E14)
val XSurface = Color(0xFF11151F)
val XSurface2 = Color(0xFF171C28)
val XLine = Color(0xFF232A3A)
val XCyan = Color(0xFF22D3EE)
val XOrange = Color(0xFFF59E0B)
val XText = Color(0xFFE6EAF2)
val XMuted = Color(0xFF8B93A7)
val XRed = Color(0xFFF87171)
val XGreen = Color(0xFF34D399)

private val XScheme = darkColorScheme(
    primary = XCyan,
    onPrimary = Color(0xFF06222A),
    secondary = XOrange,
    onSecondary = Color(0xFF2A1A02),
    tertiary = XGreen,
    background = XBg,
    onBackground = XText,
    surface = XSurface,
    onSurface = XText,
    surfaceVariant = XSurface2,
    onSurfaceVariant = XMuted,
    outline = XLine,
    error = XRed,
    onError = Color(0xFF2A0606)
)

private val XShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun JadoonXTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = XScheme,
        typography = Typography(),
        shapes = XShapes,
        content = content
    )
}
