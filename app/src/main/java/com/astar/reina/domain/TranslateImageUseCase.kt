package com.astar.reina.domain

import com.astar.reina.core.Hashing
import com.astar.reina.data.image.ImageFormat
import com.astar.reina.domain.model.Box
import com.astar.reina.domain.model.EngineMode
import com.astar.reina.domain.model.ImageOutcome
import com.astar.reina.domain.model.ImagePatch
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
    /** Globos cortados entre imágenes apiladas; null = cada imagen por separado. */
    private val seams: SeamTranslator? = null,
) {
    /** [above] y [below]: imágenes pegadas por arriba y por abajo, si las hay (webtoons). */
    suspend operator fun invoke(
        bytes: ByteArray,
        targetLang: String,
        pageLangHint: String?,
        script: OcrScript,
        mode: EngineMode = EngineMode.LOCAL,
        above: ByteArray? = null,
        below: ByteArray? = null,
    ): ImageOutcome = try {
        run(bytes, targetLang, pageLangHint, script, mode, above?.takeIf(::isStill), below?.takeIf(::isStill))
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
        above: ByteArray?,
        below: ByteArray?,
    ): ImageOutcome {
        if (ImageFormat.isSvg(bytes)) return ImageOutcome.NoChange(NoChangeReason.UNDECODABLE)
        if (ImageFormat.isAnimated(bytes)) return ImageOutcome.NoChange(NoChangeReason.ANIMATED)

        val imageHash = Hashing.sha256Hex(bytes)
        val stitched = seams != null && (above != null || below != null)
        val seamKey = if (!stitched) null else renderKey(
            "$imageHash|${above?.let(Hashing::sha256Hex)}|${below?.let(Hashing::sha256Hex)}", targetLang, mode,
        )
        if (seamKey != null && renderedStore.contains(seamKey)) return ImageOutcome.Rendered(seamKey)
        val top = above?.let { seams?.translate(it, bytes, targetLang, pageLangHint, script, mode) }
        val bottom = below?.let { seams?.translate(bytes, it, targetLang, pageLangHint, script, mode) }
        listOf(top, bottom).filterIsInstance<SeamResult.ModelRequired>().firstOrNull()
            ?.let { return ImageOutcome.ModelRequired(it.languages) }
        val topSeam = top as? SeamResult.Translated
        val bottomSeam = bottom as? SeamResult.Translated

        // Sin texto cortado, la imagen es la misma que sin vecinas: comparte su resultado guardado.
        val renderKey = seamKey.takeIf { topSeam != null || bottomSeam != null } ?: renderKey(imageHash, targetLang, mode)
        if (renderedStore.contains(renderKey)) return ImageOutcome.Rendered(renderKey)

        val ocrKey = "$imageHash:${script.name}"
        val ownOcr = ocrCache.get(ocrKey)
            ?: (ocrEngine.recognize(bytes, script) ?: return ImageOutcome.NoChange(NoChangeReason.UNDECODABLE))
                .also { ocrCache.put(ocrKey, it) }

        // Lo que ya tradujo la unión llega dibujado en una franja; aquí solo queda el resto.
        val patches = ArrayList<ImagePatch>()
        val seamBoxes = ArrayList<Box>()
        topSeam?.let { s ->
            patches += ImagePatch(s.strip, from = s.upperBand, height = s.lowerBand, top = 0)
            seamBoxes += s.boxes.map { it.offset(0, -s.upperBand) }
        }
        bottomSeam?.let { s ->
            val offset = ownOcr.height - s.upperBand
            patches += ImagePatch(s.strip, from = 0, height = s.upperBand, top = offset)
            seamBoxes += s.boxes.map { it.offset(0, offset) }
        }
        val boxes = seamBoxes.map { it.clampTo(ownOcr.width, ownOcr.height) }
        val ocr = SeamRules.without(ownOcr, boxes)

        val regions = TextRegionPlanner.plan(ocr)
        if (regions.isEmpty() && patches.isEmpty()) return ImageOutcome.NoChange(NoChangeReason.NO_TEXT)

        val results = translateText.translateMany(regions.map { it.text }, targetLang, pageLangHint, mode)

        val missing = results.filterIsInstance<TranslationResult.ModelRequired>().flatMap { it.languages }.toSet()
        if (missing.isNotEmpty()) return ImageOutcome.ModelRequired(missing)

        val translated = regions.zip(results).mapNotNull { (region, result) ->
            (result as? TranslationResult.Translated)?.let { TranslatedRegion(region, it.translation.translatedText) }
        }
        if (translated.isEmpty() && patches.isEmpty()) {
            val allSame = results.all { it is TranslationResult.Skipped && it.reason == SkipReason.SAME_LANGUAGE }
            return if (allSame) ImageOutcome.NoChange(NoChangeReason.ALREADY_TARGET_LANGUAGE)
            else ImageOutcome.Failed(null)
        }

        val rendered = renderer.render(bytes, SeamRules.withObstacles(ocr, boxes), translated, patches) ?: return ImageOutcome.Failed(null)
        renderedStore.put(renderKey, rendered)
        return ImageOutcome.Rendered(renderKey)
    }

    private fun isStill(bytes: ByteArray) = !ImageFormat.isSvg(bytes) && !ImageFormat.isAnimated(bytes)

    companion object {
        /** Subir al cambiar el algoritmo de dibujo para invalidar la caché de renderizado. */
        const val RENDER_VERSION = 6

        fun renderKey(imageHash: String, targetLang: String, mode: EngineMode): String =
            Hashing.sha256Hex("$imageHash|$targetLang|${mode.name}|v$RENDER_VERSION").take(40)
    }
}
