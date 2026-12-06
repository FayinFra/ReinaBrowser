package com.astar.reina.domain

import com.astar.reina.data.provider.TranslationProvider
import com.astar.reina.domain.model.CachedTranslation
import com.astar.reina.domain.model.EngineMode
import com.astar.reina.domain.model.ModelNotDownloadedException
import com.astar.reina.domain.model.ProviderId
import com.astar.reina.domain.model.SkipReason
import com.astar.reina.domain.model.Translation
import com.astar.reina.domain.model.TranslationResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslateTextUseCaseTest {

    private class FakeDetector(private val map: Map<String, String?> = emptyMap(), private val default: String? = "en") : LanguageDetector {
        override suspend fun detect(text: String) = if (map.containsKey(text)) map[text] else default
    }

    private class FakeCache : TranslationCache {
        val store = HashMap<String, CachedTranslation>()
        var lookups = 0
        override suspend fun getAll(keys: Collection<String>): Map<String, CachedTranslation> {
            lookups++
            return keys.mapNotNull { k -> store[k]?.let { k to it } }.toMap()
        }
        override suspend fun putAll(entries: Collection<CachedTranslation>) {
            entries.forEach { store[it.key] = it }
        }
    }

    private class FakeProvider(
        override val id: ProviderId = ProviderId.MLKIT,
        var error: Throwable? = null,
    ) : TranslationProvider {
        override val maxCharsPerRequest = Int.MAX_VALUE
        val calls = mutableListOf<String>()
        override suspend fun translate(text: String, sourceLang: String?, targetLang: String): Result<Translation> {
            calls += text
            error?.let { return Result.failure(it) }
            return Result.success(Translation(text, "[$targetLang] $text", sourceLang!!, targetLang, id, false))
        }
    }

    @Test fun translatesNormalizesAndCaches() = runTest {
        val cache = FakeCache()
        val provider = FakeProvider()
        val useCase = TranslateTextUseCase(FakeDetector(), cache, provider)

        val first = useCase("  Hello   world ", "es") as TranslationResult.Translated
        assertEquals("[es] Hello world", first.translation.translatedText)
        assertEquals(false, first.translation.fromCache)

        val second = useCase("Hello world", "es") as TranslationResult.Translated
        assertTrue(second.translation.fromCache)
        assertEquals(1, provider.calls.size)
    }

    @Test fun skipsSameLanguageAndNonText() = runTest {
        val provider = FakeProvider()
        val useCase = TranslateTextUseCase(FakeDetector(default = "es"), FakeCache(), provider)
        assertEquals(TranslationResult.Skipped(SkipReason.SAME_LANGUAGE), useCase("Hola", "es"))
        assertEquals(TranslationResult.Skipped(SkipReason.NOT_TRANSLATABLE), useCase("123 %", "es"))
        assertTrue(provider.calls.isEmpty())
    }

    @Test fun usesHintWhenDetectionFails() = runTest {
        val provider = FakeProvider()
        val useCase = TranslateTextUseCase(FakeDetector(default = null), FakeCache(), provider)
        assertEquals(TranslationResult.Skipped(SkipReason.UNKNOWN_LANGUAGE), useCase("OK", "es"))
        val r = useCase("OK", "es", sourceHint = "ko-KR") as TranslationResult.Translated
        assertEquals("ko", r.translation.sourceLang)
    }

    @Test fun shortTextTrustsPageLanguageAndHangulIsKorean() = runTest {
        val provider = FakeProvider()
        // El detector se equivoca con textos cortos (caso real: "Comic panel" → rumano).
        val useCase = TranslateTextUseCase(FakeDetector(default = "ro"), FakeCache(), provider)
        val en = useCase("Comic panel", "es", sourceHint = "en") as TranslationResult.Translated
        assertEquals("en", en.translation.sourceLang)
        val ko = useCase("기다려!", "es", sourceHint = "en") as TranslationResult.Translated
        assertEquals("ko", ko.translation.sourceLang)
        val long = useCase("This is a much longer sentence that the detector can judge.", "es", sourceHint = "en")
            as TranslationResult.Translated
        assertEquals("ro", long.translation.sourceLang)
    }

    @Test fun longTextDetectedAsSisterLanguageUsesPageLanguage() = runTest {
        val provider = FakeProvider()
        // Caso real: texto en español detectado como gallego → pedía el modelo de gallego.
        val useCase = TranslateTextUseCase(FakeDetector(default = "gl"), FakeCache(), provider)
        val long = "Se muestran resultados de búsqueda para la consulta que escribiste antes."
        assertEquals(TranslationResult.Skipped(SkipReason.SAME_LANGUAGE), useCase(long, "es", sourceHint = "es"))
        assertTrue(provider.calls.isEmpty())
        // Sin pista, o con una pista de otra familia, se respeta la detección.
        assertEquals("gl", (useCase(long, "es") as TranslationResult.Translated).translation.sourceLang)
        assertEquals("gl", (useCase(long, "es", sourceHint = "en") as TranslationResult.Translated).translation.sourceLang)
    }

    @Test fun reportsMissingModel() = runTest {
        val provider = FakeProvider(error = ModelNotDownloadedException(setOf("ko")))
        val cache = FakeCache()
        val useCase = TranslateTextUseCase(FakeDetector(default = "ko"), cache, provider)
        assertEquals(TranslationResult.ModelRequired(setOf("ko")), useCase("안녕하세요", "es"))
        assertTrue(cache.store.isEmpty())
    }

    @Test fun batchDedupesAndUsesOneCacheLookup() = runTest {
        val cache = FakeCache()
        val provider = FakeProvider()
        val useCase = TranslateTextUseCase(FakeDetector(), cache, provider)
        val results = useCase.translateMany(listOf("Cup", " Cup ", "Salt", "42"), "es")
        assertEquals(4, results.size)
        assertEquals(listOf("Cup", "Salt"), provider.calls)
        assertEquals(1, cache.lookups)
        assertTrue(results[3] is TranslationResult.Skipped)
    }

    @Test fun cloudModeIgnoresLocalCacheAndFallsBack() = runTest {
        val cache = FakeCache()
        val local = FakeProvider()
        val cloud = FakeProvider(id = ProviderId.AZURE, error = RuntimeException("quota"))
        val useCase = TranslateTextUseCase(FakeDetector(), cache, local, { cloud })
        useCase("Bread", "es") // queda en caché como MLKIT
        val r = useCase("Bread", "es", mode = EngineMode.CLOUD) as TranslationResult.Translated
        assertEquals(1, cloud.calls.size) // el acierto local no cuenta en modo nube
        assertEquals(ProviderId.MLKIT, r.translation.provider) // fallback a ML Kit
        assertEquals(2, local.calls.size)
    }

    @Test fun batchUseCaseMapsIds() = runTest {
        val batch = TranslateBatchUseCase(TranslateTextUseCase(FakeDetector(), FakeCache(), FakeProvider()))
        val result = batch(listOf(Segment(7, "Hi"), Segment(9, "%")), "es", null)
        assertEquals(mapOf(7 to "[es] Hi"), result.translations)
        assertTrue(result.failedIds.isEmpty())
    }
}
