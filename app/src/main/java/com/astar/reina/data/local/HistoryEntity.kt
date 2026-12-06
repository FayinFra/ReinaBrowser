package com.astar.reina.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/** Traducción manual (texto seleccionado, texto o imagen compartidos). */
@Entity(tableName = "history", indices = [Index("createdAt")])
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** TEXT o IMAGE. */
    val kind: String,
    val sourceText: String,
    val translatedText: String,
    val sourceLang: String?,
    /** Clave de la imagen renderizada (caché LRU: puede haberse borrado). */
    val imageKey: String?,
    /** Miniatura WebP de la imagen traducida (≤ 256 px de ancho). */
    val thumbnail: ByteArray?,
    val createdAt: Long,
)

@Dao
interface HistoryDao {
    @Query(
        "SELECT * FROM history WHERE :query = '' OR sourceText LIKE '%' || :query || '%' " +
            "OR translatedText LIKE '%' || :query || '%' ORDER BY createdAt DESC LIMIT 500"
    )
    fun observe(query: String): Flow<List<HistoryEntity>>

    @Insert
    suspend fun insert(entity: HistoryEntity): Long

    @Query("DELETE FROM history WHERE kind = 'TEXT' AND sourceText = :sourceText")
    suspend fun deleteText(sourceText: String)

    @Query("DELETE FROM history WHERE kind = 'IMAGE' AND imageKey = :key")
    suspend fun deleteImage(key: String)

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM history")
    suspend fun clear()

    @Query("DELETE FROM history WHERE id NOT IN (SELECT id FROM history ORDER BY createdAt DESC LIMIT :keep)")
    suspend fun trim(keep: Int)

    /** Repetir una traducción la sube al principio en vez de duplicarla. */
    @Transaction
    suspend fun add(entity: HistoryEntity) {
        if (entity.kind == "IMAGE") entity.imageKey?.let { deleteImage(it) } else deleteText(entity.sourceText)
        insert(entity)
        trim(MAX_ENTRIES)
    }

    companion object {
        const val MAX_ENTRIES = 500
    }
}
