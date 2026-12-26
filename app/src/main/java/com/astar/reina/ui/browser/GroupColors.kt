package com.astar.reina.ui.browser

import kotlin.math.abs
import kotlin.math.pow

/**
 * Colores de los grupos de pestañas (ARGB en un Int, sin dependencias de Android para probarlos
 * en la JVM): paleta pastel, conversión HSV y hexadecimal, y contraste del texto.
 */
object GroupColors {
    /** Colores por fila en el diálogo; el último hueco es el del personalizado. */
    const val COLUMNS = 7

    /** Una fila pastel, una viva y una fuerte (con texto blanco), con el mismo tono por columna. */
    val PALETTE: List<Int> = listOf(
        0xFFDCEBF9, // cielo
        0xFFF7E8B5, // amarillo
        0xFFD5F0E3, // menta
        0xFFE6E0F7, // lavanda
        0xFFF9DCD0, // durazno
        0xFFF7D6E6, // rosa
        0xFFE1E2E8, // gris
        0xFF7DB8F0, // azul
        0xFFF5C542, // ámbar
        0xFF6CCB8F, // verde
        0xFFB39DF0, // lila
        0xFFF59A5B, // naranja
        0xFFF286B5, // rosa vivo
        0xFF5CC8C8, // turquesa
        0xFF1F63B5, // azul fuerte
        0xFF8A5A00, // ocre
        0xFF1F7A4D, // verde bosque
        0xFF6B3FA8, // morado
        0xFFB8321F, // rojo
        0xFFB0306E, // frambuesa
    ).map { it.toInt() }

    /** Tinta oscura de la app, para texto sobre fondos claros. */
    const val DARK_CONTENT: Int = 0xFF1D1D24.toInt()
    const val LIGHT_CONTENT: Int = 0xFFFFFFFF.toInt()

    /** Primer color de la paleta que no usa ningún grupo; si están todos, se reparte en ciclo. */
    fun firstFree(used: Collection<Int>): Int =
        PALETTE.firstOrNull { it !in used } ?: PALETTE[used.size % PALETTE.size]

    /** Color para un grupo guardado sin color (datos anteriores), según su posición. */
    fun forIndex(index: Int): Int = PALETTE[Math.floorMod(index, PALETTE.size)]

    fun toHex(color: Int): String = "#%06X".format(color and 0xFFFFFF)

    /** «#RRGGBB» o «RRGGBB» (sin distinguir mayúsculas); null si no es válido. */
    fun parseHex(text: String): Int? {
        val hex = text.trim().removePrefix("#")
        if (hex.length != 6 || hex.any { it.lowercaseChar() !in "0123456789abcdef" }) return null
        return (0xFF000000 or hex.toLong(16)).toInt()
    }

    /** [hue] en grados [0, 360); [saturation] y [value] en [0, 1]. */
    fun hsvToColor(hue: Float, saturation: Float, value: Float): Int {
        val h = ((hue % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val c = v * s
        val x = c * (1 - abs((h / 60f) % 2 - 1))
        val m = v - c
        val (r, g, b) = when ((h / 60f).toInt()) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        fun channel(f: Float) = Math.round((f + m) * 255f).coerceIn(0, 255)
        return (0xFF shl 24) or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
    }

    /** [tono en grados, saturación, brillo]. */
    fun colorToHsv(color: Int): FloatArray {
        val r = (color shr 16 and 0xFF) / 255f
        val g = (color shr 8 and 0xFF) / 255f
        val b = (color and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val d = max - min
        val hue = when {
            d == 0f -> 0f
            max == r -> 60f * (((g - b) / d) % 6f)
            max == g -> 60f * ((b - r) / d + 2f)
            else -> 60f * ((r - g) / d + 4f)
        }.let { if (it < 0f) it + 360f else it }
        val saturation = if (max == 0f) 0f else d / max
        return floatArrayOf(hue, saturation, max)
    }

    /** Luminancia relativa WCAG (0 negro, 1 blanco). */
    fun luminance(color: Int): Double {
        fun linear(channel: Int): Double {
            val c = channel / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linear(color shr 16 and 0xFF) + 0.7152 * linear(color shr 8 and 0xFF) + 0.0722 * linear(color and 0xFF)
    }

    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    /** Texto e iconos sobre [background]: la tinta oscura o el blanco, el que más contraste. */
    fun contentFor(background: Int): Int =
        if (contrast(background, DARK_CONTENT) >= contrast(background, LIGHT_CONTENT)) DARK_CONTENT else LIGHT_CONTENT
}
