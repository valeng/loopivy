package io.github.valeng.loopivy.phonelink

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneServerTest {
    private val waves = Random(1).nextBytes(3 * MOST_BYTES + 5)
    private val fire = "A fire that burns for a while".toByteArray()
    private val shelf = TestShelf(mapOf("waves" to waves, "fire" to fire))
    private val key = SealKey.random()
    private var questions = 0
    private val home = InetAddress.getLoopbackAddress()
    private val server = PhoneServer(key, shelf, onQuestion = { questions++ }, address = home)
    private val address = InetSocketAddress(home, server.port)

    @After
    fun close() = server.close()

    private fun <T> onLine(key: SealKey = this.key, action: PhoneLine.() -> T): T =
        PhoneLine(address, key).use(action)

    @Test
    fun `the TV sees what the phone shares, and tells what became of it`() {
        val report = Report(
            taken = setOf("fire"),
            refused = mapOf("waves" to Refusal("Too large", Wish(1920, 1080, pixelsPerBit = 8, keepsOneIn = 2))),
        )
        val seen = onLine { shelf(report) }
        assertEquals("OnePlus 13", seen.name)
        assertEquals(listOf("Video fire", "Video waves"), seen.videos.map(ShelfVideo::name))
        assertEquals(waves.size.toLong(), seen.videos.last().sizeBytes)
        assertEquals(listOf(report), shelf.reports.toList())
    }

    @Test
    fun `the TV reads any part of a video`() = onLine {
        assertEquals(waves.size.toLong(), open("waves").sizeBytes)
        val part = ByteArray(1000)
        assertEquals(900, read("waves", 123_456, part, 50, 900))
        assertArrayEquals(waves.copyOfRange(123_456, 124_356), part.copyOfRange(50, 950))
    }

    @Test
    fun `an answer ends where the video does, and has no more than one part`() = onLine {
        val part = ByteArray(2 * MOST_BYTES)
        assertEquals(MOST_BYTES, read("waves", 0, part, 0, part.size))
        assertEquals(5, read("waves", 3L * MOST_BYTES, part, 0, part.size))
        assertEquals(-1, read("waves", waves.size.toLong(), part, 0, part.size))
        assertArrayEquals(waves.takeLast(5).toByteArray(), part.copyOf(5))
    }

    @Test
    fun `a video stays open for the next part, and is closed when the TV goes`() {
        onLine { repeat(3) { read("waves", it * 100L, ByteArray(100), 0, 100) } }
        assertEquals(listOf("waves"), shelf.opened.toList())
        soon { shelf.closed == 1 }
    }

    @Test
    fun `another video takes the place of the open one`() = onLine {
        open("waves")
        read("waves", 0, ByteArray(1), 0, 1)
        val text = ByteArray(fire.size)
        read("fire", 0, text, 0, text.size)
        assertArrayEquals(fire, text)
        assertEquals(listOf("waves", "fire"), shelf.opened.toList())
        assertEquals(1, shelf.closed)
    }

    @Test
    fun `parts that the TV asks for ahead come without another question`() = onLine {
        repeat(3) { askAhead("waves", it * 100L, 100) }
        soon { questions == 3 }

        askAhead("waves", 100, 100)
        repeat(3) { assertArrayEquals(waves.copyOfRange(it * 100, it * 100 + 100), part(it * 100L)) }
        assertEquals(3, questions)
    }

    @Test
    fun `parts that the TV does not want any more are not taken for other ones`() = onLine {
        repeat(3) { askAhead("waves", it * 100L, 100) }
        assertArrayEquals(waves.copyOfRange(5000, 5100), part(5000))

        askAhead("waves", 0, 100)
        assertEquals(2, shelf(Report()).videos.size)
        askAhead("secret", 0, 100)
        assertArrayEquals(waves.copyOfRange(0, 100), part(0))
    }

    private fun PhoneLine.part(position: Long) =
        ByteArray(100).also { assertEquals(100, read("waves", position, it, 0, 100)) }

    @Test
    fun `a video that the user does not share is gone`() = onLine<Unit> {
        assertThrows(GoneException::class.java) { open("secret") }
        assertThrows(GoneException::class.java) { read("secret", 0, ByteArray(1), 0, 1) }
        // The phone is still there for the others.
        assertEquals(fire.size.toLong(), open("fire").sizeBytes)
    }

    @Test
    fun `a video that is deleted while it plays is gone`() = onLine<Unit> {
        read("fire", 0, ByteArray(1), 0, 1)
        shelf.isGone = true
        assertThrows(GoneException::class.java) { read("fire", 1, ByteArray(1), 0, 1) }
    }

    @Test
    fun `without the key there is no answer, and nobody asks the phone`() {
        assertThrows(IOException::class.java) { onLine(SealKey.random()) { shelf(Report()) } }
        assertTrue(shelf.reports.isEmpty())
        assertEquals(0, questions)
    }

    @Test
    fun `the TV hears at once when the user changes something`() = onLine {
        val seen = shelf(Report()).version
        thread {
            soon { shelf.isFollowed }
            shelf.version++
        }
        assertTrue(hasNews(seen))
        assertTrue("it has missed one", hasNews(seen))
        assertEquals(seen + 1, shelf(Report()).version)
    }

    @Test
    fun `every question of the TV keeps the phone awake`() {
        onLine { repeat(3) { shelf(Report()) } }
        assertEquals(3, questions)
    }

    @Test
    fun `nobody on the network sees what goes over it`() {
        val heard = ByteArrayOutputStream()
        listeningIn(heard) { tapped ->
            PhoneLine(tapped, key).use {
                it.shelf(Report(refused = mapOf("waves" to Refusal("Too large"))))
                it.read("fire", 0, ByteArray(fire.size), 0, fire.size)
            }
        }
        val all = heard.toString(Charsets.ISO_8859_1.name())
        assertTrue(all.length > fire.size)
        listOf("OnePlus", "waves", "Too large", "burns").forEach { assertFalse(it, it in all) }
    }

    @Test
    fun `an old answer does not count for a new question`() {
        replaying { tapped ->
            PhoneLine(tapped, key).use {
                it.shelf(Report())
                assertThrows(IOException::class.java) { it.shelf(Report()) }
            }
        }
    }

    @Test
    fun `an app of another version says which one has to be updated`() {
        fun lineTo(version: Int) = PhoneServer(key, shelf, {}, home, version).use { other ->
            assertThrows(VersionException::class.java) { PhoneLine(InetSocketAddress(home, other.port), key).close() }
        }
        assertTrue(lineTo(version = 0).isPhoneOlder)
        assertFalse(lineTo(version = 9).isPhoneOlder)
    }

    @Test
    fun `whoever says something else is sent away`() {
        Socket(home, server.port).use { socket ->
            socket.soTimeout = 5_000
            socket.getOutputStream().write("GET / HTTP/1.1\r\n\r\n".toByteArray())
            assertEquals(-1, socket.getInputStream().read())
        }
        assertEquals(2, onLine { shelf(Report()) }.videos.size)
    }

    @Test
    fun `nobody can make the phone keep room for a huge question`() {
        fun frameOfSize(size: Int) = DataInputStream(frameOf(ByteArray(size)).inputStream())
        assertEquals(LONGEST, frameOfSize(LONGEST).readFrame().size)
        assertThrows(IOException::class.java) { frameOfSize(LONGEST + 1).readFrame() }
        assertThrows(IOException::class.java) { frameOfSize(SEAL_BYTES - 1).readFrame() }
    }

    @Test
    fun `several players read at the same time`() {
        val players = Executors.newFixedThreadPool(4)
        val whole = Callable {
            onLine {
                val copy = ByteArray(waves.size)
                var at = 0
                while (at < copy.size) at += read("waves", at.toLong(), copy, at, copy.size - at)
                copy.contentEquals(waves)
            }
        }
        assertTrue(players.invokeAll(List(4) { whole }).all { it.get(20, TimeUnit.SECONDS) })
        players.shutdown()
    }

    @Test
    fun `a phone that stopped sharing does not answer`() {
        val line = PhoneLine(address, key)
        server.close()
        assertThrows(IOException::class.java) { line.shelf(Report()) }
        assertThrows(IOException::class.java) { PhoneLine(address, key) }
    }

    /** Someone between the two, who writes down everything. */
    private fun listeningIn(heard: ByteArrayOutputStream, action: (InetSocketAddress) -> Unit) =
        between(action) { tv, phone ->
            thread { untilHungUp { copy(tv, phone) { synchronized(heard) { heard.write(it) } } } }
            untilHungUp { copy(phone, tv) { synchronized(heard) { heard.write(it) } } }
        }

    /** Someone between the two, who gives the first answer of the phone again and again. */
    private fun replaying(action: (InetSocketAddress) -> Unit) = between(action) { tv, phone ->
        val fromTv = tv.getInputStream().buffered()
        phone.getOutputStream().write(ByteArray(HELLO.size + 1).also { fromTv.fill(it) })
        tv.getOutputStream().write(phone.getInputStream().read())
        val answer = ByteArrayOutputStream()
        untilHungUp {
            repeat(2) {
                val question = frameFrom(fromTv)
                if (it == 0) {
                    phone.getOutputStream().write(question)
                    answer.write(frameFrom(phone.getInputStream()))
                }
                tv.getOutputStream().write(answer.toByteArray())
            }
        }
    }

    private fun between(action: (InetSocketAddress) -> Unit, relay: (Socket, Socket) -> Unit) =
        ServerSocket(0, 1, home).use { tap ->
            thread { tap.accept().use { tv -> Socket(home, server.port).use { phone -> relay(tv, phone) } } }
            action(InetSocketAddress(home, tap.localPort))
        }

    private fun untilHungUp(action: () -> Unit) = try {
        action()
    } catch (_: IOException) {
        // The test is over.
    }

    private fun copy(from: Socket, to: Socket, hear: (ByteArray) -> Unit) {
        val buffer = ByteArray(8192)
        while (true) {
            val count = from.getInputStream().read(buffer)
            if (count < 0) return to.shutdownOutput()
            hear(buffer.copyOf(count))
            to.getOutputStream().write(buffer, 0, count)
        }
    }

    private fun frameFrom(input: InputStream): ByteArray {
        val size = ByteArray(4).also { input.fill(it) }
        return size + ByteArray(ByteBuffer.wrap(size).int).also { input.fill(it) }
    }

    private fun InputStream.fill(bytes: ByteArray) = DataInputStream(this).readFully(bytes)

    private fun soon(isSo: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!isSo() && System.nanoTime() < end) Thread.sleep(10)
        assertTrue(isSo())
    }
}
