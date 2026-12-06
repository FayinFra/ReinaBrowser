package com.astar.reina.domain

import com.astar.reina.domain.model.OcrBlock
import com.astar.reina.domain.model.OcrResult
import com.astar.reina.domain.model.RegionKind
import com.astar.reina.domain.model.TextRegion
import kotlin.math.abs

/**
 * Decide QUÉ se traduce en una imagen:
 * - Globos/párrafos → un bloque completo (mantiene el sentido).
 * - Tablas de medidas / recetas (bloques de líneas cortas o numéricas) → línea por línea.
 * - Líneas que son solo números/unidades/tallas → se dejan intactas.
 */
object TextRegionPlanner {
    private const val MAX_ANGLE = 15f
    private const val NUMERIC_RATIO = 0.4
    /** Separación entre líneas (en altura de línea) a partir de la cual son filas independientes. */
    // Medido en dispositivo: globo en mayúsculas ≈ 0,64 (la caja solo mide la altura de las letras);
    // filas de receta ≈ 1,1–1,4. 0,85 separa ambos casos.
    private const val ROW_GAP = 0.85

    private val unitTokens = setOf(
        "mm", "cm", "m", "km", "in", "inch", "inches", "ft", "g", "kg", "mg", "lb", "lbs", "oz",
        "ml", "l", "dl", "cl", "tsp", "tbsp", "c", "f", "pcs", "pc", "x", "px", "kcal", "cal",
        "xxs", "xs", "s", "m", "l", "xl", "xxl", "xxxl", "2xl", "3xl", "4xl", "5xl",
    )
    private val letterRegex = Regex("\\p{L}")
    private val tokenRegex = Regex("[\\p{L}\\p{N}]+")

    fun plan(ocr: OcrResult): List<TextRegion> {
        val blocks = mergeParagraphs(ocr.blocks)
        return blocks.flatMap { planBlock(it, inList = isListItem(it, blocks)) }
    }

    /**
     * ¿Forma parte de una lista o columna? (otro bloque cercano arriba/abajo con el mismo margen
     * izquierdo). Una línea suelta que no lo es suele ser un globo: se centra y crece dentro de él.
     */
    private fun isListItem(block: OcrBlock, all: List<OcrBlock>): Boolean {
        val lh = lineHeight(block)
        return all.any { other ->
            other !== block &&
                kotlin.math.abs(other.box.left - block.box.left) <= 0.5 * lh &&
                minOf(kotlin.math.abs(other.box.top - block.box.bottom), kotlin.math.abs(block.box.top - other.box.bottom)) <= 4 * lh
        }
    }

