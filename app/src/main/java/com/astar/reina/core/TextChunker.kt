package com.astar.reina.core

/**
 * Parte un texto en fragmentos que caben en una petición a la nube, cortando por párrafo,
 * luego por oración y, en último caso, por palabra. Al unir los fragmentos se obtiene el
 * texto original exacto (los separadores quedan al final de cada fragmento).
 */
object TextChunker {
    private val paragraphEnd = Regex("""(?<=\n)""")
    private val sentenceEnd = Regex("""(?<=[.!?。！？…])\s+""")
    private val wordEnd = Regex("""(?<=\s)""")

    fun split(text: String, maxSize: Int, size: (String) -> Int = String::length): List<String> {
        require(maxSize > 0)
        if (size(text) <= maxSize) return listOf(text)
        val out = ArrayList<String>()
        for (piece in pieces(text, maxSize, size, level = 0)) {
            val last = out.lastOrNull()
            if (last != null && size(last + piece) <= maxSize) out[out.lastIndex] = last + piece else out += piece
        }
        return out
    }

    private fun pieces(text: String, maxSize: Int, size: (String) -> Int, level: Int): List<String> {
        if (size(text) <= maxSize) return listOf(text)
        val parts = when (level) {
            0 -> splitKeeping(text, paragraphEnd)
            1 -> splitKeeping(text, sentenceEnd)
            2 -> splitKeeping(text, wordEnd)
            else -> return hardSplit(text, maxSize, size)
        }
        return parts.flatMap { pieces(it, maxSize, size, level + 1) }
    }

    /** Divide después de cada coincidencia, conservando el separador en el fragmento anterior. */
    private fun splitKeeping(text: String, regex: Regex): List<String> {
        val out = ArrayList<String>()
        var start = 0
        for (m in regex.findAll(text)) {
            val end = m.range.last + 1
            if (end > start && end < text.length) {
                out += text.substring(start, end)
                start = end
            }
        }
        out += text.substring(start)
        return out.filter { it.isNotEmpty() }
    }

    private fun hardSplit(text: String, maxSize: Int, size: (String) -> Int): List<String> {
        val out = ArrayList<String>()
        val current = StringBuilder()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val ch = String(Character.toChars(cp))
            if (current.isNotEmpty() && size(current.toString() + ch) > maxSize) {
                out += current.toString(); current.clear()
            }
            current.append(ch)
            i += Character.charCount(cp)
        }
        if (current.isNotEmpty()) out += current.toString()
        return out
    }

    fun utf8Size(text: String): Int = text.toByteArray(Charsets.UTF_8).size
}
