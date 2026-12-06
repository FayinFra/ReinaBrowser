package com.astar.reina.domain

import com.astar.reina.domain.model.ProviderId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class QuotaGuardTest {
    private class MemoryStore : QuotaStore {
        val data = HashMap<Pair<ProviderId, String>, Long>()
        override suspend fun used(provider: ProviderId, period: String) = data[provider to period] ?: 0L
        override suspend fun add(provider: ProviderId, period: String, chars: Long) {
            data[provider to period] = used(provider, period) + chars
        }
    }

    private fun clockAt(iso: String) = Clock.fixed(Instant.parse(iso), ZoneOffset.UTC)

    @Test fun cutsAtNinetyPercent() = runTest {
        val guard = QuotaGuard(MemoryStore(), { QuotaGuard.freeTierLimit(it, false) }, clockAt("2026-12-01T10:00:00Z"))
        assertTrue(guard.tryConsume(ProviderId.MYMEMORY, 4_000))
        assertTrue(guard.tryConsume(ProviderId.MYMEMORY, 500))   // 4500 = 90 %
        assertFalse(guard.tryConsume(ProviderId.MYMEMORY, 1))
        assertEquals(4_500L, guard.status(ProviderId.MYMEMORY)!!.used)
    }

    @Test fun dailyPeriodResets() = runTest {
        val store = MemoryStore()
        val limit = { p: ProviderId -> QuotaGuard.freeTierLimit(p, false) }
        assertTrue(QuotaGuard(store, limit, clockAt("2026-12-01T23:59:00Z")).tryConsume(ProviderId.MYMEMORY, 4_500))
        assertFalse(QuotaGuard(store, limit, clockAt("2026-12-01T23:59:30Z")).tryConsume(ProviderId.MYMEMORY, 10))
        assertTrue(QuotaGuard(store, limit, clockAt("2026-12-02T00:00:10Z")).tryConsume(ProviderId.MYMEMORY, 10))
    }

    @Test fun monthlyProvidersShareTheMonth() = runTest {
        val store = MemoryStore()
        val limit = { p: ProviderId -> QuotaGuard.freeTierLimit(p, false) }
        QuotaGuard(store, limit, clockAt("2026-12-01T00:00:00Z")).tryConsume(ProviderId.AZURE, 1_000_000)
        val late = QuotaGuard(store, limit, clockAt("2026-12-31T00:00:00Z"))
        assertTrue(late.tryConsume(ProviderId.AZURE, 800_000))
        assertFalse(late.tryConsume(ProviderId.AZURE, 1))
    }

    @Test fun emailRaisesMyMemoryLimit() =
        assertEquals(50_000L, QuotaGuard.freeTierLimit(ProviderId.MYMEMORY, true)!!.chars)
}
