package com.astar.reina.ui.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolbarAutoHideTest {
    private fun bar(height: Float = 200f) = ToolbarAutoHide().apply { this.height = height }

    @Test fun followsTheFingerPixelByPixel() {
        val b = bar()
        b.onTouchDown()
        assertEquals(30f, b.onScroll(30, 530, now = 0))
        assertEquals(80f, b.onScroll(50, 580, now = 10))
        assertTrue(b.pageFullHeight)
        assertEquals(200f, b.onScroll(500, 1080, now = 20)) // no baja más que su alto
        assertEquals(150f, b.onScroll(-50, 1030, now = 30)) // al subir vuelve
        assertEquals(0f, b.onScroll(-400, 630, now = 40))
        assertFalse(b.pageFullHeight)
    }

    @Test fun alwaysVisibleAtTheTopOfThePage() {
        val b = bar()
        b.onTouchDown()
        b.onScroll(150, 150, now = 0)
        assertEquals(0f, b.onScroll(-150, 0, now = 10))
        // Aunque no lo haya hecho el usuario.
        b.onScroll(150, 300, now = 20)
        b.onTouchUp(30)
        assertEquals(0f, b.onScroll(-300, 0, now = 100_000, programmatic = true))
    }

    @Test fun flingAfterReleasingKeepsMovingItForAWhile() {
        val b = bar()
        b.onTouchDown()
        b.onScroll(20, 520, now = 0)
        b.onTouchUp(now = 100)
        assertEquals(70f, b.onScroll(50, 570, now = 100 + ToolbarAutoHide.FLING_WINDOW_MS))
        assertEquals(70f, b.onScroll(50, 620, now = 101 + ToolbarAutoHide.FLING_WINDOW_MS))
    }

    @Test fun appScrollsDoNotMoveIt() {
        val b = bar()
        // Sin tocar la pantalla (la página se desplaza sola al cargar).
        assertEquals(0f, b.onScroll(800, 800, now = 10_000))
        // Empujón de la mascota justo después de un toque.
        b.onTouchDown()
        b.onTouchUp(10_000)
        assertEquals(0f, b.onScroll(60, 860, now = 10_050, programmatic = true))
    }

    @Test fun settlesHiddenOrVisible() {
        val b = bar()
        b.onTouchDown()
        b.onScroll(60, 560, now = 0) // bajando, más de un cuarto
        b.onTouchUp(10)
        assertEquals(200f, b.settle())

        b.onTouchDown()
        b.onScroll(-60, 500, now = 20) // subiendo: 140 > mitad
        assertEquals(200f, b.settle())
        b.onScroll(-130, 370, now = 30) // 70 < mitad
        assertEquals(0f, b.settle())

        b.onScroll(30, 470, now = 40) // bajando, menos de un cuarto
        assertEquals(0f, b.settle())
    }

    @Test fun showAndDisable() {
        val b = bar()
        b.onTouchDown()
        b.onScroll(200, 700, now = 0)
        b.show()
        assertEquals(0f, b.offset)

        b.onScroll(120, 820, now = 10)
        b.enabled = false
        assertEquals(0f, b.offset)
        assertEquals(0f, b.onScroll(120, 940, now = 20))
        assertEquals(0f, b.settle())
    }

    @Test fun scrollClampedByTheResizeIsIgnored() {
        val b = bar()
        b.onTouchDown()
        b.onScroll(40, 5_000, now = 0) // final del documento: empieza a ocultarse
        b.onPageResized(now = 16) // la página crece y la WebView recorta su scroll
        assertEquals(40f, b.onScroll(-200, 4_800, now = 30))
        assertEquals(90f, b.onScroll(50, 4_850, now = 16 + ToolbarAutoHide.RESIZE_GRACE_MS))
    }

    @Test fun keyboardFromAPageFormKeepsItHidden() {
        val b = bar()
        b.forcedHidden = true
        assertEquals(200f, b.offset)
        assertTrue(b.pageFullHeight)
        b.onTouchDown()
        assertEquals(200f, b.onScroll(-150, 300, now = 0)) // subir no la muestra
        assertEquals(200f, b.onScroll(-300, 0, now = 10)) // ni llegar arriba
        b.show() // página nueva con el teclado abierto
        assertEquals(200f, b.settle())
        b.forcedHidden = false // se cerró el teclado
        assertEquals(0f, b.offset)
    }

    @Test fun shrinkingTheBarClampsTheOffset() {
        val b = bar()
        b.onTouchDown()
        b.onScroll(200, 700, now = 0)
        b.height = 120f
        assertEquals(120f, b.offset)
    }
}
