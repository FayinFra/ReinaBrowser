package com.astar.reina.ui.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GroupColorsTest {
    private val palette = GroupColors.PALETTE

    @Test fun paletteHasSixDistinctPastels() {
        assertEquals(6, palette.toSet().size)
        // Pastel: claros, así que llevan la tinta oscura.
        palette.forEach { assertEquals(GroupColors.DARK_CONTENT, GroupColors.contentFor(it)) }
    }

    @Test fun firstFreeSkipsUsedColorsAndCyclesWhenFull() {
        assertEquals(palette[0], GroupColors.firstFree(emptyList()))
        assertEquals(palette[2], GroupColors.firstFree(listOf(palette[0], palette[1])))
        assertEquals(palette[1], GroupColors.firstFree(palette + 0xFF123456.toInt()))
        assertEquals(palette[0], GroupColors.forIndex(6))
    }

    @Test fun hexRoundTrip() {
        assertEquals("#F7D6E6", GroupColors.toHex(palette[5]))
        assertEquals(palette[5], GroupColors.parseHex("#f7d6e6"))
        assertEquals(palette[5], GroupColors.parseHex(" F7D6E6 "))
        assertNull(GroupColors.parseHex("#F7D6E"))
        assertNull(GroupColors.parseHex("#GGGGGG"))
        assertNull(GroupColors.parseHex(""))
    }

    @Test fun hsvConversion() {
        assertEquals(0xFFFF0000.toInt(), GroupColors.hsvToColor(0f, 1f, 1f))
        assertEquals(0xFF00FF00.toInt(), GroupColors.hsvToColor(120f, 1f, 1f))
        assertEquals(0xFF0000FF.toInt(), GroupColors.hsvToColor(240f, 1f, 1f))
        assertEquals(0xFFFFFFFF.toInt(), GroupColors.hsvToColor(77f, 0f, 1f))
        assertEquals(0xFF000000.toInt(), GroupColors.hsvToColor(200f, 1f, 0f))
        // Ida y vuelta de toda la paleta y de un color cualquiera.
        (palette + 0xFF3A7BD5.toInt()).forEach { color ->
            val (h, s, v) = GroupColors.colorToHsv(color).let { Triple(it[0], it[1], it[2]) }
            assertEquals(GroupColors.toHex(color), GroupColors.toHex(GroupColors.hsvToColor(h, s, v)))
        }
    }

    @Test fun darkBackgroundsGetWhiteContent() {
        assertEquals(GroupColors.LIGHT_CONTENT, GroupColors.contentFor(0xFF1F5A8A.toInt()))
        assertEquals(GroupColors.LIGHT_CONTENT, GroupColors.contentFor(0xFF000000.toInt()))
        assertEquals(GroupColors.DARK_CONTENT, GroupColors.contentFor(0xFFFFFF00.toInt()))
        assertEquals(21.0, GroupColors.contrast(0xFF000000.toInt(), 0xFFFFFFFF.toInt()), 0.01)
    }
}
