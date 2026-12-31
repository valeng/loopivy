package io.github.valeng.loopivy.shares

import io.github.valeng.loopivy.phonelink.PhoneLine
import io.github.valeng.loopivy.phonelink.PhoneServer
import io.github.valeng.loopivy.phonelink.Report
import io.github.valeng.loopivy.phonelink.SealKey
import io.github.valeng.loopivy.phonelink.Shelf
import io.github.valeng.loopivy.phonelink.ShelfFile
import io.github.valeng.loopivy.phonelink.ShelfVideo
import io.github.valeng.loopivy.phonelink.VideoShelf
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

private const val PART = 1000

class PhoneFileTest {
    private val bytes = Random(1).nextBytes(20 * PART + 7)
    private val asked = CopyOnWriteArrayList<Long>()
    private val key = SealKey.random()
    private val server = PhoneServer(key, OneVideo()) {}
    private val file = PhoneFile(ShelfVideo("waves", "Waves", bytes.size.toLong(), 42)) {
        PhoneLine(InetSocketAddress(InetAddress.getLoopbackAddress(), server.port), key)
    }

    @After
    fun close() {
        file.close()
        server.close()
    }

    @Test
    fun `when a video is read in order, the next parts are on their way`() {
        repeat(2) { assertPart(it) }
        waitUntil { asked.size == 5 }
        assertEquals((0..4).map { it * PART.toLong() }, asked)

        // Each part comes once, and nothing is asked for behind the end.
        for (number in 2..19) assertPart(number)
        val end = ByteArray(PART)
        assertEquals(7, file.read(20L * PART, end, 0, 7))
        assertArrayEquals(bytes.copyOfRange(20 * PART, bytes.size), end.copyOf(7))
        assertEquals((0..20).map { it * PART.toLong() }, asked)
    }

    @Test
    fun `a look at single parts brings no others`() {
        listOf(0, 12, 3, 19).forEach(::assertPart)
        assertEquals(listOf(0L, 12L, 3L, 19L).map { it * PART }, asked)
    }

    @Test
    fun `a jump leaves the parts behind that were on their way`() {
        listOf(0, 1, 2, 11, 12, 1).forEach(::assertPart)
    }

    @Test
    fun `it goes on after the line broke, with the part that was missing`() {
        repeat(2) { assertPart(it) }
        file.close()
        assertPart(2)
        server.close()
        assertThrows(ShareException::class.java) { repeat(9) { assertPart(3 + it) } }
    }

    private fun assertPart(number: Int) {
        val part = ByteArray(PART)
        assertEquals(PART, file.read(number.toLong() * PART, part, 0, PART))
        assertArrayEquals(bytes.copyOfRange(number * PART, (number + 1) * PART), part)
    }

    private fun waitUntil(isTrue: () -> Boolean) {
        repeat(200) { if (isTrue()) return else Thread.sleep(25) }
        throw AssertionError("It did not happen")
    }

    private inner class OneVideo : VideoShelf {
        override fun shelf(report: Report) = Shelf("phone", "OnePlus 13", emptyList())
        override fun awaitNews(version: Int, millis: Long) = version
        override fun open(id: String) = object : ShelfFile {
            override val sizeBytes = bytes.size.toLong()
            override val changedAtMillis = 42L

            override fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
                asked += position
                bytes.copyInto(buffer, offset, position.toInt(), position.toInt() + length)
                return length
            }

            override fun close() = Unit
        }
    }
}
