package io.github.valeng.loopivy.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingTest {
    private val pairing = Pairing()

    @Test
    fun `the code works once and only its user gets in`() {
        val code = pairing.code!!
        assertFalse("the code is not the session", pairing.accepts(code))

        val session = pairing.claim(code)!!
        assertTrue(pairing.accepts(session))
        assertNull(pairing.code)
        assertNull("used up", pairing.claim(code))
        assertTrue("a late scan does not throw the first phone out", pairing.accepts(session))
    }

    @Test
    fun `nobody gets in without a session`() {
        assertFalse(pairing.accepts(""))
        pairing.claim(pairing.code!!)
        assertFalse(pairing.accepts(""))
        assertFalse(pairing.accepts("x".repeat(32)))
    }

    @Test
    fun `a typed code may have spaces and small letters`() {
        assertNotNull(pairing.claim(" " + pairing.code!!.lowercase().chunked(4).joinToString(" ")))
    }

    @Test
    fun `after ten wrong tries there is a new code`() {
        val first = pairing.code!!
        repeat(9) { assertNull(pairing.claim("WRONG")) }
        assertEquals(first, pairing.code)

        assertNull(pairing.claim("WRONG"))
        assertNotEquals(first, pairing.code)
        assertNull(pairing.claim(first))
    }

    @Test
    fun `wrong tries cannot throw out a connected phone`() {
        val session = pairing.claim(pairing.code!!)!!
        repeat(20) { pairing.claim("WRONG") }

        assertTrue(pairing.accepts(session))
        assertNull(pairing.code)
    }

    @Test
    fun `a new code locks the old phone out`() {
        val session = pairing.claim(pairing.code!!)!!
        pairing.renew()

        assertFalse(pairing.accepts(session))
        assertNotNull(pairing.claim(pairing.code!!))
    }
}
