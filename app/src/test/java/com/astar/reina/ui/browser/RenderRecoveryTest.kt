package com.astar.reina.ui.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RenderRecoveryTest {
    @Test fun reloadsOnceAndStopsIfItHappensAgainSoon() {
        val r = RenderRecovery()
        assertTrue(r.shouldReload(1, 0))
        assertFalse(r.shouldReload(1, 10_000))
        assertFalse(r.shouldReload(1, 69_999)) // cuenta desde el último cierre
        assertTrue(r.shouldReload(1, 69_999 + RenderRecovery.WINDOW_MS))
    }

    @Test fun eachTabCountsSeparately() {
        val r = RenderRecovery()
        assertTrue(r.shouldReload(1, 0))
        assertTrue(r.shouldReload(2, 1))
    }
}
