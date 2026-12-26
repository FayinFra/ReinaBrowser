package com.astar.reina.domain

import com.astar.reina.data.provider.TranslationProvider
import com.astar.reina.domain.model.Box
import com.astar.reina.domain.model.CachedTranslation
import com.astar.reina.domain.model.ImageOutcome
import com.astar.reina.domain.model.ImagePatch
import com.astar.reina.domain.model.ModelNotDownloadedException
import com.astar.reina.domain.model.NoChangeReason
import com.astar.reina.domain.model.OcrBlock
import com.astar.reina.domain.model.OcrLine
import com.astar.reina.domain.model.OcrResult
import com.astar.reina.domain.model.OcrScript
import com.astar.reina.domain.model.ProviderId
import com.astar.reina.domain.model.Translation
import com.astar.reina.domain.model.TranslatedRegion
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslateImageUseCaseTest {
    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1, 2, 3, 4, 5, 6, 7)

    private class FakeOcr(var result: OcrResult?) : OcrEngine {
        var calls = 0
        override suspend fun recognize(bytes: ByteArray, script: OcrScript): OcrResult? { calls++; return result }
    }

    private class MapOcrCache : OcrCache {
        val map = HashMap<String, OcrResult>()
        override suspend fun get(key: String) = map[key]
        override suspend fun put(key: String, result: OcrResult) { map[key] = result }
    }

    private class FakeRenderer : TranslatedImageRenderer {
        var last: List<TranslatedRegion> = emptyList()
        var patches: List<ImagePatch> = emptyList()
        val translated = ArrayList<String>()
        override suspend fun render(
            bytes: ByteArray, ocr: OcrResult, regions: List<TranslatedRegion>, patches: List<ImagePatch>, lossless: Boolean,
        ): ByteArray {
            last = regions
            this.patches = patches
            translated += regions.map { it.translated }
            return byteArrayOf(9)
        }
    }

    private class MemStore : RenderedImageStore {
        val map = HashMap<String, ByteArray>()
        override fun contains(key: String) = key in map
        override fun put(key: String, bytes: ByteArray) { map[key] = bytes }
    }

    private class Detector(private val lang: String) : LanguageDetector {
        override suspend fun detect(text: String) = lang
    }

    private class NoCache : TranslationCache {
        override suspend fun getAll(keys: Collection<String>) = emptyMap<String, CachedTranslation>()
        override suspend fun putAll(entries: Collection<CachedTranslation>) = Unit
    }

    private class Provider(var error: Throwable? = null) : TranslationProvider {
        override val id = ProviderId.MLKIT
        override val maxCharsPerRequest = Int.MAX_VALUE
        override suspend fun translate(text: String, sourceLang: String?, targetLang: String): Result<Translation> =
            error?.let { Result.failure(it) } ?: Result.success(Translation(text, "ES:$text", sourceLang!!, targetLang, id, false))
    }

    private val bubble = OcrResult(
        400, 400,
        listOf(OcrBlock("Hello\nthere friend", Box(10, 10, 200, 60), listOf(
            OcrLine("Hello", Box(10, 10, 200, 30)), OcrLine("there friend", Box(10, 32, 200, 60)),
        ))),
    )

    private fun useCase(ocr: FakeOcr, lang: String = "en", provider: Provider = Provider(),
                        cache: MapOcrCache = MapOcrCache(), renderer: FakeRenderer = FakeRenderer(), store: MemStore = MemStore()) =
        TranslateImageUseCase(ocr, cache, TranslateTextUseCase(Detector(lang), NoCache(), provider), renderer, store)

    @Test fun rendersAndCachesOcrAndOutput() = runTest {
        val ocr = FakeOcr(bubble)
        val renderer = FakeRenderer()
        val store = MemStore()
        val uc = useCase(ocr, renderer = renderer, store = store)

        val first = uc(jpeg, "es", "en", OcrScript.LATIN)
        assertTrue(first is ImageOutcome.Rendered)
        assertEquals("ES:Hello there friend", renderer.last.single().translated)

        val second = uc(jpeg, "es", "en", OcrScript.LATIN)
        assertEquals(first, second)
        assertEquals(1, ocr.calls)
        assertEquals(1, store.map.size)
    }

    // ---- Globo cortado entre dos imágenes de 1000 px: franja de 400 + 400, corte en y = 400. ----

    private val upper = jpeg + 21
    private val lower = jpeg + 22
    private val strip = byteArrayOf(77)

    private fun line(text: String, top: Int, bottom: Int) =
        OcrBlock(text, Box(200, top, 360, bottom), listOf(OcrLine(text, Box(200, top, 360, bottom))))

    private class OcrByImage(private val results: Map<Int, OcrResult>) : OcrEngine {
        val calls = ArrayList<Int>()
        override suspend fun recognize(bytes: ByteArray, script: OcrScript): OcrResult? {
            calls += bytes.last().toInt()
            return results[bytes.last().toInt()]
        }
    }

    private fun seamUseCase(ocr: OcrEngine, renderer: FakeRenderer, store: MemStore = MemStore(), stitch: Boolean = true): TranslateImageUseCase {
        val cache = MapOcrCache()
        val text = TranslateTextUseCase(Detector("en"), NoCache(), Provider())
        val stitcher = object : SeamStitcher {
            override suspend fun stitch(upper: ByteArray, lower: ByteArray) = if (stitch) Seam(strip, 400, 400) else null
        }
        return TranslateImageUseCase(ocr, cache, text, renderer, store, SeamTranslator(stitcher, ocr, cache, text, renderer))
    }

    @Test fun bubbleCutBetweenImagesIsTranslatedOnceAndShared() = runTest {
        val ocr = OcrByImage(mapOf(
            // La de arriba lee mal las letras cortadas; la de abajo solo ve la segunda línea.
            21 to OcrResult(690, 1000, listOf(line("Thank you", 100, 120), line("YUU SHUULU", 990, 1000))),
            22 to OcrResult(690, 1000, listOf(line("HEAD HOME.", 24, 44))),
            77 to OcrResult(690, 800, listOf(line("YOU SHOULD", 392, 412), line("HEAD HOME.", 424, 444))),
        ))
        val renderer = FakeRenderer()
        val uc = seamUseCase(ocr, renderer)

        assertTrue(uc(upper, "es", "en", OcrScript.LATIN, below = lower) is ImageOutcome.Rendered)
        assertEquals(listOf("ES:Thank you"), renderer.last.map { it.translated })
        renderer.patches.single().let { assertEquals(listOf(0, 400, 600), listOf(it.from, it.height, it.top)) }

        assertTrue(uc(lower, "es", "en", OcrScript.LATIN, above = upper) is ImageOutcome.Rendered)
        assertEquals(emptyList<TranslatedRegion>(), renderer.last)
        renderer.patches.single().let { assertEquals(listOf(400, 400, 0), listOf(it.from, it.height, it.top)) }

        assertEquals(1, renderer.translated.count { it == "ES:YOU SHOULD HEAD HOME." })
        assertEquals(1, ocr.calls.count { it == 77 })
    }

    @Test fun neighborWithoutCutTextSharesThePlainResult() = runTest {
        val ocr = OcrByImage(mapOf(
            21 to OcrResult(690, 1000, listOf(line("Thank you", 700, 720))),
            // En la franja el texto queda entero dentro de la de arriba: no cruza.
            77 to OcrResult(690, 800, listOf(line("Thank you", 100, 120))),
        ))
        val store = MemStore()
        val uc = seamUseCase(ocr, FakeRenderer(), store)
        val plain = uc(upper, "es", "en", OcrScript.LATIN)
        assertEquals(plain, uc(upper, "es", "en", OcrScript.LATIN, below = lower))
        assertEquals(1, store.map.size)
    }

    @Test fun neighborThatCannotBeStitchedIsIgnored() = runTest {
        val ocr = OcrByImage(mapOf(21 to OcrResult(690, 1000, listOf(line("Thank you", 100, 120)))))
        val renderer = FakeRenderer()
        assertTrue(seamUseCase(ocr, renderer, stitch = false)(upper, "es", "en", OcrScript.LATIN, below = lower) is ImageOutcome.Rendered)
        assertEquals(emptyList<ImagePatch>(), renderer.patches)
        assertEquals(listOf(21), ocr.calls)
    }

    @Test fun noTextAndSameLanguageLeaveImageAlone() = runTest {
        assertEquals(
            ImageOutcome.NoChange(NoChangeReason.NO_TEXT),
            useCase(FakeOcr(OcrResult(10, 10, emptyList())))(jpeg, "es", null, OcrScript.KOREAN),
        )
        assertEquals(
            ImageOutcome.NoChange(NoChangeReason.ALREADY_TARGET_LANGUAGE),
            useCase(FakeOcr(bubble), lang = "es")(jpeg, "es", null, OcrScript.LATIN),
        )
    }

    @Test fun reportsMissingModel() = runTest {
        val outcome = useCase(FakeOcr(bubble), lang = "ko", provider = Provider(ModelNotDownloadedException(setOf("ko"))))(
            jpeg, "es", "ko", OcrScript.KOREAN,
        )
        assertEquals(ImageOutcome.ModelRequired(setOf("ko")), outcome)
    }

    @Test fun skipsAnimatedGif() = runTest {
        val gif = "GIF89a".toByteArray() + byteArrayOf(1, 0, 1, 0, 0, 0, 0) +
            ByteArray(2) { 0 }.let { byteArrayOf() } +
            listOf(1, 2).flatMap { listOf(0x2C, 0, 0, 0, 0, 1, 0, 1, 0, 0, 2, 2, 0x44, 1, 0) }.map { it.toByte() } +
            byteArrayOf(0x3B)
        val ocr = FakeOcr(bubble)
        assertEquals(ImageOutcome.NoChange(NoChangeReason.ANIMATED), useCase(ocr)(gif, "es", null, OcrScript.LATIN))
        assertEquals(0, ocr.calls)
    }
}
