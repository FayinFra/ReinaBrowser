package com.astar.reina.data.local

import com.astar.reina.domain.model.HistoryItem
import com.astar.reina.domain.model.ReadingEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class HistoryRepository(private val dao: HistoryDao) {

    fun observe(query: String): Flow<List<HistoryItem>> =
        dao.observe(query.trim()).map { list -> list.map { it.toDomain() } }

    suspend fun addText(source: String, translated: String, sourceLang: String?) = dao.add(
        HistoryEntity(
            kind = KIND_TEXT, sourceText = source, translatedText = translated, sourceLang = sourceLang,
            imageKey = null, thumbnail = null, createdAt = System.currentTimeMillis(),
        )
    )

    suspend fun addImage(imageKey: String, thumbnail: ByteArray?) = dao.add(
        HistoryEntity(
            kind = KIND_IMAGE, sourceText = "", translatedText = "", sourceLang = null,
            imageKey = imageKey, thumbnail = thumbnail, createdAt = System.currentTimeMillis(),
        )
    )

    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun clear() = dao.clear()

    private fun HistoryEntity.toDomain() = HistoryItem(
        id = id,
        isImage = kind == KIND_IMAGE,
        sourceText = sourceText,
        translatedText = translatedText,
        sourceLang = sourceLang,
        imageKey = imageKey,
        thumbnail = thumbnail,
        createdAt = createdAt,
    )

    private companion object {
        const val KIND_TEXT = "TEXT"
        const val KIND_IMAGE = "IMAGE"
    }
}

class ReadingRepository(private val dao: ReadingDao) {

    val recent: Flow<List<ReadingEntry>> = dao.observeRecent(VISIBLE).map { list ->
        list.map { ReadingEntry(it.url, it.title, it.scrollY, it.progress, it.updatedAt) }
    }

    suspend fun save(url: String, title: String, scrollY: Int, progress: Float) =
        dao.save(ReadingEntity(url, title, scrollY, progress.coerceIn(0f, 1f), System.currentTimeMillis()))

    suspend fun find(url: String): ReadingEntry? =
        dao.find(url)?.let { ReadingEntry(it.url, it.title, it.scrollY, it.progress, it.updatedAt) }

    suspend fun delete(url: String) = dao.delete(url)

    private companion object {
        const val VISIBLE = 8
    }
}
