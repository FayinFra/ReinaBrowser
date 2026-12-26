package com.astar.reina.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.astar.reina.domain.model.ThemeId
import com.astar.reina.ui.browser.GroupColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeContrastTest {
    private fun contrast(a: Color, b: Color) = GroupColors.contrast(a.toArgb(), b.toArgb())

    /** WCAG AA para texto normal: 4,5. */
    @Test fun textIsReadableInEveryThemeAndMode() {
        val failures = ArrayList<String>()
        for (theme in ThemeId.entries) for (dark in listOf(false, true)) {
            val c = reinaColorsFor(theme, dark)
            val pairs = buildList {
                for ((name, back) in listOf("background" to c.background, "panel" to c.panel, "card" to c.card)) {
                    add(Triple("ink/$name", c.ink, back))
                    add(Triple("muted/$name", c.muted, back))
                    add(Triple("onAccent/$name", c.onAccent, back))
                    add(Triple("warning/$name", c.warning, back))
                }
                add(Triple("onAccent/accent", c.onAccent, c.accent))
                add(Triple("ink/newTab", c.ink, c.newTab))
                add(Triple("onPrimary/onAccent", c.onPrimary, c.onAccent))
                c.tiles.forEachIndexed { i, tile -> add(Triple("ink/tile$i", c.ink, tile)) }
            }
            pairs.forEach { (name, a, b) -> if (contrast(a, b) < 4.5) failures += "$theme dark=$dark $name %.2f".format(contrast(a, b)) }
        }
        assertEquals(emptyList<String>(), failures)
    }

    @Test fun darkThemesAreActuallyDark() {
        for (theme in ThemeId.entries) {
            val c = reinaColorsFor(theme, dark = true)
            (listOf(c.background, c.panel, c.card, c.accent, c.newTab) + c.tiles).forEach {
                assertTrue("$theme $it", GroupColors.luminance(it.toArgb()) < 0.12)
            }
        }
    }
}
