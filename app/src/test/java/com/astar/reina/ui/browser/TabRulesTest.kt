package com.astar.reina.ui.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TabRulesTest {
    private val ids = listOf(1L, 2L, 3L, 4L)

    @Test fun closingInactiveKeepsActive() {
        assertEquals(2L, TabRules.nextActive(ids, closing = 3, active = 2, opener = null))
    }

    @Test fun closingActiveReturnsToOpener() {
        assertEquals(1L, TabRules.nextActive(ids, closing = 3, active = 3, opener = 1))
    }

    @Test fun closingActiveWithoutOpenerGoesToNextThenPrevious() {
        assertEquals(3L, TabRules.nextActive(ids, closing = 2, active = 2, opener = null))
        assertEquals(3L, TabRules.nextActive(ids, closing = 4, active = 4, opener = null))
        assertEquals(3L, TabRules.nextActive(ids, closing = 2, active = 2, opener = 99))
    }

    @Test fun closingLastTabLeavesNone() {
        assertNull(TabRules.nextActive(listOf(7L), closing = 7, active = 7, opener = null))
    }

    @Test fun evictsLeastRecentlyUsedButNeverKept() {
        assertEquals(emptyList<Long>(), TabRules.toEvict(listOf(1, 2, 3), keep = 3, max = 6))
        assertEquals(listOf(1L), TabRules.toEvict(listOf(1, 2, 3, 4, 5, 6, 7), keep = 7, max = 6))
        assertEquals(listOf(2L), TabRules.toEvict(listOf(1, 2, 3, 4, 5, 6, 7), keep = 1, max = 6))
        assertEquals(listOf(1L, 2L), TabRules.toEvict(listOf(1, 2, 3, 4, 5, 6, 7, 8), keep = 8, max = 6))
    }
}
