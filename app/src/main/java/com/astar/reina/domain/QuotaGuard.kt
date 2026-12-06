package com.astar.reina.domain

import com.astar.reina.domain.model.ProviderId
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset

/** Consumo guardado por proveedor y periodo ("2026-12-01" o "2026-12"). */
interface QuotaStore {
    suspend fun used(provider: ProviderId, period: String): Long
    suspend fun add(provider: ProviderId, period: String, chars: Long)
}

enum class QuotaPeriod { DAY, MONTH }

data class QuotaLimit(val chars: Long, val period: QuotaPeriod)

data class QuotaStatus(val provider: ProviderId, val used: Long, val limit: QuotaLimit) {
    /** Límite efectivo: se corta al 90 % del gratuito. */
    val cutoff: Long get() = limit.chars * QuotaGuard.CUTOFF_PERCENT / 100
}

/**
 * Corta al 90 % del límite gratuito por proveedor y periodo (CLAUDE.md). Los caracteres se
 * reservan antes de llamar: si la petición falla, cuentan igual (más vale quedarse corto).
 * Los periodos se cuentan en UTC, como los proveedores.
 */
class QuotaGuard(
    private val store: QuotaStore,
    private val limitOf: (ProviderId) -> QuotaLimit?,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val mutex = Mutex()

    suspend fun tryConsume(provider: ProviderId, chars: Int): Boolean = mutex.withLock {
        val limit = limitOf(provider) ?: return@withLock true
        val period = periodKey(limit.period)
        val used = store.used(provider, period)
        if (used + chars > limit.chars * CUTOFF_PERCENT / 100) return@withLock false
        store.add(provider, period, chars.toLong())
        true
    }

    suspend fun status(provider: ProviderId): QuotaStatus? {
        val limit = limitOf(provider) ?: return null
        return QuotaStatus(provider, store.used(provider, periodKey(limit.period)), limit)
    }

    private fun periodKey(period: QuotaPeriod): String {
        val today = LocalDate.now(clock.withZone(ZoneOffset.UTC))
        return when (period) {
            QuotaPeriod.DAY -> today.toString()
            QuotaPeriod.MONTH -> today.toString().take(7)
        }
    }

    companion object {
        const val CUTOFF_PERCENT = 90L

        /** Límites gratuitos. MyMemory: 5k/día anónimo, 50k/día con correo. */
        fun freeTierLimit(provider: ProviderId, myMemoryHasEmail: Boolean): QuotaLimit? = when (provider) {
            ProviderId.MYMEMORY -> QuotaLimit(if (myMemoryHasEmail) 50_000 else 5_000, QuotaPeriod.DAY)
            ProviderId.AZURE -> QuotaLimit(2_000_000, QuotaPeriod.MONTH)
            ProviderId.GOOGLE_V2 -> QuotaLimit(500_000, QuotaPeriod.MONTH)
            ProviderId.MLKIT -> null
        }
    }
}
