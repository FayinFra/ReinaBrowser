package com.astar.reina.data.local

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert

@Entity(tableName = "translation_cache", indices = [Index("lastUsedAt")])
data class TranslationCacheEntity(
    @PrimaryKey val key: String,
    val translated: String,
    val sourceLang: String,
    val targetLang: String,
    /** Motor que produjo la traducción (ProviderId.name). */
    val provider: String,
    val createdAt: Long,
    @ColumnInfo(defaultValue = "0") val lastUsedAt: Long,
)

@Dao
interface TranslationCacheDao {
    @Query("SELECT * FROM translation_cache WHERE `key` IN (:keys)")
    suspend fun getByKeys(keys: List<String>): List<TranslationCacheEntity>

    @Query("UPDATE translation_cache SET lastUsedAt = :now WHERE `key` IN (:keys)")
    suspend fun touch(keys: List<String>, now: Long)

    @Upsert
    suspend fun upsertAll(entities: List<TranslationCacheEntity>)

    @Query("SELECT COUNT(*) FROM translation_cache")
    suspend fun count(): Int

    @Query(
        "DELETE FROM translation_cache WHERE `key` IN " +
            "(SELECT `key` FROM translation_cache ORDER BY lastUsedAt ASC LIMIT :n)"
    )
    suspend fun deleteLeastRecentlyUsed(n: Int)
}
