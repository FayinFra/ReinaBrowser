package com.astar.reina.data.langid

import com.astar.reina.domain.LanguageDetector
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.languageid.LanguageIdentifier
import kotlinx.coroutines.tasks.await

class MlKitLanguageIdentifier : LanguageDetector {
    private val client = LanguageIdentification.getClient(
        LanguageIdentificationOptions.Builder().setConfidenceThreshold(CONFIDENCE).build()
    )

    override suspend fun detect(text: String): String? {
        val sample = if (text.length > MAX_SAMPLE) text.take(MAX_SAMPLE) else text
        val tag = runCatching { client.identifyLanguage(sample).await() }.getOrNull()
        return tag?.takeUnless { it == LanguageIdentifier.UNDETERMINED_LANGUAGE_TAG }
    }

    fun close() = client.close()

    private companion object {
        const val CONFIDENCE = 0.5f
        const val MAX_SAMPLE = 1000
    }
}
