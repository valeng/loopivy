package io.github.valeng.loopivy.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingTest {
    private val memory = FakeMemory()
    private val pairing = Pairing(memory)

    @Test
    fun `the code works once and only its user gets in`() {
        val code = pairing.code!!
        assertFalse("the code is not the session", pairing.admits(code))

        val session = pairing.claim(code)!!
        assertTrue(pairing.admits(session))
        assertNull(pairing.code)
        assertNull("used up", pairing.claim(code))
        assertTrue("a late scan does not throw the first phone out", pairing.admits(session))
    }

    @Test
    fun `nobody gets in without a session`() {
        assertFalse(pairing.admits(""))
        pairing.claim(pairing.code!!)
        assertFalse(pairing.admits(""))
        assertFalse(pairing.admits("x".repeat(32)))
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

        assertTrue(pairing.admits(session))
        assertNull(pairing.code)
    }

    @Test
    fun `a phone that was connected before needs no new code`() {
        val session = pairing.claim(pairing.code!!)!!

        val nextTime = Pairing(memory)
        assertNotNull("another phone could still scan", nextTime.code)
        assertTrue(nextTime.admits(session))
        assertNull("the code goes once the phone is here", nextTime.code)
    }

    @Test
    fun `the TV does not store what the phone sends`() {
        val session = pairing.claim(pairing.code!!)!!
        assertNotEquals(session, memory.phone)
        assertFalse(pairing.admits(memory.phone!!))
    }

    @Test
    fun `wrong tries change the code but do not forget the phone`() {
        val session = pairing.claim(pairing.code!!)!!
        val nextTime = Pairing(memory)
        val code = nextTime.code
        repeat(10) { nextTime.claim("WRONG") }

        assertNotEquals(code, nextTime.code)
        assertTrue(nextTime.admits(session))
    }

    @Test
    fun `the key from the QR code stays with the phone until another one takes over`() {
        assertNull("no phone is linked", pairing.key)
        val key = pairing.newKey
        val session = pairing.claim(pairing.code!!)!!
        assertEquals(key, pairing.key)

        val nextTime = Pairing(memory).apply { admits(session) }
        assertNotEquals("each code has its own", key, nextTime.newKey)
        assertEquals(key, nextTime.key)
        val newKey = nextTime.newKey
        nextTime.claim(nextTime.code.orEmpty())
        assertEquals("the code was not needed", key, nextTime.key)

        nextTime.renew()
        assertNull(nextTime.key)
        assertNotEquals(newKey, nextTime.newKey)
    }

    /** Some cheap boxes cannot keep a secret. There the phone scans again next time. */
    @Test
    fun `a TV that cannot keep the key has it as long as the page is open`() {
        val forgetful = object : PhoneMemory by memory {
            override var key: String?
                get() = null
                set(_) = Unit
        }
        val open = Pairing(forgetful)
        val key = open.newKey
        open.claim(open.code!!)

        assertEquals(key, open.key)
        assertNull(Pairing(forgetful).key)
    }

    @Test
    fun `a new code locks the old phone out`() {
        val session = pairing.claim(pairing.code!!)!!
        pairing.renew()

        assertFalse(pairing.admits(session))
        assertNotNull(pairing.claim(pairing.code!!))
    }
}

internal class FakeMemory : PhoneMemory {
    override var phone: String? = null
    override var key: String? = null
}
