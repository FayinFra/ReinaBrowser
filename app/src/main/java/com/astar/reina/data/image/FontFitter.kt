package com.astar.reina.data.image

/** Busca el tamaño de letra más grande en [min, max] para el que [fits] es verdadero. */
object FontFitter {
    fun fit(min: Float, max: Float, precision: Float = 0.5f, fits: (Float) -> Boolean): Float {
        if (max <= min) return min
        if (fits(max)) return max
        if (!fits(min)) return min
        var lo = min
        var hi = max
        while (hi - lo > precision) {
            val mid = (lo + hi) / 2
            if (fits(mid)) lo = mid else hi = mid
        }
        return lo
    }
}
