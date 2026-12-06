package com.astar.reina.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.astar.reina.domain.model.ThemeId

/** Colores propios del diseño "Brisa" (Inspiracion/Home.png). */
@Immutable
data class ReinaColors(
    val swatch: Color,
    val accent: Color,
    val onAccent: Color,
    val background: Color,
    val ink: Color = Color(0xFF1D1D24),
    val muted: Color = Color(0xFF5F5F6B),
    val card: Color = Color(0xFFF0F0F4),
    val panel: Color = Color.White,
    val newTab: Color = Color(0xFFF7E3A1),
    val warning: Color = Color(0xFFB3261E),
    /** Fondos pastel de las teselas de favoritos, en el orden del diseño. */
    val tiles: List<Color> = listOf(
        Color(0xFFDCEBF9), Color(0xFFF7E8B5), Color(0xFFD5F0E3), Color(0xFFE6E0F7), Color(0xFFF9DCD0),
    ),
)

fun reinaColorsFor(theme: ThemeId): ReinaColors = when (theme) {
    ThemeId.CIELO -> ReinaColors(Color(0xFFD6E9FB), Color(0xFFD4E8FB), Color(0xFF1F5A8A), Color(0xFFF6F7FA))
    ThemeId.MENTA -> ReinaColors(Color(0xFFD5F0E3), Color(0xFFD3F0E1), Color(0xFF1E6B47), Color(0xFFF5F8F6))
    ThemeId.LAVANDA -> ReinaColors(Color(0xFFE6E0F7), Color(0xFFE4DDF7), Color(0xFF4F3F8F), Color(0xFFF7F6FA))
    ThemeId.DURAZNO -> ReinaColors(Color(0xFFF9DCD0), Color(0xFFF8DACC), Color(0xFF8A4128), Color(0xFFFAF7F5))
}

val LocalReinaColors = staticCompositionLocalOf { reinaColorsFor(ThemeId.CIELO) }

@Composable
fun ReinaTheme(theme: ThemeId = ThemeId.CIELO, content: @Composable () -> Unit) {
    val colors = reinaColorsFor(theme)
    val scheme = lightColorScheme(
        primary = colors.onAccent,
        onPrimary = Color.White,
        primaryContainer = colors.accent,
        onPrimaryContainer = colors.onAccent,
        secondaryContainer = colors.accent,
        onSecondaryContainer = colors.onAccent,
        background = colors.background,
        onBackground = colors.ink,
        surface = colors.panel,
        onSurface = colors.ink,
        surfaceVariant = colors.card,
        onSurfaceVariant = colors.muted,
        surfaceContainer = colors.panel,
        surfaceContainerHigh = colors.panel,
        error = colors.warning,
    )
    CompositionLocalProvider(LocalReinaColors provides colors) {
        MaterialTheme(colorScheme = scheme, typography = Typography, content = content)
    }
}
