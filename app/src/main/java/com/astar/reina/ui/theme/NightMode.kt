package com.astar.reina.ui.theme

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import com.astar.reina.domain.model.DarkMode

/**
 * Aplica [mode] a los recursos de la app (arranque, ventanas y el tema que la WebView comunica a
 * las páginas). Android lo recuerda entre arranques. Antes de Android 12 no existe: las pantallas
 * de Reina siguen el ajuste, pero el arranque y las páginas siguen el modo del teléfono.
 */
fun applyNightMode(context: Context, mode: DarkMode) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    context.getSystemService(UiModeManager::class.java)?.setApplicationNightMode(
        when (mode) {
            DarkMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO // sin valor propio: el del teléfono
            DarkMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
            DarkMode.DARK -> UiModeManager.MODE_NIGHT_YES
        }
    )
}
