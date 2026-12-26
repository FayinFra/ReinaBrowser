package com.astar.reina.data.image

import com.astar.reina.domain.model.Box
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Análisis de píxeles ARGB sin dependencias de Android (testeable en JVM).
 * [pixels] es un buffer fila a fila de [width]×[height].
 */
class PixelArea(val pixels: IntArray, val width: Int, val height: Int) {
    operator fun get(x: Int, y: Int) = pixels[y * width + x]
}

object PixelAnalysis {

    fun red(c: Int) = (c shr 16) and 0xFF
    fun green(c: Int) = (c shr 8) and 0xFF
    fun blue(c: Int) = c and 0xFF
    fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    /** Distancia entre colores (máxima diferencia de canal, 0–255). */
    fun distance(a: Int, b: Int) = max(abs(red(a) - red(b)), max(abs(green(a) - green(b)), abs(blue(a) - blue(b))))

    /** Colores del anillo de [thickness] px justo por fuera de [box]. */
    fun ring(area: PixelArea, box: Box, thickness: Int = 3): IntArray {
        val out = ArrayList<Int>()
        val outer = Box(box.left - thickness, box.top - thickness, box.right + thickness, box.bottom + thickness)
            .clampTo(area.width, area.height)
        for (y in outer.top until outer.bottom) {
            for (x in outer.left until outer.right) {
                val inside = x >= box.left && x < box.right && y >= box.top && y < box.bottom
                if (!inside) out += area[x, y]
            }
        }
        if (out.isEmpty()) { // la caja ocupa toda la imagen: usar su propio borde interior
            val b = box.clampTo(area.width, area.height)
            for (x in b.left until b.right) { out += area[x, b.top]; out += area[x, b.bottom - 1] }
        }
        return out.toIntArray()
    }

    fun medianColor(colors: IntArray): Int {
        if (colors.isEmpty()) return rgb(255, 255, 255)
        fun median(ch: (Int) -> Int): Int {
            val v = IntArray(colors.size) { ch(colors[it]) }
            v.sort()
            return v[v.size / 2]
        }
        return rgb(median(::red), median(::green), median(::blue))
    }

    /** Dispersión media respecto a [reference]: baja = fondo plano (globo), alta = fondo complejo. */
    fun spread(colors: IntArray, reference: Int): Float =
        if (colors.isEmpty()) 0f else colors.sumOf { distance(it, reference) }.toFloat() / colors.size

    /**
     * Color del texto original: media de los píxeles de la caja que se alejan del fondo.
     * Null si no hay suficientes píxeles distintos.
     */
    fun textColor(area: PixelArea, box: Box, background: Int, threshold: Int = 80): Int? {
        val b = box.clampTo(area.width, area.height)
        var r = 0L; var g = 0L; var bl = 0L; var n = 0
        for (y in b.top until b.bottom) for (x in b.left until b.right) {
            val c = area[x, y]
            if (distance(c, background) > threshold) { r += red(c); g += green(c); bl += blue(c); n++ }
        }
        if (n < 8) return null
        return rgb((r / n).toInt(), (g / n).toInt(), (bl / n).toInt())
    }

    /** ¿Hay algo dibujado (no es un color liso) en [pixels] entre [from] y [until]? */
    fun hasInk(pixels: IntArray, from: Int, until: Int, tolerance: Int = 60): Boolean =
        (from until until).any { distance(pixels[it], pixels[from]) > tolerance }

