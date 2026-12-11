package com.astar.reina.ui.home

import com.astar.reina.domain.model.HomeBackgroundRotation
import kotlin.random.Random

/**
 * Qué fondo toca en la pantalla de inicio. Lógica pura: el tiempo llega como número de periodo y el
 * azar se inyecta.
 *
 * - Cada día / cada hora: el periodo (días u horas desde la época, en hora local) recorre todos los
 *   fondos en un orden barajado por vuelta; nunca se repite el mismo dos periodos seguidos, ni
 *   siquiera al empezar una vuelta nueva.
 * - Cada vez: uno al azar distinto del anterior.
 */
object HomeBackgroundPicker {

    /** Índice del fondo, o null si no hay fondos o están desactivados. */
    fun pick(
        count: Int,
        rotation: HomeBackgroundRotation,
        period: Long,
        previous: Int?,
        random: Random = Random.Default,
    ): Int? {
        if (count <= 0 || rotation == HomeBackgroundRotation.OFF) return null
        if (count == 1) return 0
        return when (rotation) {
            HomeBackgroundRotation.EACH_OPEN -> {
                val candidate = random.nextInt(count - 1)
                if (previous != null && previous in 0 until count && candidate >= previous) candidate + 1 else candidate
            }
            else -> forPeriod(count, period)
        }
    }

    /** Fondo del periodo [period] (≥ 0): cada vuelta de [count] periodos usa una permutación. */
    fun forPeriod(count: Int, period: Long): Int {
        val p = period.coerceAtLeast(0)
        // Con dos fondos, alternar. (Con tres o más, el intercambio de roundOrder solo toca las
        // dos primeras posiciones y el último de cada vuelta no cambia.)
        if (count == 2) return (p % 2).toInt()
        val round = p / count
        val position = (p % count).toInt()
        val order = roundOrder(count, round)
        return order[position]
    }

    /** Permutación de la vuelta [round]; su primero nunca es el último de la vuelta anterior. */
    private fun roundOrder(count: Int, round: Long): IntArray {
        val order = shuffled(count, round)
        if (round > 0) {
            val previousLast = shuffled(count, round - 1).last()
            if (order[0] == previousLast) {
                val tmp = order[0]
                order[0] = order[1]
                order[1] = tmp
            }
        }
        return order
    }

    private fun shuffled(count: Int, round: Long): IntArray {
        val order = IntArray(count) { it }
        val random = Random(round * 31 + SEED)
        for (i in count - 1 downTo 1) {
            val j = random.nextInt(i + 1)
            val tmp = order[i]
            order[i] = order[j]
            order[j] = tmp
        }
        return order
    }

    /** Periodo actual según la rotación: días u horas locales desde la época. */
    fun periodOf(rotation: HomeBackgroundRotation, localEpochSeconds: Long): Long = when (rotation) {
        HomeBackgroundRotation.HOURLY -> Math.floorDiv(localEpochSeconds, 3_600L)
        else -> Math.floorDiv(localEpochSeconds, 86_400L)
    }

    private const val SEED = 0x5EED_BEA2L
}
