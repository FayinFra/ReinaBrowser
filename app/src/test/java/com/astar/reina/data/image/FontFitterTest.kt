package com.astar.reina.data.image

import org.junit.Assert.assertEquals
import org.junit.Test

class FontFitterTest {
    @Test fun findsLargestFittingSize() {
        val size = FontFitter.fit(8f, 40f) { it <= 23.3f }
        assertEquals(23.3f, size, 0.5f)
    }

    @Test fun clampsToBounds() {
        assertEquals(40f, FontFitter.fit(8f, 40f) { true })
        assertEquals(8f, FontFitter.fit(8f, 40f) { false })
    }
}
