package com.astar.reina.domain

import com.astar.reina.domain.model.EngineMode
import com.astar.reina.domain.model.TranslationResult
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

data class Segment(val id: Int, val text: String)

data class BatchResult(
    /** id de segmento → traducción. Los segmentos ausentes se dejan como están. */
    val translations: Map<Int, String>,
    /** Idiomas cuyo modelo falta descargar. */
    val missingModels: Set<String>,
    /** Segmentos que fallaron y podrían reintentarse. */
    val failedIds: Set<Int>,
)

/** Traduce lotes de segmentos de página limitando cuántos lotes se procesan a la vez. */
class TranslateBatchUseCase(
    private val translateText: TranslateTextUseCase,
    maxConcurrentBatches: Int = 2,
) {
    private val semaphore = Semaphore(maxConcurrentBatches)

    suspend operator fun invoke(
        segments: List<Segment>,
        targetLang: String,
        pageLangHint: String?,
        mode: EngineMode = EngineMode.LOCAL,
    ): BatchResult = semaphore.withPermit {
        val results = translateText.translateMany(segments.map { it.text }, targetLang, pageLangHint, mode)
        val translations = HashMap<Int, String>()
        val missing = HashSet<String>()
        val failed = HashSet<Int>()
        segments.zip(results).forEach { (segment, result) ->
            when (result) {
                is TranslationResult.Translated -> translations[segment.id] = result.translation.translatedText
                is TranslationResult.ModelRequired -> { missing += result.languages; failed += segment.id }
                is TranslationResult.Failed -> failed += segment.id
                is TranslationResult.Skipped -> Unit
            }
        }
        BatchResult(translations, missing, failed)
    }
}
