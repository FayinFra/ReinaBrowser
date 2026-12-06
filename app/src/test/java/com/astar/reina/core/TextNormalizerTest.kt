package com.astar.reina.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextNormalizerTest {
    @Test fun collapsesSpacesAndTrims() {
        assertEquals("Hola mundo", TextNormalizer.normalize("  Hola \t  mundo  "))
    }

    @Test fun normalizesNewlines() {
        assertEquals("a\nb\n\nc", TextNormalizer.normalize("a\r\n  b \r\n\n\n\n c"))
    }

    @Test fun translatableNeedsLetters() {
        assertTrue(TextNormalizer.isTranslatable("2 cups"))
        assertTrue(TextNormalizer.isTranslatable("안녕"))
        assertFalse(TextNormalizer.isTranslatable("12.5 / 30 %"))
        assertFalse(TextNormalizer.isTranslatable(""))
    }
}
