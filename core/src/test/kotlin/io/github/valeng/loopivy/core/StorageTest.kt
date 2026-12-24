package io.github.valeng.loopivy.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageTest {
    @Test
    fun `what is neither a clip nor free belongs to something else`() {
        assertEquals(700, Storage(clipsBytes = 100, freeBytes = 200, totalBytes = 1_000).otherBytes)
        assertEquals("a TV can count differently", 0, Storage(100, 950, 1_000).otherBytes)
    }

    @Test
    fun `a TV is almost full below 300 MB`() {
        assertTrue(free(299_999_999).isAlmostFull)
        assertFalse(free(300_000_000).isAlmostFull)
    }

    @Test
    fun `says how much more a clip needs, and nothing once it fits`() {
        assertEquals(50, free(150).missingFor(200))
        assertEquals(0, free(200).missingFor(200))
        assertEquals(0, free(201).missingFor(200))
    }

    private fun free(bytes: Long) = Storage(clipsBytes = 0, freeBytes = bytes, totalBytes = 1_000_000_000)
}
