package com.astar.reina.data.local

import com.astar.reina.domain.model.Bookmark
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class BookmarkRepository(private val dao: BookmarkDao) {

    val bookmarks: Flow<List<Bookmark>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun add(title: String, url: String, iconPng: ByteArray? = null): Boolean {
        val entity = BookmarkEntity(
            title = title.ifBlank { url },
            url = url,
            iconPng = iconPng,
            position = dao.maxPosition() + 1,
            createdAt = System.currentTimeMillis(),
        )
        return dao.insert(entity) != -1L
    }

    suspend fun update(id: Long, title: String, url: String) = dao.updateTitleAndUrl(id, title.ifBlank { url }, url)

    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun deleteByUrl(url: String) = dao.deleteByUrl(url)

    suspend fun updateIcon(url: String, png: ByteArray) = dao.updateIcon(url, png)

    /** Mueve un favorito [delta] posiciones (−1 = antes, +1 = después). */
    suspend fun move(id: Long, delta: Int) {
        val ids = dao.getAll().map { it.id }.toMutableList()
        val from = ids.indexOf(id)
        if (from < 0) return
        val to = (from + delta).coerceIn(0, ids.lastIndex)
        if (from == to) return
        ids.add(to, ids.removeAt(from))
        dao.reorder(ids)
    }

    suspend fun backup(): List<BackupBookmark> = dao.getAll().map { BackupBookmark(it.title, it.url, it.iconPng) }

    /** Añade al final los que faltan, en su orden; los que ya están no se tocan. Devuelve cuántos añadió. */
    suspend fun restore(items: List<BackupBookmark>): Int = items.count { add(it.title, it.url, it.iconPng) }

    private fun BookmarkEntity.toDomain() = Bookmark(id, title, url, iconPng, position)
}
