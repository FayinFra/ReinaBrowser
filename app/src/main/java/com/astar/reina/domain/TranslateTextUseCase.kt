package com.astar.reina.domain

import com.astar.reina.core.Hashing
import com.astar.reina.core.TextChunker
import com.astar.reina.core.TextNormalizer
import com.astar.reina.data.provider.TranslationProvider
import com.astar.reina.domain.model.CachedTranslation
import com.astar.reina.domain.model.CloudError
import com.astar.reina.domain.model.CloudException
import com.astar.reina.domain.model.EngineMode
import com.astar.reina.domain.model.ModelNotDownloadedException
import com.astar.reina.domain.model.ProviderId
import com.astar.reina.domain.model.SkipReason
import com.astar.reina.domain.model.Translation
import com.astar.reina.domain.model.TranslationResult
import com.astar.reina.domain.model.UnsupportedLanguageException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Orden obligatorio (CLAUDE.md): normalizar → detectar idioma → caché → motor → fallback → guardar.
 * [translateMany] aplica el mismo flujo a varios textos con una sola consulta a la caché.
 */
class TranslateTextUseCase(
    private val detector: LanguageDetector,
    private val cache: TranslationCache,
    private val localProvider: TranslationProvider,
    /** Proveedor en la nube activo y configurado. Null = solo local. */
    private val cloudProvider: () -> TranslationProvider? = { null },
    private val quota: QuotaGuard? = null,
) {
    suspend operator fun invoke(
        text: String,
        targetLang: String,
        sourceHint: String? = null,
        mode: EngineMode = EngineMode.LOCAL,
    ): TranslationResult = translateMany(listOf(text), targetLang, sourceHint, mode).single()

    suspend fun translateMany(
        texts: List<String>,
        targetLang: String,
        sourceHint: String? = null,
        mode: EngineMode = EngineMode.LOCAL,
    ): List<TranslationResult> {
        val target = baseLang(targetLang)
        val results = arrayOfNulls<TranslationResult>(texts.size)
        // Textos idénticos tras normalizar se procesan una sola vez.
        val indicesByText = LinkedHashMap<String, MutableList<Int>>()

        // 1. Normalizar
        texts.forEachIndexed { i, raw ->
            val normalized = TextNormalizer.normalize(raw)
            if (TextNormalizer.isTranslatable(normalized)) {
                indicesByText.getOrPut(normalized) { mutableListOf() }.add(i)
            } else {
                results[i] = TranslationResult.Skipped(SkipReason.NOT_TRANSLATABLE)
            }
        }
        fun fill(text: String, result: TranslationResult) {
            indicesByText[text]?.forEach { results[it] = result }
        }

        // 2. Detectar idioma (si no se puede, se usa la pista del idioma de la página)
        val sourceByText = LinkedHashMap<String, String>()
        for (text in indicesByText.keys) {
            val detected = detectLanguage(text, sourceHint)
            if (detected != null && detected.lowercase().endsWith("-latn")) {
                fill(text, TranslationResult.Skipped(SkipReason.UNSUPPORTED_LANGUAGE)) // romanizado
                continue
            }
            val source = (detected ?: sourceHint)?.let(::baseLang)
            when (source) {
                null -> fill(text, TranslationResult.Skipped(SkipReason.UNKNOWN_LANGUAGE))
                target -> fill(text, TranslationResult.Skipped(SkipReason.SAME_LANGUAGE))
                else -> sourceByText[text] = source
            }
        }

        // 3. Caché (en modo nube, un resultado local no cuenta como acierto)
        val keyByText = sourceByText.keys.associateWith { Hashing.translationKey(it, target) }
        val cached = if (keyByText.isEmpty()) emptyMap() else cache.getAll(keyByText.values)
        val misses = mutableListOf<String>()
        for ((text, key) in keyByText) {
            val hit = cached[key]
            if (hit != null && (mode == EngineMode.LOCAL || hit.provider != ProviderId.MLKIT)) {
                fill(
                    text,
                    TranslationResult.Translated(
                        Translation(text, hit.translatedText, hit.sourceLang, hit.targetLang, hit.provider, fromCache = true)
                    ),
                )
            } else {
                misses += text
            }
        }

        // 4–5. Motor + fallback
        val outcomes = coroutineScope {
            misses.map { text -> async { text to translateOne(text, sourceByText.getValue(text), target, mode) } }
                .awaitAll()
        }

        // 6. Guardar en caché
        val toStore = mutableListOf<CachedTranslation>()
        for ((text, outcome) in outcomes) {
            fill(text, outcome)
            if (outcome is TranslationResult.Translated) {
                val t = outcome.translation
                toStore += CachedTranslation(keyByText.getValue(text), t.translatedText, t.sourceLang, t.targetLang, t.provider)
            }
        }
        if (toStore.isNotEmpty()) cache.putAll(toStore)

        return results.map { checkNotNull(it) }
    }

    /**
     * Language ID falla con textos cortos ("Comic panel" → rumano). Reglas:
     * - Todo en hangul → coreano, sin consultar al detector.
     * - Texto corto con pista de idioma de la página (y sin choque de alfabeto) → la pista.
     * - Resto → detector, salvo que dé una lengua hermana de la pista (gl en una página en
     *   español): entonces la pista ([SimilarLanguages]).
     */
    private suspend fun detectLanguage(text: String, hint: String?): String? {
        val letters = text.filter { it.isLetter() }
        if (letters.isEmpty()) return null
        val hangul = letters.count { it in '\uAC00'..'\uD7A3' || it in '\u1100'..'\u11FF' || it in '\u3130'..'\u318F' }
        if (hangul == letters.length) return "ko"
        val baseHint = hint?.let(::baseLang)
        if (baseHint != null && letters.length < SHORT_TEXT_LETTERS) {
            val hintIsHangul = baseHint == "ko"
            if (hintIsHangul == (hangul > 0)) return baseHint
        }
        val detected = detector.detect(text) ?: return null
        return if (baseHint != null && SimilarLanguages.areSimilar(detected, baseHint)) baseHint else detected
    }

    private suspend fun translateOne(text: String, source: String, target: String, mode: EngineMode): TranslationResult {
        var cloudError: CloudError? = null
        if (mode == EngineMode.CLOUD) {
            val cloud = cloudProvider()
            if (cloud == null) {
                cloudError = CloudError.NOT_CONFIGURED
            } else {
                val result = translateCloud(cloud, text, source, target)
                result.getOrNull()?.let { return TranslationResult.Translated(it) }
                // Error/timeout/cuota → fallback a ML Kit
                cloudError = (result.exceptionOrNull() as? CloudException)?.error ?: CloudError.OTHER
            }
        }
        val result = localProvider.translate(text, source, target)
        result.getOrNull()?.let { return TranslationResult.Translated(it.copy(cloudError = cloudError)) }
        return when (val error = result.exceptionOrNull()) {
            is CancellationException -> throw error
            is ModelNotDownloadedException -> TranslationResult.ModelRequired(error.languages)
            is UnsupportedLanguageException -> TranslationResult.Skipped(SkipReason.UNSUPPORTED_LANGUAGE)
            else -> TranslationResult.Failed(error ?: IllegalStateException("Traducción vacía"))
        }
    }

    /** Fragmenta según el límite del proveedor y consulta la cuota antes de cada petición. */
    private suspend fun translateCloud(
        cloud: TranslationProvider,
        text: String,
        source: String,
        target: String,
    ): Result<Translation> {
        val out = StringBuilder()
        for (chunk in TextChunker.split(text, cloud.maxCharsPerRequest, cloud::requestSize)) {
            val core = chunk.trim()
            if (core.isEmpty()) { out.append(chunk); continue }
            if (quota != null && !quota.tryConsume(cloud.id, core.length)) {
                return Result.failure(CloudException(CloudError.QUOTA, "Cuota gratuita casi agotada"))
            }
            val translated = cloud.translate(core, source, target).getOrElse { e ->
                if (e is CancellationException) throw e
                return Result.failure(e)
            }
            out.append(chunk.takeWhile { it.isWhitespace() })
                .append(translated.translatedText.trim())
                .append(chunk.takeLastWhile { it.isWhitespace() })
        }
        return Result.success(Translation(text, out.toString().trim(), source, target, cloud.id, fromCache = false))
    }

    companion object {
        private const val SHORT_TEXT_LETTERS = 40

        /** "en-US" → "en", "ko_KR" → "ko". */
        fun baseLang(tag: String): String = tag.trim().lowercase().split('-', '_').first()
    }
}
