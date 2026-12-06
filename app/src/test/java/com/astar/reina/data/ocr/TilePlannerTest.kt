package com.astar.reina.data.ocr

import com.astar.reina.domain.model.Box
import com.astar.reina.domain.model.OcrBlock
import org.junit.Assert.assertEquals
import org.junit.Test

class TilePlannerTest {
    @Test fun shortImageIsOneTile() {
        assertEquals(listOf(TilePlanner.Tile(0, 0, 1500)), TilePlanner.tiles(1500))
    }

    @Test fun tallStripIsCoveredWithOverlap() {
        val tiles = TilePlanner.tiles(6000, tileHeight = 2048, overlap = 400)
        assertEquals(0, tiles.first().top)
        assertEquals(6000, tiles.last().bottom)
        tiles.zipWithNext().forEach { (a, b) -> assertEquals(400, a.bottom - b.top) }
        tiles.forEach { assert(it.bottom - it.top <= 2048) }
    }

    @Test fun mergeKeepsCompleteBlockFromOverlap() {
        val cut = OcrBlock("Hello", Box(0, 1900, 300, 2048), emptyList())      // cortado por el borde
        val full = OcrBlock("Hello there", Box(0, 1900, 300, 2100), emptyList()) // completo en la siguiente franja
        val other = OcrBlock("Bye", Box(0, 3000, 300, 3050), emptyList())
        val merged = TilePlanner.merge(listOf(listOf(cut), listOf(full, other)))
        assertEquals(listOf("Hello there", "Bye"), merged.map { it.text })
    }

    @Test fun mergeKeepsNonOverlappingBlocksOfSameTile() {
        val a = OcrBlock("A", Box(0, 0, 100, 50), emptyList())
        val b = OcrBlock("B", Box(0, 10, 100, 60), emptyList())
        assertEquals(2, TilePlanner.merge(listOf(listOf(a, b))).size)
    }
}
