package com.astar.reina.domain

import com.astar.reina.data.provider.TranslationProvider
import com.astar.reina.domain.model.CachedTranslation
import com.astar.reina.domain.model.CloudError
import com.astar.reina.domain.model.CloudException
import com.astar.reina.domain.model.EngineMode
import com.astar.reina.domain.model.ProviderId
import com.astar.reina.domain.model.Translation
import com.astar.reina.domain.model.TranslationResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslateTextCloudTest {
    private object En : LanguageDetector { override suspend fun detect(text: String) = "en" }

    private class MemCache : TranslationCache {
        val store = HashMap<String, CachedTranslation>()
        override suspend fun getAll(keys: Collection<String>) = keys.mapNotNull { k -> store[k]?.let { k to it } }.toMap()
        override suspend fun putAll(entries: Collection<CachedTranslation>) { entries.forEach { store[it.key] = it } }
    }

    private class Fake(override val id: ProviderId, override val maxCharsPerRequest: Int = Int.MAX_VALUE) : TranslationProvider {
        val calls = mutableListOf<String>()
        var error: Throwable? = null
        override suspend fun translate(text: String, sourceLang: String?, targetLang: String): Result<Translation> {
            calls += text
            error?.let { return Result.failure(it) }
            return Result.success(Translation(text, "${id.name}($text)", sourceLang!!, targetLang, id, false))
        }
    }

    private class Store : QuotaStore {
        var used = 0L
        override suspend fun used(provider: ProviderId, period: String) = used
        override suspend fun add(provider: ProviderId, period: String, chars: Long) { used += chars }
    }

    @Test fun cloudChunksAndRejoins() = runTest {
        val cloud = Fake(ProviderId.MYMEMORY, maxCharsPerRequest = 25)
        val useCase = TranslateTextUseCase(En, MemCache(), Fake(ProviderId.MLKIT), { cloud })
        val r = useCase("First sentence here. Second sentence.", "es", mode = EngineMode.CLOUD) as TranslationResult.Translated
        assertEquals(listOf("First sentence here.", "Second sentence."), cloud.calls)
        assertEquals("MYMEMORY(First sentence here.) MYMEMORY(Second sentence.)", r.translation.translatedText)
        assertEquals(ProviderId.MYMEMORY, r.translation.provider)
    }

    @Test fun quotaExhaustedFallsBackToLocal() = runTest {
        val store = Store().apply { used = 4_495 }
        val guard = QuotaGuard(store, { QuotaGuard.freeTierLimit(it, false) })
        val cloud = Fake(ProviderId.MYMEMORY)
        val useCase = TranslateTextUseCase(En, MemCache(), Fake(ProviderId.MLKIT), { cloud }, guard)
        val r = useCase("Hello world", "es", mode = EngineMode.CLOUD) as TranslationResult.Translated
        assertTrue(cloud.calls.isEmpty())
        assertEquals(ProviderId.MLKIT, r.translation.provider)
        assertEquals(CloudError.QUOTA, r.translation.cloudError)
    }

    @Test fun cloudErrorFallsBackAndLocalCacheIsNotAHitInCloudMode() = runTest {
        val cache = MemCache()
        val cloud = Fake(ProviderId.AZURE).apply { error = CloudException(CloudError.NETWORK, "x") }
        val useCase = TranslateTextUseCase(En, cache, Fake(ProviderId.MLKIT), { cloud })
        val first = useCase("Hello", "es", mode = EngineMode.CLOUD) as TranslationResult.Translated
        assertEquals(CloudError.NETWORK, first.translation.cloudError)

        cloud.error = null
        val second = useCase("Hello", "es", mode = EngineMode.CLOUD) as TranslationResult.Translated
        assertEquals(ProviderId.AZURE, second.translation.provider)
        assertNull(second.translation.cloudError)
        // Y ahora la caché guarda la versión de la nube, que sirve también en modo local.
        val local = useCase("Hello", "es") as TranslationResult.Translated
        assertTrue(local.translation.fromCache)
        assertEquals("AZURE(Hello)", local.translation.translatedText)
    }

    @Test fun missingProviderIsReported() = runTest {
        val useCase = TranslateTextUseCase(En, MemCache(), Fake(ProviderId.MLKIT))
        val r = useCase("Hello", "es", mode = EngineMode.CLOUD) as TranslationResult.Translated
        assertEquals(CloudError.NOT_CONFIGURED, r.translation.cloudError)
    }
}
