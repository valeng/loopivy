package io.github.valeng.loopivy.shares

import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.UnknownHostException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val NAS = "nas.local"

/** With computers that answer on this machine. Real ones were asked by hand: Avahi 0.8 and wsdd 0.7.1. */
class ComputerFinderTest {
    private val neighbours = Neighbours()
    private val open = mutableListOf<AutoCloseable>(neighbours)
    private val problems = CopyOnWriteArrayList<IOException>()

    /** What the TV can look up. */
    private var names = mapOf<String, String>()

    @After
    fun tearDown() = open.forEach(AutoCloseable::close)

    @Test
    fun `finds a drive once, by the name that the TV can look up`() {
        names = mapOf(NAS to "127.0.0.1")

        assertEquals(listOf("NAS, nas.local, 127.0.0.1"), find(drives = group { listOf(driveAt("NAS", "nas")) }))
    }

    /** Before Android 12 the TV knows no such names, and a name can belong to another computer. */
    @Test
    fun `takes the number when the name leads nowhere or elsewhere`() {
        val drives = group { listOf(driveAt("NAS", "nas")) }

        assertEquals(listOf("NAS, 127.0.0.1, 127.0.0.1"), find(drives))
        names = mapOf(NAS to "192.168.1.9")
        assertEquals(listOf("NAS, 127.0.0.1, 127.0.0.1"), find(drives))
    }

    @Test
    fun `a name that nobody could type is not used`() {
        names = mapOf("my nas.local" to "127.0.0.1", "a/b.local" to "127.0.0.1")

        for (host in listOf("my nas", "a/b")) {
            val found = find(drives = group { listOf(driveAt("NAS", host)) })
            assertEquals(host, listOf("NAS, 127.0.0.1, 127.0.0.1"), found)
        }
    }

    @Test
    fun `finds a Windows PC that tells its name right away`() {
        names = mapOf("desktop-abc.local" to "127.0.0.1")
        val door = nameServer { "<pub:Computer>DESKTOP-ABC/Workgroup:HOME</pub:Computer>" }
        val windows = group { listOf(windowsMatch("http://10.0.0.1:$door/id").toByteArray()) }

        assertEquals(listOf("DESKTOP-ABC, desktop-abc.local, 127.0.0.1"), find(windows = windows))
    }

    @Test
    fun `asks a Windows PC again when it leaves out where it tells its name`() {
        val door = nameServer { "<pub:Computer>DESKTOP-ABC/Workgroup:HOME</pub:Computer>" }
        val windows = group { question ->
            val asksWhere = WINDOWS_ID in question
            listOf(windowsMatch("http://10.0.0.1:$door/id".takeIf { asksWhere }).toByteArray())
        }

        assertEquals(listOf("DESKTOP-ABC, 127.0.0.1, 127.0.0.1"), find(windows = windows))
    }

    @Test
    fun `a Windows PC that keeps its name to itself goes by its number`() {
        val closed = ServerSocket(0, 1, HERE).use { it.localPort }
        val silent = nameServer { Thread.sleep(5_000).toString() }

        for (door in listOf(closed, silent)) {
            val windows = group { listOf(windowsMatch("http://10.0.0.1:$door/id").toByteArray()) }
            assertEquals(listOf("127.0.0.1, 127.0.0.1, 127.0.0.1"), find(windows = windows))
        }
    }

    @Test
    fun `a computer that answers in both languages is there once`() {
        val drives = group { listOf(driveAt("Anna's NAS", "nas")) }
        val windows = group { listOf(windowsMatch(door = null).toByteArray()) }

        assertEquals(listOf("Anna's NAS, 127.0.0.1, 127.0.0.1"), find(drives, windows))
    }

    @Test
    fun `a lost question is asked again`() {
        val questions = CopyOnWriteArrayList<String>()
        val drives = group { question ->
            questions += question
            if (questions.size > 1) listOf(driveAt("NAS", "nas")) else emptyList()
        }

        assertEquals(1, find(drives).size)
    }

    @Test
    fun `nonsense from the network does no harm`() {
        val nonsense = listOf(ByteArray(0), ByteArray(12) { -1 }, "<Types>Computer</Types>".toByteArray())

        assertEquals(listOf<String>(), find(group { nonsense }, group { nonsense }))
        assertEquals(listOf<IOException>(), problems)
    }

    @Test
    fun `an answer from outside the home network does not count`() {
        val drives = group { listOf(driveAt("NAS", "nas")) }
        val windows = group { listOf(windowsMatch(door = null).toByteArray()) }
        val asked = Neighbourhood(drives, windows, listenMillis = 250, isHere = { false })

        assertTrue(ComputerFinder({ HERE }, problems::add, asked).find().isEmpty())
    }

    @Test
    fun `a slow look-up of a name does not hold up the others`() {
        val never = CountDownLatch(1)
        val drives = group { listOf(driveAt("NAS", "nas")) }
        val finder = finder(drives, silence()) { never.await().let { emptyArray() } }

        assertEquals("127.0.0.1", finder.find().single().address)
    }

    @Test
    fun `without a home network there is nobody, and a network that says no is reported`() {
        assertTrue(ComputerFinder({ null }, problems::add).find().isEmpty())
        assertTrue(problems.isEmpty())

        val gone = ComputerFinder({ InetAddress.getByName("192.0.2.99") }, problems::add)
        assertTrue(gone.find().isEmpty())
        assertEquals("one for each language", 2, problems.size)
    }

    private fun find(drives: InetSocketAddress = silence(), windows: InetSocketAddress = silence()): List<String> =
        finder(drives, windows) { name ->
            arrayOf(InetAddress.getByName(names[name] ?: throw UnknownHostException(name)))
        }.find().map { "${it.name}, ${it.address}, ${it.number}" }

    private fun finder(
        drives: InetSocketAddress,
        windows: InetSocketAddress,
        lookUp: (String) -> Array<InetAddress>,
    ) = ComputerFinder({ HERE }, problems::add, Neighbourhood(drives, windows, listenMillis = 250, lookUp))

    private fun silence() = group { emptyList() }

    private fun group(answers: (question: String) -> List<ByteArray>) = neighbours.group { answers(String(it)) }

    /** A web server for one page. */
    private fun nameServer(page: () -> String): Int {
        val server = ServerSocket(0, 5, HERE).also(open::add)
        thread(isDaemon = true) {
            try {
                while (true) server.accept().use { answer(it, page) }
            } catch (_: SocketException) {
                // The test is over, or the asker did not wait.
            }
        }
        return server.localPort
    }

    private fun answer(socket: Socket, page: () -> String) {
        val asked = socket.getInputStream().bufferedReader()
        val head = generateSequence(asked::readLine).takeWhile(String::isNotEmpty).toList()
        assertEquals("POST /id HTTP/1.1", head.first())
        val length = head.first { it.startsWith("Content-Length: ") }.substringAfter(": ").toInt()
        val body = CharArray(length).also { asked.read(it) }.concatToString()
        assertTrue(body, "<wsa:To>$WINDOWS_ID</wsa:To>" in body)
        socket.getOutputStream().write("HTTP/1.1 200 OK\r\n\r\n${page()}".toByteArray())
    }

    private fun driveAt(name: String, host: String) = announcement("_smb", name, host, port = 445)
}
