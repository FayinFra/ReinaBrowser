package com.astar.reina.core

import org.junit.Assert.assertEquals
import org.junit.Test

class AcceptTypesTest {
    private fun types(vararg accept: String) =
        AcceptTypes.toMimeTypes(accept.toList()) { mapOf("pdf" to "application/pdf", "jpg" to "image/jpeg")[it] }

    @Test fun mapsTypesAndExtensions() {
        assertEquals(listOf("image/*"), types("image/*"))
        assertEquals(listOf("application/pdf", "image/jpeg"), types(".pdf, .JPG", "image/jpeg"))
    }

    @Test fun anythingWhenUnknownOrMissing() {
        assertEquals(emptyList<String>(), types())
        assertEquals(emptyList<String>(), types(""))
        assertEquals(emptyList<String>(), types(".pdf,.raro"))
        assertEquals(emptyList<String>(), types("*/*", "image/png"))
    }
}
