package com.astar.reina.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileNamesTest {
    private fun name(url: String, disposition: String? = null, mime: String? = null) =
        FileNames.forDownload(url, disposition, mime) { mapOf("application/pdf" to "pdf")[it] }

    @Test fun prefersTheNameFromTheServer() {
        assertEquals("patrón falda.pdf", name("https://a.com/x", "attachment; filename=\"p.pdf\"; filename*=UTF-8''patr%C3%B3n%20falda.pdf"))
        assertEquals("mi patrón.pdf", name("https://a.com/x", "attachment; filename=\"mi patrón.pdf\""))
        assertEquals("a.zip", name("https://a.com/x", "attachment; filename=a.zip; size=3"))
    }

    @Test fun fallsBackToTheAddressAndType() {
        assertEquals("receta 1+2.pdf", name("https://a.com/d/receta%201+2.pdf?dl=1#p"))
        assertEquals("descargar.pdf", name("https://a.com/descargar?id=3", mime = "application/pdf; charset=x"))
        assertEquals("descarga.pdf", name("https://a.com/", mime = "application/pdf"))
        assertEquals("descarga", name("https://a.com", mime = "raro/raro"))
    }

    @Test fun removesPathsAndMisleadingCharacters() {
        assertEquals("b.pdf", name("https://a.com/x", "attachment; filename=\"../../a/b.pdf\""))
        assertEquals("hosts", name("https://a.com/x", "attachment; filename=\"..\\\\hosts\""))
        assertEquals("fotogpj.apk", name("https://a.com/x", "attachment; filename=\"foto\u202Egpj.apk\""))
        assertEquals("a_b.txt", name("https://a.com/x", "attachment; filename=\"a:b.txt\""))
        val long = name("https://a.com/x", "attachment; filename=\"${"n".repeat(300)}.pdf\"")
        assertEquals(120, long.length)
        assertTrue(long.endsWith(".pdf"))
    }

    @Test fun recognizesApps() {
        assertTrue(FileNames.isApp("Juego.APK", null))
        assertTrue(FileNames.isApp("x", "application/vnd.android.package-archive"))
        assertFalse(FileNames.isApp("apk.pdf", "application/pdf"))
    }
}
