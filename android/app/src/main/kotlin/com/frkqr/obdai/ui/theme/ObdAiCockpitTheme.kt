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
    val DeepCarbonBg = Color(0xFF040812)
    val DeepNavyAmbient = Color(0xFF0A1428)
    val ElevatedPanel = Color(0xE0111D33)
    val CardSurface = Color(0xCC0E192B)
    val GaugeTileSurface = Color(0xD9111A28)
    val GlassFillSubtle = Color(0x14FFFFFF)
    val SubtleBorder = Color(0x28FFFFFF)
    val GlassBorderBright = Color(0x45FFFFFF)
    val ElectricCyan = Color(0xFF00E5FF)
    val ElectricBlue = Color(0xFF2979FF)
    val SafeEmerald = Color(0xFF00E676)
    val CautionAmber = Color(0xFFFFB300)
    val HighLoadOrange = Color(0xFFFF6D00)
    val CriticalStopRed = Color(0xFFFF2E55)
    val TextPrimary = Color(0xFFF5F8FF)
    val TextSecondary = Color(0xFF98A9C4)
    val TextMuted = Color(0xFF647590)
}

private val ObdAiDarkColorScheme = darkColorScheme(
    primary = CockpitPalette.ElectricCyan,
    onPrimary = Color(0xFF00222B),
    secondary = CockpitPalette.SafeEmerald,
    onSecondary = Color(0xFF002914),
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
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 28.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        letterSpacing = 0.2.sp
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
