package com.astar.reina.domain

import com.astar.reina.domain.model.CachedTranslation

/** Identifica el idioma (código BCP-47 corto, p. ej. "en", "ko") o null si no se puede determinar. */
interface LanguageDetector {
    suspend fun detect(text: String): String?
}

interface TranslationCache {
    /** Devuelve las entradas existentes y actualiza su fecha de último uso. */
    suspend fun getAll(keys: Collection<String>): Map<String, CachedTranslation>
    suspend fun putAll(entries: Collection<CachedTranslation>)
}

interface OcrEngine {
    /** Null si la imagen no se puede decodificar. */
    suspend fun recognize(bytes: ByteArray, script: com.astar.reina.domain.model.OcrScript): com.astar.reina.domain.model.OcrResult?
}

interface OcrCache {
    suspend fun get(key: String): com.astar.reina.domain.model.OcrResult?
    suspend fun put(key: String, result: com.astar.reina.domain.model.OcrResult)
}

interface TranslatedImageRenderer {
    /** Devuelve la imagen codificada (WebP) con el texto reemplazado, o null si falla. */
    suspend fun render(
        bytes: ByteArray,
        ocr: com.astar.reina.domain.model.OcrResult,
        regions: List<com.astar.reina.domain.model.TranslatedRegion>,
        /** Franjas ya traducidas que se copian antes de dibujar [regions]. */
        patches: List<com.astar.reina.domain.model.ImagePatch> = emptyList(),
        /** PNG en vez de WebP con pérdida (resultado intermedio). */
        lossless: Boolean = false,
    ): ByteArray?
}

/** Unión de dos imágenes apiladas: [upperBand] filas de la de arriba y [lowerBand] de la de abajo. */
class Seam(val strip: ByteArray, val upperBand: Int, val lowerBand: Int)

interface SeamStitcher {
    /** Null si no se pueden juntar (anchos distintos, formato) o si nada cruza la unión. */
    suspend fun stitch(upper: ByteArray, lower: ByteArray): Seam?
}

interface RenderedImageStore {
    fun contains(key: String): Boolean
    fun put(key: String, bytes: ByteArray)
}
