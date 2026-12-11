package com.astar.reina.ui.mascot

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.random.Random

/**
 * Recorridos en zigzag para que la mascota trepe y baje (lógica pura). Coordenadas en dp: `x` es
 * el centro horizontal y `y` la altura sobre el suelo.
 *
 * El zigzag va en una franja de [STRIP_MIN_DP]–[STRIP_MAX_DP] junto a una pared: cada tramo sube
 * (o baja) entre [LEG_MIN_DP] y [LEG_MAX_DP] y va del lado de la pared al lado de dentro de la
 * franja, o al revés. Así avanza siempre en diagonal, nunca en vertical, y sin cruzar toda la
 * pantalla en cada tramo (a la velocidad de caminar serían ~10 s por tramo).
 */
object ClimbPlanner {
    data class Point(val x: Float, val y: Float)

    const val LEG_MIN_DP = 40f
    const val LEG_MAX_DP = 80f
    const val STRIP_MIN_DP = 90f
    const val STRIP_MAX_DP = 150f

    /**
     * Sube desde ([x], [y]) sin pasar de [maxY] y termina pegada a la pared derecha ([hi]) si
     * [wallRight], o a la izquierda ([lo]). Vacío si no queda sitio para un tramo.
     */
    fun up(
        x: Float,
        y: Float,
        maxY: Float,
        lo: Float,
        hi: Float,
        wallRight: Boolean,
        random: Random,
    ): List<Point> {
        if (hi <= lo) return emptyList()
        val strip = strip(lo, hi, random)
        val u0 = inward(x, lo, hi, wallRight)
        // Antes del último tramo tiene que estar en el lado de dentro, para llegar a la pared en
        // diagonal: con tramos alternos, eso fija la paridad del número de tramos.
        val startsInside = u0 >= strip / 2
        var legs = if (startsInside) 3 else 2
        val room = maxY - y
        while (legs > 0 && room < legs * LEG_MIN_DP) legs -= 2
        if (legs <= 0) return emptyList()
        val rise = (legs * LEG_MIN_DP + random.nextFloat() * legs * (LEG_MAX_DP - LEG_MIN_DP)).coerceAtMost(room)
        return legs(u0, y, y + rise, legs, strip, lo, hi, wallRight, endAtWall = true, random)
    }

    /** Baja desde ([x], [y]) hasta el suelo en zigzag junto a la pared más cercana. */
    fun down(x: Float, y: Float, lo: Float, hi: Float, random: Random): List<Point> {
        if (y <= 0f) return emptyList()
        if (hi <= lo) return listOf(Point(x, 0f))
        val wallRight = x > (lo + hi) / 2
        val legs = ceil(y / LEG_MAX_DP).toInt().coerceAtLeast(if (y >= 2 * LEG_MIN_DP) 2 else 1)
        return legs(inward(x, lo, hi, wallRight), y, 0f, legs, strip(lo, hi, random), lo, hi, wallRight, endAtWall = false, random)
    }

    private fun strip(lo: Float, hi: Float, random: Random): Float =
        (STRIP_MIN_DP + random.nextFloat() * (STRIP_MAX_DP - STRIP_MIN_DP)).coerceAtMost(hi - lo)

    /** Distancia a la pared, hacia dentro. */
    private fun inward(x: Float, lo: Float, hi: Float, wallRight: Boolean): Float =
        max(0f, if (wallRight) hi - x else x - lo)

    private fun legs(
        u0: Float,
        fromY: Float,
        toY: Float,
        count: Int,
        strip: Float,
        lo: Float,
        hi: Float,
        wallRight: Boolean,
        endAtWall: Boolean,
        random: Random,
    ): List<Point> {
        val legDy = (toY - fromY) / count
        var inside = u0 >= strip / 2
        return (1..count).map { i ->
            val last = i == count
            inside = !inside
            val u = when {
                last && endAtWall -> 0f
                inside -> strip * (0.75f + 0.25f * random.nextFloat())
                else -> strip * 0.15f * random.nextFloat()
            }
            // Un poco de variación en la altura de cada giro (±10 %): cada tramo mide entre el 80
            // y el 120 % del normal, y siempre avanza.
            val jitter = if (last) 0f else (random.nextFloat() - 0.5f) * 0.2f * abs(legDy)
            val y = if (last) toY else fromY + legDy * i + jitter
            Point(if (wallRight) hi - u else lo + u, y)
        }
    }
}
