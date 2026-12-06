package com.astar.reina.domain

import com.astar.reina.data.provider.TranslationProvider
import com.astar.reina.domain.model.CachedTranslation
import com.astar.reina.domain.model.ModelNotDownloadedException
import com.astar.reina.domain.model.ProviderId
import com.astar.reina.domain.model.Translation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class TranslateManualTextUseCaseTest {

    private class Detector(private val lang: String?) : LanguageDetector {
        val seen = mutableListOf<String>()
        override suspend fun detect(text: String): String? { seen += text; return lang }
    }

    private class NoCache : TranslationCache {
        override suspend fun getAll(keys: Collection<String>) = emptyMap<String, CachedTranslation>()
        override suspend fun putAll(entries: Collection<CachedTranslation>) = Unit
    }

    private class Provider(var error: Throwable? = null) : TranslationProvider {
        override val id = ProviderId.MLKIT
        override val maxCharsPerRequest = Int.MAX_VALUE
        val sources = mutableListOf<String?>()
        override suspend fun translate(text: String, sourceLang: String?, targetLang: String): Result<Translation> {
            sources += sourceLang
            error?.let { return Result.failure(it) }
            return Result.success(Translation(text, "<$text>", sourceLang!!, targetLang, id, false))
        }
    }

    private fun useCase(detector: Detector, provider: Provider) =
        TranslateManualTextUseCase(detector, TranslateTextUseCase(detector, NoCache(), provider))

    @Test fun keepsLineStructureAndUsesWholeTextLanguage() = runTest {
        val detector = Detector("en")
        val provider = Provider()
        val result = useCase(detector, provider)("Ingredients\n\n  2 cups flour\n250", "es")
        assertEquals(
            TranslateManualTextUseCase.Result.Translated("<Ingredients>\n\n  <2 cups flour>\n250", "en"),
            result,
        )
        assertEquals(listOf("en", "en"), provider.sources)
    }

    @Test fun spanishTextIsReportedAsSameLanguage() = runTest {
        val result = useCase(Detector("es"), Provider())("Hola, ¿cómo estás?", "es")
        assertEquals(TranslateManualTextUseCase.Result.SameLanguage, result)
    }

    @Test fun missingModelIsReported() = runTest {
        val result = useCase(Detector("ko"), Provider(ModelNotDownloadedException(setOf("ko"))))("안녕하세요", "es")
        assertEquals(TranslateManualTextUseCase.Result.ModelRequired(setOf("ko")), result)
    }

    @Test fun numbersOnlyIsUnknown() = runTest {
        assertEquals(TranslateManualTextUseCase.Result.UnknownLanguage, useCase(Detector("en"), Provider())("12 / 34", "es"))
    }
}
