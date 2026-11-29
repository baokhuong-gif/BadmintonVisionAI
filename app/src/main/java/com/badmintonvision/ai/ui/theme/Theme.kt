package com.badmintonvision.ai.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Minimalist Pro Camera Monochrome + Subtle Slate Palette
val StadiumDark = Color(0xFF0E1116)
val CardGlass = Color(0xAD12161C)      // Clean 68% translucent dark scrim
val CardSolid = Color(0xFF171C24)      // Subtle neutral slate card
val HairlineBorder = Color(0x26FFFFFF) // 15% white hairline
val TextMuted = Color(0x99FFFFFF)      // 60% white for metric labels

// Restrained functional accents (kept for compatibility & subtle highlights)
val CourtEmerald = Color(0xFFE2E8F0)      // Clean crisp off-white primary
val CourtSurfaceGreen = Color(0xFF1E3A2F) // Muted desaturated court green
val CyberCyan = Color(0xFFCBD5E1)         // Soft silver-slate
val SmashFlame = Color(0xFFEF4444)        // Standard camera record red
val ShuttleGold = Color(0xFFF8FAFC)       // Crisp white highlight

private val MinimalDarkScheme = darkColorScheme(
    primary = Color.White,
    secondary = Color(0xFF94A3B8),
    tertiary = Color(0xFFCBD5E1),
    background = StadiumDark,
    surface = CardSolid,
    onPrimary = Color(0xFF0F172A),
    onSecondary = Color(0xFF0F172A),
    onBackground = Color.White,
    onSurface = Color.White
)

@Composable
fun BadmintonVisionTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MinimalDarkScheme,
        content = content
    )
}
