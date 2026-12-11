package com.astar.reina.core

import android.util.Log

/**
 * Registro de diagnóstico solo para compilaciones debug (AppContainer lo activa si la app es
 * depurable). En release no escribe nada: las URLs y textos de las páginas no salen al log.
 */
object DebugLog {
    @Volatile
    var enabled: Boolean = false

    fun d(message: String) {
        if (enabled) Log.d("Reina", message)
    }
}
