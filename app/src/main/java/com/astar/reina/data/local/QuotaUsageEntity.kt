package com.astar.reina.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.astar.reina.domain.QuotaStore
import com.astar.reina.domain.model.ProviderId

/** Caracteres enviados a cada proveedor por periodo ("2026-12-01" o "2026-12"). */
@Entity(tableName = "quota_usage", primaryKeys = ["provider", "period"])
data class QuotaUsageEntity(val provider: String, val period: String, val chars: Long)

@Dao
interface QuotaUsageDao {
    @Query("SELECT chars FROM quota_usage WHERE provider = :provider AND period = :period")
    suspend fun used(provider: String, period: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: QuotaUsageEntity)

    @Query("DELETE FROM quota_usage WHERE period < :oldest")
    suspend fun deleteOlderThan(oldest: String)

    @Transaction
    suspend fun add(provider: String, period: String, chars: Long) =
        put(QuotaUsageEntity(provider, period, (used(provider, period) ?: 0L) + chars))
}

class RoomQuotaStore(private val dao: QuotaUsageDao) : QuotaStore {
    override suspend fun used(provider: ProviderId, period: String) = dao.used(provider.name, period) ?: 0L
    override suspend fun add(provider: ProviderId, period: String, chars: Long) = dao.add(provider.name, period, chars)

    /** Borra periodos de hace más de dos meses. */
    suspend fun trim() = dao.deleteOlderThan(java.time.LocalDate.now(java.time.ZoneOffset.UTC).minusMonths(2).toString().take(7))
}
