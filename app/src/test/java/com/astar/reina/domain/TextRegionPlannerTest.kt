package com.astar.reina.domain

import com.astar.reina.domain.model.Box
import com.astar.reina.domain.model.OcrBlock
import com.astar.reina.domain.model.OcrLine
import com.astar.reina.domain.model.OcrResult
import com.astar.reina.domain.model.RegionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextRegionPlannerTest {
    private fun line(text: String, y: Int, angle: Float = 0f) = OcrLine(text, Box(10, y, 200, y + 20), angle)
    private fun block(vararg lines: OcrLine) = OcrBlock(
        lines.joinToString("\n") { it.text },
        Box(10, lines.first().box.top, 200, lines.last().box.bottom),
        lines.toList(),
    )
    private fun plan(vararg blocks: OcrBlock) = TextRegionPlanner.plan(OcrResult(400, 800, blocks.toList()))

    @Test fun speechBubbleIsOneBlock() {
        val r = plan(block(line("I can't believe you", 0), line("actually came back", 22), line("after all this time!", 44)))
        assertEquals(1, r.size)
        assertEquals(RegionKind.BLOCK, r[0].kind)
        assertEquals("I can't believe you actually came back after all this time!", r[0].text)
    }

    @Test fun shortBubbleLinesStayTogether() {
        val r = plan(block(line("WAIT!", 0), line("DON'T", 22), line("GO!", 44)))
        assertEquals(listOf("WAIT! DON'T GO!"), r.map { it.text })
    }

    @Test fun spacedLabelColumnIsPerLine() {
        val r = plan(block(line("Bust", 0), line("Waist", 40), line("Hip", 80)))
        assertEquals(listOf("Bust", "Waist", "Hip"), r.map { it.text })
    }

    @Test fun realDeviceBubbleBoxesAreMerged() {
        // Cajas reales devueltas por ML Kit en el dispositivo para un globo en mayúsculas.
        fun b(t: String, l: Int, tp: Int, r: Int, bt: Int) =
            OcrBlock(t, Box(l, tp, r, bt), listOf(OcrLine(t, Box(l, tp, r, bt))))
        val r = plan(b("WAIT! YOU CAN'T", 279, 180, 590, 221), b("LEAVE ME HERE", 261, 236, 580, 264), b("ALONE!", 344, 282, 493, 310))
        assertEquals(listOf("WAIT! YOU CAN'T LEAVE ME HERE ALONE!"), r.map { it.text })
    }

    @Test fun isolatedSingleLineIsCenteredBlockButListItemsAreLines() {
        fun b(t: String, l: Int, tp: Int, r: Int, bt: Int) =
            OcrBlock(t, Box(l, tp, r, bt), listOf(OcrLine(t, Box(l, tp, r, bt))))
        assertEquals(RegionKind.BLOCK, plan(b("어디 가는 거야?", 250, 450, 470, 495)).single().kind)
        val recipe = plan(b("2 cups flour", 81, 142, 253, 179), b("250 g butter", 82, 296, 261, 326), b("Notes", 400, 600, 480, 630))
        assertEquals(listOf(RegionKind.LINE, RegionKind.LINE, RegionKind.BLOCK), recipe.map { it.kind })
    }

    @Test fun realDeviceRecipeBoxesStaySeparate() {
        fun b(t: String, l: Int, tp: Int, r: Int, bt: Int) =
            OcrBlock(t, Box(l, tp, r, bt), listOf(OcrLine(t, Box(l, tp, r, bt))))
        val r = plan(b("Ingredients", 62, 43, 294, 90), b("2 cups flour", 81, 142, 253, 179), b("1 tsp salt", 98, 218, 214, 252),
            b("3 large eggs", 98, 369, 266, 406))
        assertEquals(4, r.size)
    }

    @Test fun bubbleSplitIntoBlocksIsMergedBack() {
        // ML Kit entregó cada línea del globo como bloque aparte (caso real en dispositivo).
        val r = plan(block(line("WAIT! YOU CAN'T", 0)), block(line("LEAVE ME HERE", 26)), block(line("ALONE!", 52)))
        assertEquals(listOf("WAIT! YOU CAN'T LEAVE ME HERE ALONE!"), r.map { it.text })
        assertEquals(RegionKind.BLOCK, r.single().kind)
    }

    @Test fun recipeRowsAndTableColumnsAreNotMerged() {
        val recipe = plan(block(line("Ingredients", 0)), block(line("1 tsp salt", 60)), block(line("3 large eggs", 120)))
        assertEquals(3, recipe.size)
        val header = listOf("Size", "Bust", "Waist").mapIndexed { i, t ->
            OcrBlock(t, Box(i * 200, 0, i * 200 + 80, 20), listOf(OcrLine(t, Box(i * 200, 0, i * 200 + 80, 20))))
        }
        assertEquals(3, plan(*header.toTypedArray()).size)
    }

    @Test fun measurementTableIsPerLineAndKeepsNumbers() {
        val r = plan(block(line("Bust", 0), line("86-90 cm", 22), line("Waist", 44), line("70 cm", 66)))
        assertEquals(listOf("Bust", "Waist"), r.map { it.text })
        assertTrue(r.all { it.kind == RegionKind.LINE })
    }

    @Test fun recipeIngredientsArePerLine() {
        val r = plan(block(line("2 cups flour", 0), line("1 tsp salt", 22), line("250 g butter", 44)))
        assertEquals(3, r.size)
        assertTrue(r.all { it.kind == RegionKind.LINE })
    }

    @Test fun skipsPureNumbersSizesAndSkewedLines() {
        assertTrue(plan(block(line("S  M  L  XL", 0))).isEmpty())
        assertTrue(plan(block(line("38 / 40 / 42", 0))).isEmpty())
        assertTrue(plan(block(line("Diagonal title", 0, angle = 40f))).isEmpty())
    }

    @Test fun numericOrUnitDetection() {
        assertTrue(TextRegionPlanner.isNumericOrUnit("250 g"))
        assertTrue(TextRegionPlanner.isNumericOrUnit("½ tsp"))
        assertTrue(TextRegionPlanner.isNumericOrUnit("12cm"))
        assertFalse(TextRegionPlanner.isNumericOrUnit("2 cups flour"))
        assertFalse(TextRegionPlanner.isNumericOrUnit("사랑해"))
    }
}
