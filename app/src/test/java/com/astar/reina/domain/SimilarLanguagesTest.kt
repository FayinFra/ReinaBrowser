package com.astar.reina.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SimilarLanguagesTest {
    @Test fun sisterLanguagesAreSimilarInBothDirections() {
        assertTrue(SimilarLanguages.areSimilar("gl", "es"))
        assertTrue(SimilarLanguages.areSimilar("es-419", "gl"))
        assertTrue(SimilarLanguages.areSimilar("ca", "es_ES"))
        assertTrue(SimilarLanguages.areSimilar("pt-BR", "gl"))
        assertFalse(SimilarLanguages.areSimilar("es", "es"))
        assertFalse(SimilarLanguages.areSimilar("es", "pt"))
        assertFalse(SimilarLanguages.areSimilar("ko", "en"))
    }

    @Test fun declaredLanguageWinsOnlyBetweenSisters() {
        // Caso real: Google en español (lang="es") con la muestra detectada como gallego.
        assertEquals("es", SimilarLanguages.resolve(detected = "gl", declared = "es"))
        // Webtoon coreano con plantilla lang="en": manda la detección.
        assertEquals("ko", SimilarLanguages.resolve(detected = "ko", declared = "en"))
        // Página gallega sin lang declarado: se respeta la detección.
        assertEquals("gl", SimilarLanguages.resolve(detected = "gl", declared = null))
        assertEquals("en", SimilarLanguages.resolve(detected = null, declared = "en"))
        assertNull(SimilarLanguages.resolve(detected = null, declared = null))
    }
}
