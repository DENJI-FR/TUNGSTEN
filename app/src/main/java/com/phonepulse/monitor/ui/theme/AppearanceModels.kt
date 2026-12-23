package com.phonepulse.monitor.ui.theme

import android.content.Context
import androidx.compose.ui.graphics.Color

enum class AppDesignStyle(
    val title: String,
    val description: String
) {
    LIQUID_GLASS("Liquid Glass", "Translucent frosted surfaces with specular border highlights"),
    NOTHING_STYLE("Nothing Style", "Pure OLED black, high-contrast minimalist borders & technical grid"),
    MATERIAL_3("Material 3", "Classic elevated tonal surfaces & Material You support")
}

enum class AppAccentColor(
    val label: String,
    val primaryHex: Long,
    val secondaryHex: Long
) {
    CYAN("Cyan Pulse", 0xFF38BDF8, 0xFF2DD4BF),
    NOTHING_RED("Nothing Red", 0xFFD71921, 0xFFF87171),
    TUNGSTEN_SILVER("Tungsten Silver", 0xFFE2E8F0, 0xFF94A3B8),
    EMERALD("Emerald", 0xFF22C55E, 0xFF34D399),
    AMBER("Amber Gold", 0xFFF59E0B, 0xFFFBBF24),
    VIOLET("Iris", 0xFFA78BFA, 0xFF60A5FA);

    val primaryColor: Color get() = Color(primaryHex)
    val secondaryColor: Color get() = Color(secondaryHex)
}

enum class TileSizePreset(
    val label: String,
    val cardPaddingDp: Int,
    val metricFontSp: Int,
    val spacingDp: Int
) {
    COMPACT("Compact", 11, 18, 8),
    STANDARD("Standard", 16, 22, 12),
    LARGE("Large", 20, 26, 16)
}

enum class CornerStyle(
    val label: String,
    val radiusDp: Int
) {
    SHARP("Sharp", 10),
    BALANCED("Balanced", 22),
    PILL("Soft Pill", 30)
}

enum class MotionSpeed(val label: String) {
    FLUID("Fluid Springs"),
    SNAPPY("Snappy"),
    REDUCED("Reduced")
}

data class AppearanceConfig(
    val designStyle: AppDesignStyle = AppDesignStyle.LIQUID_GLASS,
    val accentColor: AppAccentColor = AppAccentColor.CYAN,
    val tileSize: TileSizePreset = TileSizePreset.STANDARD,
    val cornerStyle: CornerStyle = CornerStyle.BALANCED,
    val translucencyPercent: Int = 78,
    val motionSpeed: MotionSpeed = MotionSpeed.FLUID,
    val useDynamicColor: Boolean = false,
    val useMonospaceTitles: Boolean = false
)

class AppearanceRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): AppearanceConfig {
        val style = runCatching {
            AppDesignStyle.valueOf(prefs.getString(KEY_STYLE, AppDesignStyle.LIQUID_GLASS.name) ?: "")
        }.getOrDefault(AppDesignStyle.LIQUID_GLASS)

        val accent = runCatching {
            AppAccentColor.valueOf(prefs.getString(KEY_ACCENT, AppAccentColor.CYAN.name) ?: "")
        }.getOrDefault(AppAccentColor.CYAN)

        val tileSize = runCatching {
            TileSizePreset.valueOf(prefs.getString(KEY_TILE_SIZE, TileSizePreset.STANDARD.name) ?: "")
        }.getOrDefault(TileSizePreset.STANDARD)

        val corner = runCatching {
            CornerStyle.valueOf(prefs.getString(KEY_CORNER, CornerStyle.BALANCED.name) ?: "")
        }.getOrDefault(CornerStyle.BALANCED)

        val motion = runCatching {
            MotionSpeed.valueOf(prefs.getString(KEY_MOTION, MotionSpeed.FLUID.name) ?: "")
        }.getOrDefault(MotionSpeed.FLUID)

        return AppearanceConfig(
            designStyle = style,
            accentColor = accent,
            tileSize = tileSize,
            cornerStyle = corner,
            translucencyPercent = prefs.getInt(KEY_TRANSLUCENCY, 78).coerceIn(0, 100),
            motionSpeed = motion,
            useDynamicColor = prefs.getBoolean(KEY_DYNAMIC_COLOR, false),
            useMonospaceTitles = prefs.getBoolean(KEY_MONO_TITLES, false)
        )
    }

    fun save(config: AppearanceConfig) {
        prefs.edit()
            .putString(KEY_STYLE, config.designStyle.name)
            .putString(KEY_ACCENT, config.accentColor.name)
            .putString(KEY_TILE_SIZE, config.tileSize.name)
            .putString(KEY_CORNER, config.cornerStyle.name)
            .putInt(KEY_TRANSLUCENCY, config.translucencyPercent)
            .putString(KEY_MOTION, config.motionSpeed.name)
            .putBoolean(KEY_DYNAMIC_COLOR, config.useDynamicColor)
            .putBoolean(KEY_MONO_TITLES, config.useMonospaceTitles)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "tungsten_appearance"
        private const val KEY_STYLE = "design_style"
        private const val KEY_ACCENT = "accent_color"
        private const val KEY_TILE_SIZE = "tile_size"
        private const val KEY_CORNER = "corner_style"
        private const val KEY_TRANSLUCENCY = "translucency"
        private const val KEY_MOTION = "motion_speed"
        private const val KEY_DYNAMIC_COLOR = "dynamic_color"
        private const val KEY_MONO_TITLES = "mono_titles"
    }
}
