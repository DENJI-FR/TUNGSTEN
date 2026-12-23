package com.phonepulse.monitor.ui.theme

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object PulseColors {
    val CyanPrimary = Color(0xFF38BDF8)
    val CyanDeep = Color(0xFF0284C7)
    val TealAccent = Color(0xFF2DD4BF)
    val EmeraldOk = Color(0xFF22C55E)
    val AmberWarn = Color(0xFFF59E0B)
    val CoralCrit = Color(0xFFEF4444)

    // Deep OLED obsidian palette with soft elevated surfaces
    val DarkBg = Color(0xFF07090D)
    val DarkSurface = Color(0xFF11141B)
    val DarkSurfaceVariant = Color(0xFF181C25)
    val DarkOutline = Color(0xFF242A36)
    val DarkText = Color(0xFFF3F6FA)
    val DarkSubtle = Color(0xFF94A3B8)

    val LightBg = Color(0xFFF4F7FB)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceVariant = Color(0xFFE9EFF6)
    val LightOutline = Color(0xFFD5E0EC)
    val LightText = Color(0xFF0F172A)
    val LightSubtle = Color(0xFF475569)

    val PulseSpectrum = listOf(
        Color(0xFF38BDF8),
        Color(0xFF2DD4BF),
        Color(0xFFFBBF24),
        Color(0xFF60A5FA),
        Color(0xFF38BDF8)
    )
}

object FluidMotion {
    fun <T> bouncySpring() = spring<T>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    fun <T> smoothSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    fun <T> gentleSpring() = spring<T>(
        dampingRatio = 0.82f,
        stiffness = Spring.StiffnessLow
    )
}

private val DarkColors = darkColorScheme(
    primary = PulseColors.CyanPrimary,
    onPrimary = Color(0xFF042233),
    primaryContainer = Color(0xFF0E2C3E),
    onPrimaryContainer = Color(0xFFBAE6FD),
    secondary = PulseColors.TealAccent,
    onSecondary = Color(0xFF042F2E),
    background = PulseColors.DarkBg,
    onBackground = PulseColors.DarkText,
    surface = PulseColors.DarkSurface,
    onSurface = PulseColors.DarkText,
    surfaceVariant = PulseColors.DarkSurfaceVariant,
    onSurfaceVariant = PulseColors.DarkSubtle,
    outline = PulseColors.DarkOutline,
    error = PulseColors.CoralCrit
)

private val LightColors = lightColorScheme(
    primary = PulseColors.CyanDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = Color(0xFF0D9488),
    onSecondary = Color.White,
    background = PulseColors.LightBg,
    onBackground = PulseColors.LightText,
    surface = PulseColors.LightSurface,
    onSurface = PulseColors.LightText,
    surfaceVariant = PulseColors.LightSurfaceVariant,
    onSurfaceVariant = PulseColors.LightSubtle,
    outline = PulseColors.LightOutline,
    error = PulseColors.CoralCrit
)

val TabularNumberStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontFeatureSettings = "tnum"
)

private val PulseTypography = Typography(
    titleLarge = TextStyle(
        fontSize = 22.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.4).sp
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.1).sp
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.3.sp
    )
)

@Composable
fun PhonePulseTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val ctx = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = PulseTypography,
        content = content
    )
}
