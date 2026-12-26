package com.astar.reina.ui.theme

import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.astar.reina.domain.model.DarkMode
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
    /** Texto sobre un botón del color [onAccent]. */
    val onPrimary: Color = Color.White,
    val isDark: Boolean = false,
)

/** Versión oscura: mismos papeles, con el pastel en el texto y su tono apagado en los fondos. */
private fun darkColors(swatch: Color, accent: Color, onAccent: Color, background: Color) = ReinaColors(
    swatch = swatch,
    accent = accent,
    onAccent = onAccent,
    background = background,
    ink = Color(0xFFECECF1),
    muted = Color(0xFFA9A9B5),
    card = Color(0xFF2A2A31),
    panel = Color(0xFF1E1E24),
    newTab = Color(0xFF5E4C14),
    warning = Color(0xFFF2B8B5),
    tiles = listOf(
        Color(0xFF1F3A52), Color(0xFF4A3F14), Color(0xFF1D4030), Color(0xFF362E57), Color(0xFF54301F),
    ),
    onPrimary = background,
    isDark = true,
)

fun reinaColorsFor(theme: ThemeId, dark: Boolean = false): ReinaColors = if (dark) when (theme) {
    ThemeId.CIELO -> darkColors(Color(0xFFD6E9FB), Color(0xFF1F3A52), Color(0xFFA9D3F5), Color(0xFF101418))
    ThemeId.MENTA -> darkColors(Color(0xFFD5F0E3), Color(0xFF1D4030), Color(0xFF9BDDBD), Color(0xFF0F1512))
    ThemeId.LAVANDA -> darkColors(Color(0xFFE6E0F7), Color(0xFF362E57), Color(0xFFCBBFF5), Color(0xFF131118))
    ThemeId.DURAZNO -> darkColors(Color(0xFFF9DCD0), Color(0xFF54301F), Color(0xFFF5BFA6), Color(0xFF161210))
} else when (theme) {
    ThemeId.CIELO -> ReinaColors(Color(0xFFD6E9FB), Color(0xFFD4E8FB), Color(0xFF1F5A8A), Color(0xFFF6F7FA))
    ThemeId.MENTA -> ReinaColors(Color(0xFFD5F0E3), Color(0xFFD3F0E1), Color(0xFF1E6B47), Color(0xFFF5F8F6))
    ThemeId.LAVANDA -> ReinaColors(Color(0xFFE6E0F7), Color(0xFFE4DDF7), Color(0xFF4F3F8F), Color(0xFFF7F6FA))
    ThemeId.DURAZNO -> ReinaColors(Color(0xFFF9DCD0), Color(0xFFF8DACC), Color(0xFF8A4128), Color(0xFFFAF7F5))
}

val LocalReinaColors = staticCompositionLocalOf { reinaColorsFor(ThemeId.CIELO) }

/** [systemBars]: la ventana dibuja tras las barras del sistema y sus iconos siguen al tema. */
@Composable
fun ReinaTheme(theme: ThemeId, darkMode: DarkMode, systemBars: Boolean = true, content: @Composable () -> Unit) {
    val dark = when (darkMode) {
        DarkMode.SYSTEM -> isSystemInDarkTheme()
        DarkMode.LIGHT -> false
        DarkMode.DARK -> true
    }
    val colors = remember(theme, dark) { reinaColorsFor(theme, dark) }
    val activity = LocalActivity.current as? ComponentActivity
    if (systemBars && activity != null) {
        LaunchedEffect(activity, dark) {
            activity.enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.auto(Color.Transparent.toArgb(), Color.Transparent.toArgb()) { dark },
                navigationBarStyle = SystemBarStyle.auto(NAV_SCRIM_LIGHT, NAV_SCRIM_DARK) { dark },
            )
        }
    }
    val scheme = if (dark) darkColorScheme() else lightColorScheme()
    CompositionLocalProvider(LocalReinaColors provides colors) {
        MaterialTheme(colorScheme = scheme.with(colors), typography = Typography, content = content)
    }
}

private fun ColorScheme.with(colors: ReinaColors) = copy(
    primary = colors.onAccent,
    onPrimary = colors.onPrimary,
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
    // Avisos inferiores: en oscuro, gris algo más claro que los paneles en vez de casi blanco.
    inverseSurface = if (colors.isDark) NOTICE_DARK else inverseSurface,
    inverseOnSurface = if (colors.isDark) colors.ink else inverseOnSurface,
    inversePrimary = if (colors.isDark) colors.onAccent else inversePrimary,
)

private val NOTICE_DARK = Color(0xFF3A3A44)

// Los mismos velos que enableEdgeToEdge pone por defecto tras los botones de navegación.
private const val NAV_SCRIM_LIGHT = 0xE6FFFFFF.toInt()
private const val NAV_SCRIM_DARK = 0x801B1B1B.toInt()
