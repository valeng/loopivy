package io.github.valeng.loopivy.phonelink

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SealKeyTest {
    private val key = SealKey.random()
    private val text = "Waves at the beach".toByteArray()
    private val about = "question".toByteArray()

    @Test
    fun `opens what it sealed`() {
        assertArrayEquals(text, key.open(key.seal(text, about), about))
    }

    @Test
    fun `the same key comes back from its letters`() {
        val same = SealKey.of(key.letters)
        assertArrayEquals(text, same?.open(key.seal(text, about), about))
    }

    @Test
    fun `nobody can see what is sealed, not even that it is the same again`() {
        val sealed = key.seal(text, about)
        assertFalse("Waves" in String(sealed, Charsets.ISO_8859_1))
        assertNotEquals(sealed.toList(), key.seal(text, about).toList())
    }

    @Test
    fun `does not open what another key sealed`() {
        assertNull(key.open(SealKey.random().seal(text, about), about))
    }

    @Test
    fun `does not open what was changed on the way`() {
        val sealed = key.seal(text, about)
        sealed[sealed.lastIndex / 2]++
        assertNull(key.open(sealed, about))
    }

    @Test
    fun `does not open what was meant for something else`() {
        assertNull(key.open(key.seal(text, about), "answer".toByteArray()))
    }

    @Test
    fun `does not open what is too short to be sealed`() {
        assertNull(key.open(ByteArray(0), about))
        assertNull(key.open(ByteArray(12), about))
    }

    @Test
    fun `letters that are no key give none`() {
        assertNull(SealKey.of(""))
        assertNull(SealKey.of("too short"))
        assertNull(SealKey.of(key.letters + key.letters))
        assertNull(SealKey.of("!" + key.letters.drop(1)))
    }

    @Test
    fun `its letters can go into a link as they are`() {
        assertEquals(22, key.letters.length)
        assertEquals("", key.letters.filterNot { it.isLetterOrDigit() || it in "-_" })
    }
}
