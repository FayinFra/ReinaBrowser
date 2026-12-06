package com.astar.reina.data.adblock

/**
 * Lista de dominios bloqueados (formato oisd «domainswild2»: un dominio por línea, sin `*.`;
 * cada entrada bloquea el dominio y todos sus subdominios).
 *
 * Se guarda como hashes de 64 bits ordenados (~8 bytes por dominio) y se consulta con búsqueda
 * binaria, sin crear cadenas: el hash se calcula recorriendo el host de derecha a izquierda, así
 * cada sufijo que empieza en un límite de etiqueta («b.c.com», «c.com», «com») sale del mismo
 * recorrido.
 */
class DomainBlocklist private constructor(
    private val hashes: LongArray,
    val version: String?,
    val lastModified: String?,
    val title: String?,
) {
    val size: Int get() = hashes.size

    /** True si [host] o alguno de sus dominios padre está en la lista. */
    fun isBlocked(host: String): Boolean {
        if (hashes.isEmpty()) return false
        var end = host.length
        while (end > 0 && host[end - 1] == '.') end--
        if (end == 0) return false
        var h = FNV_OFFSET
        for (i in end - 1 downTo 0) {
            h = mix(h, host[i].lowercaseChar())
            if ((i == 0 || host[i - 1] == '.') && hashes.binarySearch(h) >= 0) return true
        }
        return false
    }

    companion object {
        private const val FNV_OFFSET = -0x340d631b7bdddcdbL // 0xcbf29ce484222325
        private const val FNV_PRIME = 0x100000001b3L

        val EMPTY = DomainBlocklist(LongArray(0), null, null, null)

        private fun mix(h: Long, c: Char): Long = (h xor c.code.toLong()) * FNV_PRIME

        private fun hashReversed(domain: String): Long {
            var h = FNV_OFFSET
            for (i in domain.length - 1 downTo 0) h = mix(h, domain[i].lowercaseChar())
            return h
        }

        fun parse(lines: Sequence<String>): DomainBlocklist {
            var version: String? = null
            var modified: String? = null
            var title: String? = null
            var out = LongArray(1 shl 16)
            var n = 0
            for (raw in lines) {
                val line = raw.trim()
                if (line.isEmpty()) continue
                if (line[0] == '#' || line[0] == '!') {
                    header(line, "Version:")?.let { version = it }
                    header(line, "Last modified:")?.let { modified = it }
                    header(line, "Title:")?.let { title = it }
                    continue
                }
                val domain = line.removePrefix("*.").trimEnd('.')
                if (domain.isEmpty() || !domain.all(::isDomainChar)) continue
                if (n == out.size) out = out.copyOf(n * 2)
                out[n++] = hashReversed(domain)
            }
            val sorted = out.copyOf(n).also { it.sort() }
            return DomainBlocklist(dedupe(sorted), version, modified, title)
        }

        private fun header(line: String, key: String): String? {
            val body = line.trimStart('#', '!', ' ')
            return if (body.startsWith(key, ignoreCase = true)) body.substring(key.length).trim() else null
        }

        private fun isDomainChar(c: Char) = c.isLetterOrDigit() || c == '.' || c == '-' || c == '_'

        private fun dedupe(sorted: LongArray): LongArray {
            if (sorted.size < 2) return sorted
            var w = 1
            for (r in 1 until sorted.size) if (sorted[r] != sorted[w - 1]) sorted[w++] = sorted[r]
            return if (w == sorted.size) sorted else sorted.copyOf(w)
        }
    }
}
