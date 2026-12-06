package com.astar.reina.core

import com.astar.reina.domain.model.SearchEngine
import java.net.URLEncoder

/** Convierte lo escrito en la barra en una URL navegable o en una búsqueda. */
object UrlResolver {
    private val schemeRegex = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")
    private val hostLike = Regex(
        "^(localhost|(\\d{1,3}\\.){3}\\d{1,3}|([\\p{L}0-9-]+\\.)+[\\p{L}]{2,})(:\\d{1,5})?(/.*)?$"
    )

    fun resolve(input: String, engine: SearchEngine): String {
        val text = input.trim()
        if (text.isEmpty()) return ""
        if (schemeRegex.containsMatchIn(text)) {
            val lower = text.lowercase()
            if (lower.startsWith("http://") || lower.startsWith("https://")) return text
            return search(text, engine)
        }
        if (!text.contains(' ') && hostLike.matches(text)) return "https://$text"
        return search(text, engine)
    }

    private fun search(query: String, engine: SearchEngine): String =
        engine.queryTemplate.replace("%s", URLEncoder.encode(query, "UTF-8"))

    /** Host legible para mostrar en la barra (sin "www."). */
    fun displayHost(url: String): String {
        val host = runCatching { java.net.URI(url).host }.getOrNull() ?: return url
        return host.removePrefix("www.")
    }
}
