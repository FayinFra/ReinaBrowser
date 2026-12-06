package com.astar.reina.data.local

import com.astar.reina.domain.TranslationCache
import com.astar.reina.domain.model.CachedTranslation
import com.astar.reina.domain.model.ProviderId

class RoomTranslationCache(
    private val dao: TranslationCacheDao,
    private val clock: () -> Long = System::currentTimeMillis,
) : TranslationCache {

    override suspend fun getAll(keys: Collection<String>): Map<String, CachedTranslation> {
        if (keys.isEmpty()) return emptyMap()
        val result = HashMap<String, CachedTranslation>()
        keys.distinct().chunked(MAX_SQL_ARGS).forEach { chunk ->
            val rows = dao.getByKeys(chunk)
            if (rows.isNotEmpty()) dao.touch(rows.map { it.key }, clock())
            rows.forEach { row ->
                val provider = runCatching { ProviderId.valueOf(row.provider) }.getOrNull() ?: return@forEach
                result[row.key] = CachedTranslation(row.key, row.translated, row.sourceLang, row.targetLang, provider)
            }
        }
        return result
    }

    override suspend fun putAll(entries: Collection<CachedTranslation>) {
        if (entries.isEmpty()) return
        val now = clock()
        dao.upsertAll(
            entries.map {
                TranslationCacheEntity(it.key, it.translatedText, it.sourceLang, it.targetLang, it.provider.name, now, now)
            }
        )
    }

    /** Limpieza LRU: se ejecuta al abrir la app, sin servicios en segundo plano. */
    suspend fun trim(maxRows: Int = MAX_ROWS) {
        val excess = dao.count() - maxRows
        if (excess > 0) dao.deleteLeastRecentlyUsed(excess + maxRows / 10)
    }

    private companion object {
        const val MAX_SQL_ARGS = 500
        const val MAX_ROWS = 50_000
    }
}
