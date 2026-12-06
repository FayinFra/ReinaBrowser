package com.astar.reina.core

/** Normaliza texto antes de cachear o traducir: mismo contenido → misma clave de caché. */
object TextNormalizer {
    private val horizontalSpaces = Regex("[ \\t\\u00A0\\u2000-\\u200A\\u202F\\u205F\\u3000]+")
    private val manyNewlines = Regex("\n{3,}")
    private val letter = Regex("\\p{L}")

    fun normalize(text: String): String =
        text.replace("\r\n", "\n")
            .replace('\r', '\n')
            .lineSequence()
            .map { it.replace(horizontalSpaces, " ").trim() }
            .joinToString("\n")
            .replace(manyNewlines, "\n\n")
            .trim()

    /** Solo vale la pena traducir si contiene al menos una letra (descarta números, símbolos, emojis). */
    fun isTranslatable(normalized: String): Boolean = letter.containsMatchIn(normalized)
}
