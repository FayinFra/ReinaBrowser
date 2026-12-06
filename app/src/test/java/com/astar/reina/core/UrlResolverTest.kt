package com.astar.reina.core

import com.astar.reina.domain.model.SearchEngine
import org.junit.Assert.assertEquals
import org.junit.Test

class UrlResolverTest {
    private fun r(s: String, e: SearchEngine = SearchEngine.GOOGLE) = UrlResolver.resolve(s, e)

    @Test fun keepsHttpAndHttps() {
        assertEquals("http://example.com/a", r("http://example.com/a"))
        assertEquals("https://example.com", r(" https://example.com "))
    }

    @Test fun domainGetsHttps() {
        assertEquals("https://example.com", r("example.com"))
        assertEquals("https://sub.example.co.kr/path?x=1", r("sub.example.co.kr/path?x=1"))
        assertEquals("https://localhost:8080", r("localhost:8080"))
    }

    @Test fun textIsSearched() {
        assertEquals("https://www.google.com/search?q=receta+de+pan", r("receta de pan"))
        assertEquals("https://duckduckgo.com/?q=hola", r("hola", SearchEngine.DUCKDUCKGO))
    }

    @Test fun otherSchemesAreSearched() {
        assertEquals("https://www.google.com/search?q=javascript%3A%2F%2Falert", r("javascript://alert"))
    }

    @Test fun displayHostStripsWww() {
        assertEquals("example.com", UrlResolver.displayHost("https://www.example.com/x"))
    }
}
