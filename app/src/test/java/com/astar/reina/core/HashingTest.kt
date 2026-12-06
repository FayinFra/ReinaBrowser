package com.astar.reina.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class HashingTest {
    @Test fun sha256KnownValue() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            Hashing.sha256Hex("abc"),
        )
    }

    @Test fun keyDependsOnTargetLanguage() {
        assertNotEquals(Hashing.translationKey("hello", "es"), Hashing.translationKey("hello", "fr"))
        assertNotEquals(Hashing.translationKey("ab", "c"), Hashing.translationKey("a", "bc"))
    }
}
