package com.astar.reina.domain.model

/** Rectángulo en píxeles de la imagen original (right/bottom exclusivos). */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val area: Long get() = width.toLong().coerceAtLeast(0) * height.toLong().coerceAtLeast(0)
    val isEmpty: Boolean get() = width <= 0 || height <= 0

    fun offset(dx: Int, dy: Int) = Box(left + dx, top + dy, right + dx, bottom + dy)

    fun intersect(other: Box) = Box(
        maxOf(left, other.left), maxOf(top, other.top), minOf(right, other.right), minOf(bottom, other.bottom),
    )

    fun intersects(other: Box) = !intersect(other).isEmpty

    fun inset(dx: Int, dy: Int) = Box(left + dx, top + dy, right - dx, bottom - dy)

    fun scale(factor: Float) = Box(
        (left * factor).toInt(), (top * factor).toInt(),
        Math.ceil((right * factor).toDouble()).toInt(), Math.ceil((bottom * factor).toDouble()).toInt(),
    )

    fun clampTo(width: Int, height: Int) = Box(
        left.coerceIn(0, width), top.coerceIn(0, height), right.coerceIn(0, width), bottom.coerceIn(0, height),
    )
}

data class OcrLine(val text: String, val box: Box, val angle: Float = 0f)

data class OcrBlock(val text: String, val box: Box, val lines: List<OcrLine>)

data class OcrResult(val width: Int, val height: Int, val blocks: List<OcrBlock>)

enum class OcrScript { LATIN, KOREAN }

enum class RegionKind {
    /** Globo o párrafo: se traduce el bloque entero y puede crecer dentro del fondo uniforme. */
    BLOCK,
    /** Línea/celda de tabla o receta: se traduce sola y no invade a sus vecinas. */
    LINE,
}

/** Zona de texto a traducir y repintar. */
data class TextRegion(val box: Box, val text: String, val kind: RegionKind, val lineHeight: Int)

data class TranslatedRegion(val region: TextRegion, val translated: String)

/** Filas [from] a [from]+[height] de la imagen [strip], que van en la fila [top] de la imagen destino. */
class ImagePatch(val strip: ByteArray, val from: Int, val height: Int, val top: Int)

sealed interface ImageOutcome {
    /** [key] identifica la imagen renderizada en RenderedImageStore. */
    data class Rendered(val key: String) : ImageOutcome
    data class NoChange(val reason: NoChangeReason) : ImageOutcome
    data class ModelRequired(val languages: Set<String>) : ImageOutcome
    data class Failed(val error: Throwable?) : ImageOutcome
}

enum class NoChangeReason { ANIMATED, UNDECODABLE, NO_TEXT, ALREADY_TARGET_LANGUAGE }
