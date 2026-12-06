package com.astar.reina.core

/** Decide qué hacer con texto compartido desde otra app: abrir un enlace o traducirlo. */
object SharedText {
    private val urlRegex = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)

    /**
     * Devuelve el enlace si el texto es básicamente un enlace (lo que comparte Chrome:
     * la URL sola o con el título de la página). Un texto largo con un enlace dentro se traduce.
     */
    fun linkToOpen(text: String): String? {
        val match = urlRegex.find(text) ?: return null
        val link = match.value.trimEnd('.', ',', ')', ']', ';', '!', '?', '»', '"', '\'')
        val rest = text.removeRange(match.range)
        if (rest.count { it.isLetter() } <= MAX_EXTRA_LETTERS) return link
        // «Título de la página\nhttps://…»: una línea de título y el enlace solo en la última línea.
        val lines = text.trim().lines().filter { it.isNotBlank() }
        val titleThenLink = lines.size == 2 && lines[1].trim() == match.value && lines[0].length <= MAX_TITLE_CHARS
        return link.takeIf { titleThenLink }
    }

    private const val MAX_EXTRA_LETTERS = 60
    private const val MAX_TITLE_CHARS = 200
}
