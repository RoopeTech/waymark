package com.waymark.meshcore.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.waymark.meshcore.model.WaymarkThemeMode

data class WaymarkPalette(
    val bg: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val border: Color,
    val accent: Color,
    val secondary: Color,
    val warning: Color,
    val danger: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val isLight: Boolean = false
)

val LocalWaymarkPalette = staticCompositionLocalOf { paletteFor(WaymarkThemeMode.DARK) }

fun paletteFor(mode: WaymarkThemeMode): WaymarkPalette = when (mode) {
    WaymarkThemeMode.DARK -> WaymarkPalette(
        bg = Color(0xFF0A0E14),
        surface = Color(0xFF131922),
        surfaceElevated = Color(0xFF1B2432),
        border = Color(0xFF263244),
        accent = Color(0xFF2EE6A6),
        secondary = Color(0xFF4DA6FF),
        warning = Color(0xFFFFB020),
        danger = Color(0xFFFF5A5F),
        textPrimary = Color(0xFFF1F5F9),
        textSecondary = Color(0xFF94A3B8)
    )
    WaymarkThemeMode.NEON -> WaymarkPalette(
        bg = Color(0xFF070710),
        surface = Color(0xFF111124),
        surfaceElevated = Color(0xFF1A1A36),
        border = Color(0xFF2D2D5A),
        accent = Color(0xFF00F5D4),
        secondary = Color(0xFFFF2A85),
        warning = Color(0xFFFEE440),
        danger = Color(0xFFFF4D6D),
        textPrimary = Color(0xFFF8FAFC),
        textSecondary = Color(0xFFA5B4FC)
    )
    WaymarkThemeMode.SUNLIGHT -> WaymarkPalette(
        bg = Color(0xFFFFFFFF),
        surface = Color(0xFFF4F6F8),
        surfaceElevated = Color(0xFFE2E8F0),
        border = Color(0xFF94A3B8),
        accent = Color(0xFF007A5E),
        secondary = Color(0xFF0055CC),
        warning = Color(0xFFB45309),
        danger = Color(0xFFB91C1C),
        textPrimary = Color(0xFF000000),
        textSecondary = Color(0xFF334155),
        isLight = true
    )
    WaymarkThemeMode.NIGHT -> WaymarkPalette(
        bg = Color(0xFF05070B),
        surface = Color(0xFF0D1117),
        surfaceElevated = Color(0xFF161B22),
        border = Color(0xFF21262D),
        accent = Color(0xFFF59E0B),
        secondary = Color(0xFF60A5FA),
        warning = Color(0xFFFBBF24),
        danger = Color(0xFFF87171),
        textPrimary = Color(0xFFE2E8F0),
        textSecondary = Color(0xFF64748B)
    )
    WaymarkThemeMode.CARTOON -> WaymarkPalette(
        bg = Color(0xFF17142B),
        surface = Color(0xFF221D42),
        surfaceElevated = Color(0xFF2E2759),
        border = Color(0xFF4C438A),
        accent = Color(0xFFFFD166),
        secondary = Color(0xFF06D6A0),
        warning = Color(0xFFFF9F1C),
        danger = Color(0xFFEF476F),
        textPrimary = Color(0xFFFFF8E7),
        textSecondary = Color(0xFFC4B5FD)
    )
    WaymarkThemeMode.RED_RADAR -> WaymarkPalette(
        bg = Color(0xFF080202),
        surface = Color(0xFF140606),
        surfaceElevated = Color(0xFF210A0A),
        border = Color(0xFF3B1212),
        accent = Color(0xFFFF3B30),
        secondary = Color(0xFFFF6B5B),
        warning = Color(0xFFFF9F0A),
        danger = Color(0xFFFF2D55),
        textPrimary = Color(0xFFFFD6D4),
        textSecondary = Color(0xFFB86B68)
    )
    WaymarkThemeMode.GREEN_RADAR -> WaymarkPalette(
        bg = Color(0xFF030B05),
        surface = Color(0xFF09170D),
        surfaceElevated = Color(0xFF102617),
        border = Color(0xFF1C4228),
        accent = Color(0xFF39FF14),
        secondary = Color(0xFF00C853),
        warning = Color(0xFFB2FF59),
        danger = Color(0xFFFF5252),
        textPrimary = Color(0xFFD7FFD9),
        textSecondary = Color(0xFF6BBF73)
    )
    WaymarkThemeMode.OCEAN -> WaymarkPalette(
        bg = Color(0xFF05101A),
        surface = Color(0xFF0B1D2E),
        surfaceElevated = Color(0xFF122C44),
        border = Color(0xFF1D4163),
        accent = Color(0xFF38BDF8),
        secondary = Color(0xFF2DD4BF),
        warning = Color(0xFFFBBF24),
        danger = Color(0xFFFB7185),
        textPrimary = Color(0xFFF0F9FF),
        textSecondary = Color(0xFF7DD3FC)
    )
    WaymarkThemeMode.LIGHT -> WaymarkPalette(
        bg = Color(0xFFF3F6FA),
        surface = Color(0xFFFFFFFF),
        surfaceElevated = Color(0xFFE9EFF6),
        border = Color(0xFFD0DBE8),
        accent = Color(0xFF0D9488),
        secondary = Color(0xFF2563EB),
        warning = Color(0xFFD97706),
        danger = Color(0xFFDC2626),
        textPrimary = Color(0xFF0F172A),
        textSecondary = Color(0xFF475569),
        isLight = true
    )
}

@Composable
fun WaymarkTheme(
    mode: WaymarkThemeMode,
    content: @Composable () -> Unit
) {
    val palette = paletteFor(mode)
    val colorScheme = if (palette.isLight) {
        lightColorScheme(
            primary = palette.accent,
            secondary = palette.secondary,
            background = palette.bg,
            surface = palette.surface,
            surfaceVariant = palette.surfaceElevated,
            error = palette.danger,
            onPrimary = Color.White,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            onSurfaceVariant = palette.textSecondary
        )
    } else {
        darkColorScheme(
            primary = palette.accent,
            secondary = palette.secondary,
            background = palette.bg,
            surface = palette.surface,
            surfaceVariant = palette.surfaceElevated,
            error = palette.danger,
            onPrimary = Color.Black,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            onSurfaceVariant = palette.textSecondary
        )
    }

    CompositionLocalProvider(LocalWaymarkPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}
