package io.github.valeng.loopivy.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ComputerAddressTest {
    @Test
    fun `takes an address in every way that people write one`() {
        val ways =
            listOf(" NAS.local ", """\\NAS.local\Films""", "smb://nas.local/Films/Sea", "//nas.local", "nas.local")
        for (typed in ways) {
            assertEquals(typed, "nas.local", computerAddressOf(typed))
        }
        assertEquals("192.168.1.20", computerAddressOf("192.168.1.20"))
    }

    @Test
    fun `nothing and a sentence are no address`() {
        for (typed in listOf("", "  ", "\\\\", "smb://", "my computer")) assertNull(typed, computerAddressOf(typed))
    }
}
