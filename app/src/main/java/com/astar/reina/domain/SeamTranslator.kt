package com.astar.reina.domain

import com.astar.reina.core.Hashing
import com.astar.reina.domain.model.Box
import com.astar.reina.domain.model.EngineMode
import com.astar.reina.domain.model.OcrScript
import com.astar.reina.domain.model.TranslatedRegion
import com.astar.reina.domain.model.TranslationResult
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Resultado de leer la unión entre dos imágenes apiladas. */
sealed interface SeamResult {
    /** Ningún texto cruza la unión (o no se puede leer): cada imagen se traduce por su cuenta. */
    data object None : SeamResult
    data class ModelRequired(val languages: Set<String>) : SeamResult

    /**
     * Franja ya traducida: las primeras [upperBand] filas son de la imagen de arriba y las
     * [lowerBand] siguientes de la de abajo. [boxes]: textos traducidos, en coordenadas de la franja.
     */
    class Translated(val strip: ByteArray, val upperBand: Int, val lowerBand: Int, val boxes: List<Box>) : SeamResult
}

/**
 * Traduce los globos cortados entre dos imágenes: OCR de la franja de unión, traducción del globo
 * entero y un solo dibujo, del que cada imagen toma su mitad (así encajan siempre).
 */
class SeamTranslator(
    private val stitcher: SeamStitcher,
    private val ocrEngine: OcrEngine,
    private val ocrCache: OcrCache,
    private val translateText: TranslateTextUseCase,
    private val renderer: TranslatedImageRenderer,
) {
    // Las dos imágenes piden la misma unión casi a la vez: se calcula una vez y se guardan las últimas.
    private val mutex = Mutex()
    private val recent = object : LinkedHashMap<String, SeamResult>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SeamResult>?) = size > MAX_RECENT
    }

    suspend fun translate(
        upper: ByteArray,
        lower: ByteArray,
        targetLang: String,
        pageLangHint: String?,
        script: OcrScript,
        mode: EngineMode,
    ): SeamResult {
        val pair = Hashing.sha256Hex(Hashing.sha256Hex(upper) + Hashing.sha256Hex(lower))
        val key = "$pair|$targetLang|$pageLangHint|${script.name}|${mode.name}"
        return mutex.withLock {
            recent[key] ?: read(upper, lower, "$pair:${script.name}", targetLang, pageLangHint, script, mode).also {
                if (it !is SeamResult.ModelRequired) recent[key] = it
            }
        }
    }

    private suspend fun read(
        upper: ByteArray,
        lower: ByteArray,
        ocrKey: String,
        targetLang: String,
        pageLangHint: String?,
        script: OcrScript,
        mode: EngineMode,
    ): SeamResult {
        val seam = stitcher.stitch(upper, lower) ?: return SeamResult.None
        val ocr = ocrCache.get(ocrKey)
            ?: (ocrEngine.recognize(seam.strip, script) ?: return SeamResult.None).also { ocrCache.put(ocrKey, it) }
        val regions = TextRegionPlanner.plan(ocr).filter { SeamRules.crosses(it, seam.upperBand, ocr.height) }
        if (regions.isEmpty()) return SeamResult.None

        val results = translateText.translateMany(regions.map { it.text }, targetLang, pageLangHint, mode)
        val missing = results.filterIsInstance<TranslationResult.ModelRequired>().flatMap { it.languages }.toSet()
        if (missing.isNotEmpty()) return SeamResult.ModelRequired(missing)
        val translated = regions.zip(results).mapNotNull { (region, result) ->
            (result as? TranslationResult.Translated)?.let { TranslatedRegion(region, it.translation.translatedText) }
        }
        if (translated.isEmpty()) return SeamResult.None
        val strip = renderer.render(seam.strip, ocr, translated, lossless = true) ?: return SeamResult.None
        return SeamResult.Translated(strip, seam.upperBand, seam.lowerBand, translated.map { it.region.box })
    }

    private companion object {
        const val MAX_RECENT = 8
    }
}
