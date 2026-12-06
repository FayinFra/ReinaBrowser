package com.astar.reina.data.adblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DomainBlocklistTest {
    private val list = DomainBlocklist.parse(
        """
        # Version: 202612051606
        # Title: oisd small
        # Last modified: 2026-12-05T16:06:42+0000

        doubleclick.net
        ads.example.com
        *.tracker.io
        ADS.UPPER.org
        bad domain with spaces
        doubleclick.net
        """.trimIndent().lineSequence()
    )

    @Test fun readsHeaderAndDedupes() {
        assertEquals("202612051606", list.version)
        assertEquals("oisd small", list.title)
        assertEquals("2026-12-05T16:06:42+0000", list.lastModified)
        assertEquals(4, list.size)
    }

    @Test fun blocksDomainAndSubdomains() {
        assertTrue(list.isBlocked("doubleclick.net"))
        assertTrue(list.isBlocked("stats.g.doubleclick.net"))
        assertTrue(list.isBlocked("ads.example.com"))
        assertTrue(list.isBlocked("cdn.ads.example.com"))
        assertTrue(list.isBlocked("x.tracker.io"))
        assertTrue(list.isBlocked("tracker.io"))
    }

    @Test fun doesNotBlockParentsOrLookalikes() {
        assertFalse(list.isBlocked("example.com"))
        assertFalse(list.isBlocked("www.example.com"))
        assertFalse(list.isBlocked("notdoubleclick.net"))
        assertFalse(list.isBlocked("doubleclick.network"))
        assertFalse(list.isBlocked("net"))
        assertFalse(list.isBlocked(""))
    }

    @Test fun ignoresCaseAndTrailingDot() {
        assertTrue(list.isBlocked("Stats.DoubleClick.NET."))
        assertTrue(list.isBlocked("ads.upper.org"))
    }

    @Test fun emptyListBlocksNothing() {
        assertFalse(DomainBlocklist.EMPTY.isBlocked("doubleclick.net"))
    }

    @Test fun bundledListLoads() {
        val file = listOf("src/main/assets/adblock/oisd_small.txt", "app/src/main/assets/adblock/oisd_small.txt")
            .map(::File).first { it.isFile }
        val bundled = file.bufferedReader().useLines { DomainBlocklist.parse(it) }
        assertTrue(bundled.size > 10_000)
        assertTrue(bundled.title!!.contains("oisd"))
        assertFalse(bundled.isBlocked("google.com"))
        assertFalse(bundled.isBlocked("webtoons.com"))
    }
}
