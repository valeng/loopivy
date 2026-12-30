package io.github.valeng.loopivy.shares

import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val ANNA = "3f0c6a52-0d0b-4a5e-9a0e-5b1f7c2d8e94"
private const val BEN = "8b7d1e30-6c2f-4f0a-b7a1-2e9d4c5f6a01"

class PhoneFinderTest {
    private val neighbours = Neighbours()
    private val questions = CopyOnWriteArrayList<ByteArray>()

    @After
    fun tearDown() = neighbours.close()

    private fun finder(vararg answers: ByteArray) = ComputerFinder(
        { HERE },
        { throw it },
        Neighbourhood(
            drives = neighbours.group { answers.toList().also { _ -> questions += it } },
            listenMillis = 250,
        ),
    )

    private fun phone(id: String, port: Int) = announcement("_loopivy", id, "Android-$port", port)

    @Test
    fun `finds the phone where it listens now`() {
        val finder = finder(phone(BEN, 47_219), phone(ANNA, 50_123))
        assertEquals(InetSocketAddress(HERE, 50_123), finder.findPhone(ANNA))
        assertEquals(InetSocketAddress(HERE, 47_219), finder.findPhone(BEN))
    }

    @Test
    fun `finds the first one as long as the TV does not know which it is`() {
        assertEquals(InetSocketAddress(HERE, 47_219), finder(phone(BEN, 47_219)).findPhone(null))
    }

    @Test
    fun `there is none when nobody answers, or only others`() {
        assertNull(finder().findPhone(ANNA))
        assertNull(finder(phone(BEN, 47_219), announcement("_smb", ANNA, "nas", 445)).findPhone(ANNA))
        assertNull(finder().findPhone(null))
    }

    /** Android only answers straight back to the TV when the question asks for that. */
    @Test
    fun `asks for an answer straight to the TV`() {
        finder().findPhone(ANNA)
        assertTrue("_loopivy" in String(questions.first()))
        assertEquals(listOf(0, 12, 0x80, 1), questions.first().takeLast(4).map { it.toInt() and 0xff })
    }
}
