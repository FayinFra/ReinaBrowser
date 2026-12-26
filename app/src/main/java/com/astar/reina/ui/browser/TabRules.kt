package com.astar.reina.ui.browser

/** Reglas puras de pestañas (probadas en unit tests). */
object TabRules {
    /** WebViews vivas como máximo; las demás pestañas se hibernan (solo URL e historial guardado). */
    const val MAX_LIVE_WEBVIEWS = 6

    /**
     * Pestaña que queda activa al cerrar [closing]. Si era la activa: la que la abrió (si sigue
     * abierta), si no la siguiente, y si era la última, la anterior. Si quedan pestañas de su
     * grupo ([group], ids de sus pestañas), se elige con la misma regla solo entre ellas. Null si
     * no queda ninguna.
     */
    fun nextActive(ids: List<Long>, closing: Long, active: Long, opener: Long?, group: Set<Long> = emptySet()): Long? {
        val remaining = ids - closing
        if (remaining.isEmpty()) return null
        if (closing != active) return active
        val mates = ids.filter { it in group }
        if (closing in mates && mates.size > 1) return nextActive(mates, closing, active, opener)
        if (opener != null && opener in remaining) return opener
        val index = ids.indexOf(closing)
        return remaining.getOrNull(index) ?: remaining.last()
    }

    /**
     * WebViews a hibernar para no pasar de [max]: las usadas hace más tiempo ([lruOrder] va de
     * menos a más reciente), nunca [keep].
     */
    fun toEvict(lruOrder: List<Long>, keep: Long, max: Int = MAX_LIVE_WEBVIEWS): List<Long> {
        val excess = lruOrder.size - max
        if (excess <= 0) return emptyList()
        return lruOrder.filter { it != keep }.take(excess)
    }
}
