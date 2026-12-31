package io.github.valeng.loopivy.shares

import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Of eight parts, two stay behind the player, and five come after the one that it reads. */
private const val PARTS = 8
private const val LONG = 60_000L

class LookaheadTest {
    private val bytes = Random(1).nextBytes(20 * BLOCK_BYTES + 77)
    private val far = FarFile(bytes)
    private val asked get() = far.asked.map { (it / BLOCK_BYTES).toInt() }

    private fun ahead(idleMillis: Long = LONG, patienceMillis: Long = LONG) =
        Lookahead(far, PARTS, idleMillis, patienceMillis)

    @Test
    fun `the next parts are here before the player wants them, and no more than there is room for`() {
        val player = ahead().reader()!!
        player.assertPart(0)
        waitUntil { asked.size == 6 }
        player.assertPart(3)
        waitUntil { asked.size == 9 }

        // Picture and sound take turns in the file, so the player jumps to and fro.
        listOf(1, 3, 2, 3).forEach { player.assertPart(it) }
        Thread.sleep(100)
        assertEquals((0..8).toList(), asked)
    }

    @Test
    fun `the whole video arrives as it is, each part once`() {
        val player = ahead().reader()!!
        assertArrayEquals(bytes, player.readAll())
        assertEquals((0..20).toList(), asked.take(21))
    }

    @Test
    fun `after the end comes the start, because a wallpaper is a loop`() {
        val player = ahead().reader()!!
        player.assertPart(19)
        waitUntil { asked.size == 6 }
        assertEquals(listOf(19, 20, 0, 1, 2, 3), asked)
    }

    @Test
    fun `every opening of the video shares the parts, also after the last one was closed`() {
        val ahead = ahead()
        val first = ahead.reader()!!
        first.assertPart(4)
        waitUntil { asked.size == 6 }
        first.close()
        first.close()

        ahead.reader()!!.use { it.assertPart(6) }
        waitUntil { asked.size == 8 }
        ahead.reader()!!.use { it.assertPart(4) }
        assertEquals((4..11).toList(), asked)
        assertEquals(0, far.closed)
    }

    @Test
    fun `two players at different places do not get in each other's way`() {
        val ahead = ahead()
        val players = List(2) { ahead.reader()!! }
        val others = thread { repeat(20) { players[1].assertPart(it) } }
        repeat(20) { players[0].assertPart(19 - it) }
        others.join()
    }

    @Test
    fun `the memory is free after a pause, and the player can go on`() {
        val player = ahead(idleMillis = 100).reader()!!
        player.assertPart(4)
        waitUntil { asked.size == 6 }
        Thread.sleep(300)
        assertEquals("the player is still there", 0, far.closed)

        player.assertPart(4)
        assertEquals(4, asked[6])
        player.close()
    }

    @Test
    fun `when nobody reads any more, the video is closed`() {
        val ahead = ahead(idleMillis = 100)
        ahead.reader()!!.use { it.assertPart(4) }
        waitUntil { far.closed == 1 }
        assertNull(ahead.reader())
    }

    @Test
    fun `a player that leaves after a pause closes the video`() {
        val player = ahead(idleMillis = 50).reader()!!
        player.assertPart(4)
        Thread.sleep(300)
        player.close()
        assertEquals(1, far.closed)
    }

    @Test
    fun `when the network breaks, the player goes on with what is here, and then hears about it`() {
        val player = ahead().reader()!!
        far.beforeRead = { if (far.asked.size > 4) throw ShareException(ShareProblem.NO_ANSWER) }
        for (number in 0..3) player.assertPart(number)
        assertThrows(ShareException::class.java) { player.assertPart(4) }

        far.beforeRead = {}
        player.assertPart(4)
    }

    @Test
    fun `a phone that says nothing for some seconds is away`() {
        val go = CountDownLatch(1)
        far.beforeRead = { go.await() }
        val player = ahead(patienceMillis = 100).reader()!!
        val away = assertThrows(ShareException::class.java) { player.assertPart(0) }
        assertEquals(ShareProblem.NO_ANSWER, away.problem)

        go.countDown()
        waitUntil { asked.size == 6 }
        player.assertPart(0)
    }

    @Test
    fun `it can be filled before the first player comes`() {
        val ahead = ahead()
        assertTrue(ahead.fill(LONG))
        assertEquals((0..5).toList(), asked)
    }

    @Test
    fun `filling takes no longer than it may`() {
        val go = CountDownLatch(1)
        far.beforeRead = { if (far.asked.size > 2) go.await() }
        val ahead = ahead()
        assertFalse(ahead.fill(200))
        ahead.reader()!!.assertPart(1)
        go.countDown()
    }

    @Test
    fun `filling says when the video does not come`() {
        far.beforeRead = { throw ShareException(ShareProblem.GONE) }
        assertThrows(ShareException::class.java) { ahead().fill(LONG) }
    }

    private fun SharedFile.readAll() =
        ByteArray(bytes.size).also { assertEquals(it.size, read(0, it, 0, it.size)) }

    private fun SharedFile.assertPart(number: Int) {
        val part = ByteArray(1000)
        val from = number * BLOCK_BYTES + 5
        assertEquals(part.size, read(from.toLong(), part, 0, part.size))
        assertArrayEquals(bytes.copyOfRange(from, from + part.size), part)
    }
}
