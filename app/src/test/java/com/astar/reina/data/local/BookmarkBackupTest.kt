package com.astar.reina.data.local

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookmarkBackupTest {
    private val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 1, 2)

    @Test fun roundTripKeepsOrderAndIcon() {
        val back = BookmarkBackup.decode(
            BookmarkBackup.encode(listOf(BackupBookmark("Recetas ñ", "https://b.com", png), BackupBookmark("A", "http://a.com", null)))
        )!!
        assertEquals(listOf("Recetas ñ" to "https://b.com", "A" to "http://a.com"), back.map { it.title to it.url })
        assertArrayEquals(png, back[0].iconPng)
        assertNull(back[1].iconPng)
    }

    @Test fun rejectsOtherFiles() {
        assertNull(BookmarkBackup.decode(""))
        assertNull(BookmarkBackup.decode("no es json"))
        assertNull(BookmarkBackup.decode("""{"bookmarks":[]}"""))
        assertNull(BookmarkBackup.decode("""{"type":"reina-favoritos","version":99,"bookmarks":[]}"""))
    }

    @Test fun dropsUnsafeAndRepeatedEntries() {
        val list = BookmarkBackup.decode(
            """{"type":"reina-favoritos","version":1,"bookmarks":[
              {"title":"mal","url":"javascript:alert(1)"},{"title":"mal","url":"file:///x"},3,
              {"title":"","url":"https://a.com","icon":"bm8gZXMgcG5n"},{"title":"otra","url":"https://a.com"}]}"""
        )!!
        assertEquals(listOf("https://a.com"), list.map { it.title })
        assertNull(list[0].iconPng)
    }
}
