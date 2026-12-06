package com.astar.reina.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextChunkerTest {
    @Test fun shortTextIsOneChunk() = assertEquals(listOf("Hello."), TextChunker.split("Hello.", 100))

    @Test fun splitsBySentenceAndRejoinsExactly() {
        val text = "First sentence here. Second one is a bit longer! Third? Fourth sentence ends."
        val chunks = TextChunker.split(text, 30)
        assertEquals(text, chunks.joinToString(""))
        assertTrue(chunks.all { it.length <= 30 })
        assertTrue(chunks.first().startsWith("First sentence here. "))
    }

    @Test fun prefersParagraphs() {
        val text = "Para one.\nPara two is here.\nPara three."
        assertEquals(listOf("Para one.\nPara two is here.\n", "Para three."), TextChunker.split(text, 28))
    }

    @Test fun measuresUtf8BytesForKorean() {
        val text = "어디 가는 거야? 같이 가자! 정말 고마워. 잊지 않을게."
        val chunks = TextChunker.split(text, 30, TextChunker::utf8Size)
        assertEquals(text, chunks.joinToString(""))
        assertTrue(chunks.all { TextChunker.utf8Size(it) <= 30 })
    }

    @Test fun hardSplitsHugeWords() {
        val chunks = TextChunker.split("a".repeat(25), 10)
        assertEquals(listOf(10, 10, 5), chunks.map { it.length })
    }
}
