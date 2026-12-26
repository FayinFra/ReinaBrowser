package com.astar.reina.core

/** Atributo `accept` de «elegir archivo» → tipos MIME para el selector de Android (lógica pura). */
object AcceptTypes {
    /** Vacío = cualquier archivo. [mimeOf] resuelve una extensión sin punto. */
    fun toMimeTypes(accept: List<String>, mimeOf: (String) -> String?): List<String> {
        val types = accept.flatMap { it.split(',') }.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        val mimes = types.map { t -> if (t.startsWith(".")) mimeOf(t.drop(1)) else t.takeIf { '/' in it } }
        // Un tipo que Android no conoce dejaría fuera archivos válidos: mejor mostrar todos.
        return if (mimes.any { it == null || it == "*/*" }) emptyList() else mimes.filterNotNull().distinct()
    }
}
