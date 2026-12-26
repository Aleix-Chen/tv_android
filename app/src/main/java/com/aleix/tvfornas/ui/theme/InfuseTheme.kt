package com.aleix.tvfornas.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object InfuseColors {
    val BackgroundObsidian = Color(0xFF090B10)
    val SurfaceDark = Color(0xFF131722)
    val SurfaceElevated = Color(0xFF1B2130)
    val SurfaceGlass = Color(0xCC161B26)
    val BorderSubtle = Color(0x22FFFFFF)
    val AmberPrimary = Color(0xFFF5A623)
    val AmberGlow = Color(0xFFFFC45D)
    val DolbyGold = Color(0xFFFFD166)
    val AtmosCyan = Color(0xFF4CC9F0)
    val SuccessGreen = Color(0xFF38D399)
    val ErrorCoral = Color(0xFFFF6B6B)
    val TextPrimary = Color(0xFFF5F7FA)
    val TextSecondary = Color(0xFFA3ADC2)
    val TextMuted = Color(0xFF697386)
}

private val InfuseDarkColorScheme = darkColorScheme(
    primary = InfuseColors.AmberPrimary,
    onPrimary = Color(0xFF111318),
    secondary = InfuseColors.AtmosCyan,
    background = InfuseColors.BackgroundObsidian,
    surface = InfuseColors.SurfaceDark,
    surfaceVariant = InfuseColors.SurfaceElevated,
    onBackground = InfuseColors.TextPrimary,
    onSurface = InfuseColors.TextPrimary,
    onSurfaceVariant = InfuseColors.TextSecondary,
    error = InfuseColors.ErrorCoral
)

@Composable
fun InfuseTvTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = InfuseDarkColorScheme,
        content = content
    )
}
