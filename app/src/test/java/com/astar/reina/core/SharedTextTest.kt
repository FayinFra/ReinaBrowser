package com.astar.reina.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SharedTextTest {
    @Test fun bareUrlIsOpened() =
        assertEquals("https://example.com/a?b=1", SharedText.linkToOpen("https://example.com/a?b=1"))

    @Test fun titlePlusUrlIsOpened() =
        assertEquals("https://example.com/x", SharedText.linkToOpen("Chapter 12 - My Webtoon\nhttps://example.com/x"))

    @Test fun trailingPunctuationIsTrimmed() =
        assertEquals("https://example.com/x", SharedText.linkToOpen("look (https://example.com/x)."))

    @Test fun longTitleOnItsOwnLineIsOpened() = assertEquals(
        "https://example.com/x",
        SharedText.linkToOpen("Episode 45: The Queen Returns to the Northern Kingdom | My Favorite Webtoon Site\nhttps://example.com/x"),
    )

    @Test fun plainTextIsTranslated() = assertNull(SharedText.linkToOpen("Hello, how are you?"))

    @Test fun longTextWithLinkIsTranslated() {
        val text = "This recipe needs two cups of flour, a pinch of salt and a lot of patience. " +
            "Bake for forty minutes and let it cool before serving. More at https://example.com/recipe"
        assertNull(SharedText.linkToOpen(text))
    }
}
