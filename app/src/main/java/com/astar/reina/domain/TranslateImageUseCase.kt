package com.astar.reina.domain

import com.astar.reina.core.Hashing
import com.astar.reina.data.image.ImageFormat
import com.astar.reina.domain.model.EngineMode
import com.astar.reina.domain.model.ImageOutcome
import com.astar.reina.domain.model.NoChangeReason
import com.astar.reina.domain.model.OcrScript
import com.astar.reina.domain.model.SkipReason
import com.astar.reina.domain.model.TranslatedRegion
import com.astar.reina.domain.model.TranslationResult
import kotlinx.coroutines.CancellationException

/** OCR → agrupar → traducir → renderizar, con caché de OCR y de imágenes renderizadas. */
class TranslateImageUseCase(
    private val ocrEngine: OcrEngine,
    private val ocrCache: OcrCache,
    private val translateText: TranslateTextUseCase,
    private val renderer: TranslatedImageRenderer,
    private val renderedStore: RenderedImageStore,
) {
    suspend operator fun invoke(
        bytes: ByteArray,
        targetLang: String,
        pageLangHint: String?,
        script: OcrScript,
        mode: EngineMode = EngineMode.LOCAL,
    ): ImageOutcome = try {
        run(bytes, targetLang, pageLangHint, script, mode)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ImageOutcome.Failed(e)
    } catch (e: OutOfMemoryError) {
        ImageOutcome.Failed(e)
    }

    private suspend fun run(
        bytes: ByteArray,
        targetLang: String,
        pageLangHint: String?,
        script: OcrScript,
        mode: EngineMode,
    ): ImageOutcome {
        if (ImageFormat.isSvg(bytes)) return ImageOutcome.NoChange(NoChangeReason.UNDECODABLE)
        if (ImageFormat.isAnimated(bytes)) return ImageOutcome.NoChange(NoChangeReason.ANIMATED)

        val imageHash = Hashing.sha256Hex(bytes)
        val renderKey = renderKey(imageHash, targetLang, mode)
        if (renderedStore.contains(renderKey)) return ImageOutcome.Rendered(renderKey)

        val ocrKey = "$imageHash:${script.name}"
        val ocr = ocrCache.get(ocrKey)
            ?: (ocrEngine.recognize(bytes, script) ?: return ImageOutcome.NoChange(NoChangeReason.UNDECODABLE))
                .also { ocrCache.put(ocrKey, it) }

        val regions = TextRegionPlanner.plan(ocr)
        if (regions.isEmpty()) return ImageOutcome.NoChange(NoChangeReason.NO_TEXT)

        val results = translateText.translateMany(regions.map { it.text }, targetLang, pageLangHint, mode)

        val missing = results.filterIsInstance<TranslationResult.ModelRequired>().flatMap { it.languages }.toSet()
        if (missing.isNotEmpty()) return ImageOutcome.ModelRequired(missing)

        val translated = regions.zip(results).mapNotNull { (region, result) ->
            (result as? TranslationResult.Translated)?.let { TranslatedRegion(region, it.translation.translatedText) }
        }
        if (translated.isEmpty()) {
            val allSame = results.all { it is TranslationResult.Skipped && it.reason == SkipReason.SAME_LANGUAGE }
            return if (allSame) ImageOutcome.NoChange(NoChangeReason.ALREADY_TARGET_LANGUAGE)
            else ImageOutcome.Failed(null)
        }

        val rendered = renderer.render(bytes, ocr, translated) ?: return ImageOutcome.Failed(null)
        renderedStore.put(renderKey, rendered)
        return ImageOutcome.Rendered(renderKey)
    }

    companion object {
        /** Subir al cambiar el algoritmo de dibujo para invalidar la caché de renderizado. */
        const val RENDER_VERSION = 6

        fun renderKey(imageHash: String, targetLang: String, mode: EngineMode): String =
            Hashing.sha256Hex("$imageHash|$targetLang|${mode.name}|v$RENDER_VERSION").take(40)
    }
}
