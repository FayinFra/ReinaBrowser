package com.astar.reina.data.provider

import com.astar.reina.domain.model.ModelNotDownloadedException
import com.astar.reina.domain.model.ProviderId
import com.astar.reina.domain.model.Translation
import com.astar.reina.domain.model.UnsupportedLanguageException
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation as MlKitTranslation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.tasks.await
import java.util.concurrent.ConcurrentHashMap

/** Motor local: ML Kit On-Device Translation. $0, ilimitado, offline. */
class MlKitProvider(private val models: ModelManager) : TranslationProvider {
    override val id = ProviderId.MLKIT
    override val maxCharsPerRequest = Int.MAX_VALUE

    private val translators = ConcurrentHashMap<Pair<String, String>, Translator>()
    private val semaphore = Semaphore(MAX_CONCURRENT)

    override suspend fun translate(text: String, sourceLang: String?, targetLang: String): Result<Translation> {
        val source = sourceLang?.let { TranslateLanguage.fromLanguageTag(it) }
            ?: return Result.failure(UnsupportedLanguageException(sourceLang ?: "und"))
        val target = TranslateLanguage.fromLanguageTag(targetLang)
            ?: return Result.failure(UnsupportedLanguageException(targetLang))

        val missing = models.missing(setOf(source, target))
        if (missing.isNotEmpty()) return Result.failure(ModelNotDownloadedException(missing))

        return try {
            val translator = translators.getOrPut(source to target) {
                MlKitTranslation.getClient(
                    TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(target).build()
                )
            }
            val translated = semaphore.withPermit { translator.translate(text).await() }
            Result.success(Translation(text, translated, source, target, id, fromCache = false))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun close() {
        translators.values.forEach { it.close() }
        translators.clear()
    }

    private companion object {
        const val MAX_CONCURRENT = 2
    }
}
