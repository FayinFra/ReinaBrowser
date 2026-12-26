package com.astar.reina.ui.browser

/**
 * Qué hacer cuando Android cierra el proceso que dibuja las páginas (memoria agotada): recargar la
 * primera vez y parar si vuelve a pasar enseguida, para no entrar en bucle. Lógica pura.
 */
class RenderRecovery {
    private val lastGone = HashMap<Long, Long>()

    /** True = recargar la pestaña; false = dejarla parada con un botón. [now] en milisegundos. */
    fun shouldReload(tabId: Long, now: Long): Boolean {
        val previous = lastGone.put(tabId, now)
        return previous == null || now - previous >= WINDOW_MS
    }

    companion object {
        const val WINDOW_MS = 60_000L
    }
}
