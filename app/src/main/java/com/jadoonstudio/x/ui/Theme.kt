package com.jadoonstudio.x.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Locked HZF / Jadoon Agency Deep Purple Glass theme — 100% consistent with
 * the hzf-tv web editor (styles.css) while staying lightweight for mobile.
 */
val XBg = Color(0xFF07030D)          // --bg0
val XSurface = Color(0xFF0E071A)     // --bg1
val XSurface2 = Color(0xFF160C28)    // --bg2
val XGlass = Color(0xA6201236)       // rgba(32,18,54,.65)
val XGlassStrong = Color(0xDF160C26) // rgba(22,12,38,.87)
val XLine = Color(0x33C49CFF)        // --stroke rgba(196,156,255,.20)
val XLineStrong = Color(0x6BC49CFF)  // --stroke2 rgba(196,156,255,.42)

val XPurple = Color(0xFF9B5CFF)      // --acc primary purple
val XLavender = Color(0xFFD6BCFF)    // --acc2 soft lavender highlight
val XViolet = Color(0xFF5B21B6)      // --acc3 deep violet
val XCyan = XLavender                // accent alias for consistent components
val XOrange = Color(0xFFFBBF24)      // --warn amber (SFX / highlights)
val XText = Color(0xFFF8F5FF)        // --txt
val XMuted = Color(0x9EEBE1FF)       // --mut
val XRed = Color(0xFFF87171)         // --err
val XGreen = Color(0xFF34D399)       // --ok (audio / verified)
val XBlue = Color(0xFF60A5FA)        // image clips
val XScopeBlue = Color(0xCC38BDF8)   // RGB histogram B channel

private val XScheme = darkColorScheme(
    primary = XPurple,
    onPrimary = Color(0xFFF8F5FF),
    secondary = XLavender,
    onSecondary = Color(0xFF0E071A),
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
    extraSmall = RoundedCornerShape(7.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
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

