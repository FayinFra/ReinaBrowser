package com.astar.reina.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SitesTest {
    @Test fun registrableDomain() {
        assertEquals("example.com", Sites.siteOf("https://m.blog.example.com/a?b"))
        assertEquals("example.com", Sites.siteOf("http://example.com"))
        assertEquals("naver.co.kr", Sites.siteOf("https://comic.naver.co.kr/"))
        assertEquals("bbc.co.uk", Sites.siteOf("https://www.bbc.co.uk/news"))
        assertEquals("mercadolibre.com.mx", Sites.siteOf("https://articulo.mercadolibre.com.mx/x"))
        assertEquals("webtoons.com", Sites.siteOf("https://www.webtoons.com/es/"))
    }

    @Test fun ipAndLocalhostKeptWhole() {
        assertEquals("192.168.1.10", Sites.siteOf("http://192.168.1.10:8080/"))
        assertEquals("localhost", Sites.siteOf("http://localhost/"))
    }

    @Test fun nonHttpIsNull() {
        assertNull(Sites.siteOf("market://details?id=x"))
        assertNull(Sites.siteOf("not a url"))
    }
}
