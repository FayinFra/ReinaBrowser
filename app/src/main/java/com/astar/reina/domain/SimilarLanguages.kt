package com.astar.reina.domain

/**
 * Pares de lenguas tan parecidas que Language ID las confunde con frecuencia, sobre todo con
 * textos cortos o con fragmentos de interfaz (p. ej. una página de Google en español detectada
 * como gallego). Entre ellas manda el idioma que declara la página; con cualquier otro desacuerdo
 * manda la detección, porque muchas plantillas declaran un idioma que no es el del contenido
 * (webtoons coreanos con `lang="en"`).
 */
object SimilarLanguages {
    private val PAIRS: Set<Set<String>> = setOf(
        setOf("es", "gl"),
        setOf("pt", "gl"),
        setOf("es", "ca"),
        setOf("id", "ms"),
        setOf("no", "da"),
        setOf("hr", "bs"),
        setOf("sr", "hr"),
        setOf("sr", "bs"),
        setOf("cs", "sk"),
    )

    fun areSimilar(a: String, b: String): Boolean {
        val x = TranslateTextUseCase.baseLang(a)
        val y = TranslateTextUseCase.baseLang(b)
        return x != y && setOf(x, y) in PAIRS
    }

    /**
     * Idioma resultante dados el [detected] por Language ID y el [declared] por la página (o la
     * pista del idioma de la página, a nivel de segmento). Ambos pueden ser null.
     */
    fun resolve(detected: String?, declared: String?): String? = when {
        detected == null -> declared
        declared != null && areSimilar(detected, declared) -> declared
        else -> detected
    }
}
