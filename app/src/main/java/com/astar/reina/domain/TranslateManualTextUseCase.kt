package com.astar.reina.domain

import com.astar.reina.domain.model.CloudError
import com.astar.reina.domain.model.EngineMode
import com.astar.reina.domain.model.ProviderId
import com.astar.reina.domain.model.SkipReason
import com.astar.reina.domain.model.TranslationResult

/**
 * Traducción de texto elegido por el usuario (selección o texto compartido).
 * Se traduce línea por línea para conservar la estructura (listas, párrafos), y el idioma
 * se detecta una vez sobre todo el texto para que las líneas cortas no se confundan.
 */
class TranslateManualTextUseCase(
    private val detector: LanguageDetector,
    private val translateText: TranslateTextUseCase,
) {
    sealed interface Result {
        data class Translated(
            val text: String,
            val sourceLang: String?,
            val provider: ProviderId = ProviderId.MLKIT,
            /** Se pidió la nube y no se pudo usar (se tradujo en el teléfono). */
            val cloudError: CloudError? = null,
        ) : Result
        data class ModelRequired(val languages: Set<String>) : Result
        data object SameLanguage : Result
        data object UnknownLanguage : Result
        data object Failed : Result
    }

    suspend operator fun invoke(text: String, targetLang: String, mode: EngineMode = EngineMode.LOCAL): Result {
        val input = text.take(MAX_CHARS)
        val lines = input.split('\n')
        val translatable = lines.withIndex().filter { (_, line) -> line.any { it.isLetter() } }
        if (translatable.isEmpty()) return Result.UnknownLanguage

        val whole = detector.detect(translatable.joinToString("\n") { it.value })
            ?.takeUnless { it.endsWith("-Latn", ignoreCase = true) }
            ?.let(TranslateTextUseCase::baseLang)
        if (whole == TranslateTextUseCase.baseLang(targetLang)) return Result.SameLanguage

        val results = translateText.translateMany(translatable.map { it.value }, targetLang, sourceHint = whole, mode = mode)

        val missing = results.filterIsInstance<TranslationResult.ModelRequired>().flatMap { it.languages }.toSet()
        if (missing.isNotEmpty()) return Result.ModelRequired(missing)

        val translatedCount = results.count { it is TranslationResult.Translated }
        if (translatedCount == 0) {
            val reasons = results.mapNotNull { (it as? TranslationResult.Skipped)?.reason }
            return when {
                reasons.size == results.size && reasons.all { it == SkipReason.SAME_LANGUAGE } -> Result.SameLanguage
                reasons.size == results.size -> Result.UnknownLanguage
                else -> Result.Failed
            }
        }

        val out = lines.toMutableList()
        var source = whole
        var provider = ProviderId.MLKIT
        var cloudError: CloudError? = null
        translatable.zip(results).forEach { (line, result) ->
            if (result is TranslationResult.Translated) {
                val indent = line.value.takeWhile { it.isWhitespace() }
                out[line.index] = indent + result.translation.translatedText
                if (source == null) source = result.translation.sourceLang
                if (result.translation.provider != ProviderId.MLKIT) provider = result.translation.provider
                if (cloudError == null) cloudError = result.translation.cloudError
            }
        }
        return Result.Translated(out.joinToString("\n"), source, provider, cloudError.takeIf { provider == ProviderId.MLKIT })
    }

    companion object {
        /** Límite de una selección; protege memoria y cuotas futuras de la nube. */
        const val MAX_CHARS = 5_000
    }
}
