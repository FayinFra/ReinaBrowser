package com.astar.reina.data.image

import com.astar.reina.data.image.PixelAnalysis.rgb
import com.astar.reina.domain.model.Box
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelAnalysisTest {
    private val white = rgb(255, 255, 255)
    private val black = rgb(0, 0, 0)

    /** Globo blanco de 100×60 con borde negro en una imagen gris, y texto negro en el centro. */
    private fun bubble(): PixelArea {
        val w = 120; val h = 80
        val px = IntArray(w * h) { rgb(128, 128, 128) }
        for (y in 10 until 70) for (x in 10 until 110) {
            val border = x == 10 || x == 109 || y == 10 || y == 69
            px[y * w + x] = if (border) black else white
        }
        for (y in 35 until 45) for (x in 45 until 75) if ((x + y) % 2 == 0) px[y * w + x] = black
        return PixelArea(px, w, h)
    }

    @Test fun samplesBackgroundAroundText() {
        val area = bubble()
        val text = Box(45, 35, 75, 45)
        val bg = PixelAnalysis.medianColor(PixelAnalysis.ring(area, text))
        assertEquals(white, bg)
        assertTrue(PixelAnalysis.spread(PixelAnalysis.ring(area, text), bg) < 5f)
        assertEquals(black, PixelAnalysis.textColor(area, text, bg))
    }

    @Test fun growsInsideBubbleButNotPastItsBorder() {
        val area = bubble()
        val grown = PixelAnalysis.grow(area, Box(45, 35, 75, 45), white, emptyList(), maxGrowX = 100, maxGrowY = 100)
        assertTrue(grown.left > 10 && grown.right < 110 && grown.top > 10 && grown.bottom < 70)
        assertTrue(grown.width > 80 && grown.height > 45)
    }

    @Test fun growthStopsAtOtherText() {
        val area = bubble()
        val obstacle = Box(80, 35, 100, 45)
        val grown = PixelAnalysis.grow(area, Box(45, 35, 75, 45), white, listOf(obstacle), maxGrowX = 100, maxGrowY = 0)
        assertTrue(grown.right <= obstacle.left)
    }

    @Test fun coverSwallowsLetterResidueButStopsAtLimit() {
        val w = 100; val h = 40
        val px = IntArray(w * h) { white }
        for (y in 10 until 30) for (x in 18 until 22) px[y * w + x] = black // trazo fuera de la caja
        val area = PixelArea(px, w, h)
        // Hay 2 px en blanco entre el resto (x 18–21) y la caja (x 24).
        val covered = PixelAnalysis.cover(area, Box(24, 8, 80, 32), white, maxExpand = 10, lookahead = 4)
        assertTrue(covered.left <= 18)
        val limited = PixelAnalysis.cover(area, Box(24, 8, 80, 32), white, maxExpand = 3, lookahead = 4)
        assertEquals(20, limited.left) // 3 px de límite + 1 px de margen para el antialiasing
        val blocked = PixelAnalysis.cover(area, Box(24, 8, 80, 32), white, maxExpand = 10, lookahead = 4,
            obstacles = listOf(Box(17, 10, 22, 30)))
        assertEquals(24, blocked.left)
    }

    @Test fun readableTextColorFallsBackToContrast() {
        assertEquals(rgb(17, 17, 17), PixelAnalysis.readableTextColor(rgb(240, 240, 240), white))
        assertEquals(white, PixelAnalysis.readableTextColor(null, rgb(20, 20, 60)))
        val red = rgb(200, 0, 0)
        assertEquals(red, PixelAnalysis.readableTextColor(red, white))
    }
}
