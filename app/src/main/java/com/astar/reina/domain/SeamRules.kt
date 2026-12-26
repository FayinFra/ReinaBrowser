package com.astar.reina.domain

import com.astar.reina.domain.model.Box
import com.astar.reina.domain.model.OcrBlock
import com.astar.reina.domain.model.OcrLine
import com.astar.reina.domain.model.OcrResult
import com.astar.reina.domain.model.TextRegion

/**
 * Reglas puras de la unión entre dos imágenes apiladas (webtoons: un episodio son muchas imágenes
 * y el corte puede pasar por medio de un globo). La unión se lee en una franja con el final de la
 * imagen de arriba ([upperBand] px) y el principio de la de abajo.
 */
object SeamRules {
    private const val BAND_RATIO = 0.6
    private const val COVERED = 0.3

    /**
     * Alto de la franja que aporta una imagen: cabe un globo, y nunca más de media imagen, para que
     * sus dos franjas (con la de arriba y con la de abajo) no se pisen.
     */
    fun band(width: Int, height: Int): Int = minOf((width * BAND_RATIO).toInt(), height / 2)

    /**
     * ¿El texto de [region] está repartido entre las dos imágenes? No cuenta si llega al borde
     * exterior de la franja: ahí puede faltarle texto, y es mejor traducir cada parte por separado.
     */
    fun crosses(region: TextRegion, upperBand: Int, stripHeight: Int): Boolean {
        val margin = region.lineHeight / 2
        return region.box.top < upperBand && region.box.bottom > upperBand &&
            region.box.top > margin && region.box.bottom < stripHeight - margin
    }

    /** Quita de [ocr] las líneas que ya cubre alguna de las [boxes] (coordenadas de la imagen). */
    fun without(ocr: OcrResult, boxes: List<Box>): OcrResult {
        if (boxes.isEmpty()) return ocr
        val blocks = ocr.blocks.mapNotNull { block ->
            val kept = block.lines.filterNot { line -> boxes.any { it.intersect(line.box).area > COVERED * line.box.area } }
            when {
                kept.size == block.lines.size -> block
                kept.isEmpty() -> null
                else -> OcrBlock(
                    kept.joinToString("\n") { it.text },
                    Box(kept.minOf { it.box.left }, kept.minOf { it.box.top }, kept.maxOf { it.box.right }, kept.maxOf { it.box.bottom }),
                    kept,
                )
            }
        }
        return ocr.copy(blocks = blocks)
    }

    /** Añade [boxes] como texto ya ocupado: lo que se dibuje cerca no debe invadirlo. */
    fun withObstacles(ocr: OcrResult, boxes: List<Box>): OcrResult =
        ocr.copy(blocks = ocr.blocks + boxes.map { OcrBlock("", it, listOf(OcrLine("", it))) })
}