    /**
     * ML Kit a veces entrega cada línea de un globo como bloque aparte. Se unen bloques apilados
     * con poca separación vertical, alineados entre sí y de altura de línea parecida.
     * Filas de tablas y recetas (más separadas) y columnas (lado a lado) no se unen.
     */
    fun mergeParagraphs(blocks: List<OcrBlock>): List<OcrBlock> {
        val groups = blocks.sortedBy { it.box.top }.map { mutableListOf(it) }.toMutableList()
        var merged = true
        while (merged) {
            merged = false
            loop@ for (i in groups.indices) for (j in groups.indices) {
                if (i == j) continue
                if (belongTogether(groups[i], groups[j])) {
                    groups[i].addAll(groups[j])
                    groups.removeAt(j)
                    merged = true
                    break@loop
                }
            }
        }
        return groups.map { group ->
            if (group.size == 1) return@map group[0]
            val sorted = group.sortedBy { it.box.top }
            val lines = sorted.flatMap { it.lines }
            val box = sorted.map { it.box }.reduce { a, b ->
                com.astar.reina.domain.model.Box(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom))
            }
            OcrBlock(sorted.joinToString("\n") { it.text }, box, lines)
        }
    }

    private fun lineHeight(block: OcrBlock): Double =
        block.lines.map { it.box.height }.filter { it > 0 }.average().takeIf { !it.isNaN() } ?: block.box.height.toDouble()

    private fun belongTogether(a: List<OcrBlock>, b: List<OcrBlock>): Boolean {
        val upper = a.maxBy { it.box.bottom }
        val lower = b.minBy { it.box.top }
        if (lower.box.top < upper.box.top) return false // b debe ir debajo de a
        if (isNumericBlock(upper) || isNumericBlock(lower)) return false
        val lhA = lineHeight(upper)
        val lhB = lineHeight(lower)
        if (maxOf(lhA, lhB) / minOf(lhA, lhB) > 1.5) return false
        val gap = lower.box.top - upper.box.bottom
        if (gap > ROW_GAP * (lhA + lhB) / 2) return false
        val overlap = minOf(upper.box.right, lower.box.right) - maxOf(upper.box.left, lower.box.left)
        val narrower = minOf(upper.box.width, lower.box.width).coerceAtLeast(1)
        val centerDistance = kotlin.math.abs((upper.box.left + upper.box.right) - (lower.box.left + lower.box.right)) / 2
        return overlap >= 0.5 * narrower || centerDistance <= 0.5 * narrower
    }

    private fun isNumericBlock(block: OcrBlock) = block.lines.isNotEmpty() && block.lines.all { isNumericLine(it.text) }

    private fun planBlock(block: OcrBlock, inList: Boolean): List<TextRegion> {
        val lines = block.lines.filter { abs(it.angle) <= MAX_ANGLE && it.text.isNotBlank() && !it.box.isEmpty }
        if (lines.isEmpty()) return emptyList()
        val translatable = lines.filterNot { isNumericOrUnit(it.text) }
        if (translatable.isEmpty()) return emptyList()

        // Ojo: los globos de webtoon también tienen líneas cortas, pero van juntas.
        // Tabla/receta = muchas líneas numéricas, o líneas separadas como filas.
        val tableLike = lines.size >= 2 && (
            lines.count { isNumericLine(it.text) }.toDouble() / lines.size >= NUMERIC_RATIO ||
                medianGapRatio(lines.map { it.box }) > ROW_GAP
            )

        return if ((lines.size == 1 && inList) || tableLike) {
            translatable.map { TextRegion(it.box, it.text.trim(), RegionKind.LINE, it.box.height) }
        } else if (lines.size == 1) {
            val line = translatable.single()
            listOf(TextRegion(line.box, line.text.trim(), RegionKind.BLOCK, line.box.height))
        } else {
            val lineHeight = lines.map { it.box.height }.average().toInt()
            listOf(TextRegion(block.box, lines.joinToString(" ") { it.text.trim() }, RegionKind.BLOCK, lineHeight))
        }
    }

    /** "250 g", "38-40 cm", "S / M / L", "½ tsp"… → true. "2 cups flour" → false. */
    fun isNumericOrUnit(text: String): Boolean {
        if (!letterRegex.containsMatchIn(text)) return true
        return tokenRegex.findAll(text.lowercase()).all { token ->
            val t = token.value
            t.none { it.isLetter() } || t in unitTokens || t.trimStart { !it.isLetter() } in unitTokens
        }
    }

    private fun medianGapRatio(boxes: List<com.astar.reina.domain.model.Box>): Double {
        val sorted = boxes.sortedBy { it.top }
        val gaps = sorted.zipWithNext { a, b -> (b.top - a.bottom).toDouble() / maxOf(1, (a.height + b.height) / 2) }.sorted()
        return if (gaps.isEmpty()) 0.0 else gaps[gaps.size / 2]
    }

    private val leadingNumber = Regex("^\\s*[\\p{N}•·\\-–]")

    /** Medida o ingrediente: muchos dígitos, o empieza por cantidad/viñeta ("2 cups flour", "½ tsp…"). */
    private fun isNumericLine(text: String) = digitRatio(text) >= 0.3 || leadingNumber.containsMatchIn(text)

    private fun digitRatio(text: String): Double {
        val significant = text.count { it.isLetterOrDigit() }
        return if (significant == 0) 0.0 else text.count { it.isDigit() }.toDouble() / significant
    }
}
