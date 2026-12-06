package com.astar.reina.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert

/** Resultado de OCR por imagen (clave: hash de bytes + script). Evita repetir el OCR. */
@Entity(tableName = "ocr_cache", indices = [Index("lastUsedAt")])
data class OcrCacheEntity(
    @PrimaryKey val key: String,
    val width: Int,
    val height: Int,
    /** Bloques y líneas serializados en JSON (vacío = imagen sin texto). */
    val blocksJson: String,
    val createdAt: Long,
    val lastUsedAt: Long,
)

@Dao
interface OcrCacheDao {
    @Query("SELECT * FROM ocr_cache WHERE `key` = :key")
    suspend fun get(key: String): OcrCacheEntity?

    @Query("UPDATE ocr_cache SET lastUsedAt = :now WHERE `key` = :key")
    suspend fun touch(key: String, now: Long)

    @Upsert
    suspend fun upsert(entity: OcrCacheEntity)

    @Query("SELECT COUNT(*) FROM ocr_cache")
    suspend fun count(): Int

    @Query("DELETE FROM ocr_cache WHERE `key` IN (SELECT `key` FROM ocr_cache ORDER BY lastUsedAt ASC LIMIT :n)")
    suspend fun deleteLeastRecentlyUsed(n: Int)
}