    fun luminance(c: Int): Double {
        fun lin(v: Int): Double { val s = v / 255.0; return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4) }
        return 0.2126 * lin(red(c)) + 0.7152 * lin(green(c)) + 0.0722 * lin(blue(c))
    }

    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a); val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    /** Usa el color original del texto si contrasta lo suficiente; si no, negro o blanco. */
    fun readableTextColor(candidate: Int?, background: Int, minContrast: Double = 3.0): Int {
        if (candidate != null && contrast(candidate, background) >= minContrast) return candidate
        val black = rgb(17, 17, 17)
        val white = rgb(255, 255, 255)
        return if (contrast(black, background) >= contrast(white, background)) black else white
    }

    /**
     * Ensancha [box] mientras haya trazos del texto original a menos de [lookahead] px de su borde
     * (las cajas del OCR a veces dejan fuera parte de una letra o un número). Cada lado avanza como
     * máximo [maxExpand] px y nunca entra en la caja de otro texto ([obstacles]).
     */
    fun cover(
        area: PixelArea,
        box: Box,
        background: Int,
        maxExpand: Int,
        lookahead: Int = 3,
        obstacles: List<Box> = emptyList(),
        tolerance: Int = 60,
        minInkRatio: Double = 0.003,
        minInkPixels: Int = 3,
    ): Box {
        var l = box.left; var t = box.top; var r = box.right; var b = box.bottom
        fun inky(band: Box): Boolean {
            val c = band.clampTo(area.width, area.height)
            if (c.isEmpty || obstacles.any { it.intersects(c) }) return false
            var ink = 0; var total = 0
            for (y in c.top until c.bottom) for (x in c.left until c.right) {
                total++
                if (distance(area[x, y], background) > tolerance) ink++
            }
            // Umbral bajo: la punta de una letra inclinada ocupa pocos píxeles de una franja alta.
            return ink >= maxOf(minInkPixels, (total * minInkRatio).toInt())
        }
        var changed = true
        while (changed) {
            changed = false
            if (box.left - l < maxExpand && l > 0 && inky(Box(l - lookahead, t, l, b))) { l--; changed = true }
            if (r - box.right < maxExpand && r < area.width && inky(Box(r, t, r + lookahead, b))) { r++; changed = true }
            if (box.top - t < maxExpand && t > 0 && inky(Box(l, t - lookahead, r, t))) { t--; changed = true }
            if (b - box.bottom < maxExpand && b < area.height && inky(Box(l, b, r, b + lookahead))) { b++; changed = true }
        }
        // 1 px extra en los lados que crecieron, para el antialiasing del trazo.
        if (l < box.left) l = (l - 1).coerceAtLeast(0)
        if (r > box.right) r = (r + 1).coerceAtMost(area.width)
        if (t < box.top) t = (t - 1).coerceAtLeast(0)
        if (b > box.bottom) b = (b + 1).coerceAtMost(area.height)
        return Box(l, t, r, b)
    }

    /**
     * Agranda [box] dentro de un fondo uniforme (p. ej. el interior de un globo) para que quepa
     * el texto traducido. Se detiene ante bordes, otros textos ([obstacles]) o los límites.
     */
    fun grow(
        area: PixelArea,
        box: Box,
        background: Int,
        obstacles: List<Box>,
        maxGrowX: Int,
        maxGrowY: Int,
        tolerance: Int = 24,
        minUniform: Double = 0.97,
        step: Int = 2,
    ): Box {
        var l = box.left; var t = box.top; var r = box.right; var b = box.bottom
        val others = obstacles.filter { it != box }

        fun uniform(x0: Int, y0: Int, x1: Int, y1: Int): Boolean {
            if (x0 < 0 || y0 < 0 || x1 > area.width || y1 > area.height || x0 >= x1 || y0 >= y1) return false
            val strip = Box(x0, y0, x1, y1)
            if (others.any { it.intersects(strip) }) return false
            var ok = 0; var total = 0
            for (y in y0 until y1) for (x in x0 until x1) {
                total++
                if (distance(area[x, y], background) <= tolerance) ok++
            }
            return ok >= total * minUniform
        }

        var changed = true
        while (changed) {
            changed = false
            if (box.left - l < maxGrowX && uniform(l - step, t, l, b)) { l -= step; changed = true }
            if (r - box.right < maxGrowX && uniform(r, t, r + step, b)) { r += step; changed = true }
            if (box.top - t < maxGrowY && uniform(l, t - step, r, t)) { t -= step; changed = true }
            if (b - box.bottom < maxGrowY && uniform(l, b, r, b + step)) { b += step; changed = true }
        }
        return Box(l, t, r, b)
    }
}
