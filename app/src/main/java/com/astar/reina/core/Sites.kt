package com.astar.reina.core

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object Sites {
    /**
     * «Sitio» de una dirección http(s): su dominio registrable (`m.blog.example.com` → `example.com`,
     * `www.example.co.kr` → `example.co.kr`). Null si no es http(s).
     */
    fun siteOf(url: String): String? = hostOf(url)?.let(::siteOfHost)

    /**
     * Heurística sin Public Suffix List (basta para decidir «mismo sitio»): dos últimas etiquetas,
     * o tres si es un dominio de país con segundo nivel genérico (`co.uk`, `com.mx`, `go.kr`…).
     */
    fun siteOfHost(host: String): String {
        val h = host.lowercase().trimEnd('.')
        if (h.isEmpty() || h.startsWith('[') || h.all { it.isDigit() || it == '.' }) return h
        val labels = h.split('.')
        if (labels.size <= 2) return h
        val tld = labels[labels.size - 1]
        val second = labels[labels.size - 2]
        val keep = if (tld.length == 2 && second in COUNTRY_SECOND_LEVEL) 3 else 2
        return labels.takeLast(keep).joinToString(".")
    }

    fun hostOf(url: String): String? = url.toHttpUrlOrNull()?.host

    private val COUNTRY_SECOND_LEVEL = setOf(
        "co", "com", "net", "org", "gov", "gob", "edu", "ac", "go", "ne", "or", "re", "mil", "nom", "ltd", "plc", "sch",
    )
}
