package com.frkqr.obdai.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object CockpitPalette {
    val DeepCarbonBg = Color(0xFF0B0F17)
    val ElevatedPanel = Color(0xFF131A26)
    val CardSurface = Color(0xFF172030)
    val SubtleBorder = Color(0xFF26334D)
    val ElectricCyan = Color(0xFF00E5FF)
    val SafeEmerald = Color(0xFF00E676)
    val CautionAmber = Color(0xFFFFB300)
    val HighLoadOrange = Color(0xFFFF6D00)
    val CriticalStopRed = Color(0xFFFF1744)
    val TextPrimary = Color(0xFFF3F6FA)
    val TextSecondary = Color(0xFF9AA8BC)
}

private val ObdAiDarkColorScheme = darkColorScheme(
    primary = CockpitPalette.ElectricCyan,
    onPrimary = Color(0xFF00252B),
    secondary = CockpitPalette.SafeEmerald,
    onSecondary = Color(0xFF002912),
    tertiary = CockpitPalette.CautionAmber,
    background = CockpitPalette.DeepCarbonBg,
    onBackground = CockpitPalette.TextPrimary,
    surface = CockpitPalette.ElevatedPanel,
    onSurface = CockpitPalette.TextPrimary,
    surfaceVariant = CockpitPalette.CardSurface,
    onSurfaceVariant = CockpitPalette.TextSecondary,
    error = CockpitPalette.CriticalStopRed,
    onError = Color.White,
    outline = CockpitPalette.SubtleBorder
)

private val ObdAiTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp
    )
)

@Composable
fun ObdAiCockpitTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ObdAiDarkColorScheme,
        typography = ObdAiTypography,
        content = content
    )
}
