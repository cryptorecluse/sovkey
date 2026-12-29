package dev.sovkey.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object VaultColors {
    val Cobalt = Color(0xFF4F8CFF)
    val Emerald = Color(0xFF22C55E)
    val EmeraldBright = Color(0xFF4ADE80)
    val Amber = Color(0xFFF59E0B)
    val Violet = Color(0xFFA855F7)
    val VioletSoft = Color(0xFFD8B4FE)
    val Danger = Color(0xFFEF4444)
}

private val DarkPalette = darkColorScheme(
    primary = Color(0xFF4F8CFF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF1A2947),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFF22C55E),
    onSecondary = Color(0xFF052E16),
    secondaryContainer = Color(0xFF142921),
    onSecondaryContainer = Color(0xFF86EFAC),
    background = Color(0xFF0B0E14),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF131823),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1B2231),
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainerLowest = Color(0xFF0B0E14),
    surfaceContainerLow = Color(0xFF10151F),
    surfaceContainer = Color(0xFF131823),
    surfaceContainerHigh = Color(0xFF1A2130),
    surfaceContainerHighest = Color(0xFF222B3D),
    outline = Color(0xFF252E40),
    outlineVariant = Color(0xFF1D2535),
    error = Color(0xFFEF4444),
    onError = Color.White
)

private val LightPalette = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = Color(0xFF15803D),
    onSecondary = Color.White,
    background = Color(0xFFF4F6FA),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE8EEF7),
    onSurfaceVariant = Color(0xFF52627A),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFF1F5FB),
    outline = Color(0xFFD6E0EE),
    outlineVariant = Color(0xFFE5ECF5),
    error = Color(0xFFDC2626),
    onError = Color.White
)

@Composable
fun VaultKeyTheme(themePref: String = "auto", content: @Composable () -> Unit) {
    val dark = when (themePref) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (dark) DarkPalette else LightPalette,
        content = content
    )
}
