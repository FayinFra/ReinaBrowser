package com.astar.reina.domain

import com.astar.reina.data.image.PixelAnalysis
import com.astar.reina.domain.model.Box
import com.astar.reina.domain.model.OcrBlock
import com.astar.reina.domain.model.OcrLine
import com.astar.reina.domain.model.OcrResult
import com.astar.reina.domain.model.RegionKind
import com.astar.reina.domain.model.TextRegion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeamRulesTest {
    private fun region(top: Int, bottom: Int) = TextRegion(Box(100, top, 300, bottom), "x", RegionKind.BLOCK, 20)

    @Test fun bandFitsABubbleButNeverHalfTheImage() {
        assertEquals(414, SeamRules.band(690, 1280))
        assertEquals(150, SeamRules.band(690, 300))
    }

    @Test fun onlyTextOnBothSidesCrosses() {
        assertTrue(SeamRules.crosses(region(390, 450), 400, 800))
        assertFalse(SeamRules.crosses(region(340, 400), 400, 800)) // acaba justo en el corte
        assertFalse(SeamRules.crosses(region(400, 460), 400, 800))
        // Llega al borde de la franja: puede faltarle texto.
        assertFalse(SeamRules.crosses(region(5, 450), 400, 800))
        assertFalse(SeamRules.crosses(region(390, 795), 400, 800))
    }

    @Test fun removesOnlyCoveredLines() {
        val a = OcrLine("FROM ALL THE", Box(100, 900, 300, 920))
        val b = OcrLine("WATER", Box(150, 985, 250, 1000))
        val ocr = OcrResult(690, 1000, listOf(OcrBlock("FROM ALL THE\nWATER", Box(100, 900, 300, 1000), listOf(a, b))))
        val rest = SeamRules.without(ocr, listOf(Box(140, 980, 260, 1000)))
        assertEquals(listOf(OcrBlock("FROM ALL THE", a.box, listOf(a))), rest.blocks)
        assertEquals(emptyList<OcrBlock>(), SeamRules.without(ocr, listOf(Box(90, 890, 310, 1000))).blocks)
        assertEquals(ocr, SeamRules.without(ocr, emptyList()))
    }

    @Test fun inkIsAnythingOnAPlainColor() {
        val white = PixelAnalysis.rgb(255, 255, 255)
        val pixels = IntArray(100) { white }
        assertFalse(PixelAnalysis.hasInk(pixels, 0, 100))
        pixels[70] = PixelAnalysis.rgb(0, 0, 0)
        assertFalse(PixelAnalysis.hasInk(pixels, 0, 50))
        assertTrue(PixelAnalysis.hasInk(pixels, 50, 100))
    }
}
