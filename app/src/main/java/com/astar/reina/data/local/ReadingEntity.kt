package com.astar.reina.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** «Continuar leyendo»: última posición de desplazamiento de páginas leídas. */
@Entity(tableName = "reading", primaryKeys = ["url"])
data class ReadingEntity(
    val url: String,
    val title: String,
    /** Desplazamiento vertical en píxeles CSS. */
    val scrollY: Int,
    /** Fracción leída 0..1 (para la barra de progreso). */
    val progress: Float,
    val updatedAt: Long,
)

@Dao
interface ReadingDao {
    @Query("SELECT * FROM reading ORDER BY updatedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<ReadingEntity>>

    @Query("SELECT * FROM reading WHERE url = :url LIMIT 1")
    suspend fun find(url: String): ReadingEntity?

    @Upsert
    suspend fun upsert(entity: ReadingEntity)

    @Query("DELETE FROM reading WHERE url = :url")
    suspend fun delete(url: String)

    @Query("DELETE FROM reading WHERE url NOT IN (SELECT url FROM reading ORDER BY updatedAt DESC LIMIT :keep)")
    suspend fun trim(keep: Int)

    @Transaction
    suspend fun save(entity: ReadingEntity) {
        upsert(entity)
        trim(MAX_ENTRIES)
    }

    companion object {
        const val MAX_ENTRIES = 20
    }
}
