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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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

    val DarkBg = Color(0xFF07090D)
    val DarkSurface = Color(0xFF11141B)
    val DarkSurfaceVariant = Color(0xFF181C25)
    val DarkOutline = Color(0xFF242A36)
    val DarkText = Color(0xFFF3F6FA)
    val DarkSubtle = Color(0xFF94A3B8)

    val NothingBg = Color(0xFF000000)
    val NothingSurface = Color(0xFF0B0B0D)
    val NothingSurfaceVariant = Color(0xFF141418)
    val NothingOutline = Color(0xFF232329)

    val LightBg = Color(0xFFF4F7FB)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceVariant = Color(0xFFE9EFF6)
    val LightOutline = Color(0xFFD5E0EC)
    val LightText = Color(0xFF0F172A)
    val LightSubtle = Color(0xFF475569)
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

val LocalAppearance = staticCompositionLocalOf { AppearanceConfig() }

val TabularNumberStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontFeatureSettings = "tnum"
)

@Composable
fun PhonePulseTheme(
    appearance: AppearanceConfig = AppearanceConfig(),
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val accent = remember(appearance.accentColor, appearance.customAccentArgb) {
        appearance.resolvedPrimaryColor()
    }
    val secondary = remember(appearance.accentColor, appearance.customAccentArgb) {
        appearance.resolvedSecondaryColor()
    }
    val onAccent = remember(accent) {
        if (accent.luminance() > 0.56f) Color(0xFF090D12) else Color.White
    }
    val isNothing = appearance.designStyle == AppDesignStyle.NOTHING_STYLE
    val isLight = !darkTheme && appearance.designStyle == AppDesignStyle.MATERIAL_3

    val colorScheme = when {
        appearance.useDynamicColor &&
            appearance.designStyle == AppDesignStyle.MATERIAL_3 &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val ctx = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        }
        isLight -> lightColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = accent.copy(alpha = 0.16f),
            onPrimaryContainer = Color(0xFF0F172A),
            secondary = secondary,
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
        isNothing -> darkColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = accent,
            onPrimaryContainer = onAccent,
            secondary = secondary,
            onSecondary = Color.White,
            background = PulseColors.NothingBg,
            onBackground = Color(0xFFFAFAFC),
            surface = PulseColors.NothingSurface,
            onSurface = Color(0xFFFAFAFC),
            surfaceVariant = PulseColors.NothingSurfaceVariant,
            onSurfaceVariant = Color(0xFF8E8E93),
            outline = PulseColors.NothingOutline,
            error = PulseColors.CoralCrit
        )
        else -> darkColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = accent.copy(alpha = 0.22f),
            onPrimaryContainer = Color.White,
            secondary = secondary,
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
    }

    val titleFont = if (isNothing || appearance.useMonospaceTitles) {
        FontFamily.Monospace
    } else {
        FontFamily.Default
    }

    val typography = Typography(
        titleLarge = TextStyle(
            fontFamily = titleFont,
            fontSize = 21.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = if (isNothing) 0.8.sp else (-0.3).sp
        ),
        titleMedium = TextStyle(
            fontFamily = titleFont,
            fontSize = if (isNothing) 12.sp else appearance.tileSize.cardPaddingDp.coerceIn(15, 18).sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = if (isNothing) 1.3.sp else (-0.1).sp
        ),
        bodyMedium = TextStyle(
            fontSize = 14.sp,
            lineHeight = 20.sp
        ),
        labelMedium = TextStyle(
            fontFamily = titleFont,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = if (isNothing) 0.8.sp else 0.25.sp
        ),
        labelSmall = TextStyle(
            fontFamily = if (isNothing) FontFamily.Monospace else FontFamily.Default,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = if (isNothing) 0.5.sp else 0.2.sp
        )
    )

    CompositionLocalProvider(LocalAppearance provides appearance) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content
        )
    }
}
