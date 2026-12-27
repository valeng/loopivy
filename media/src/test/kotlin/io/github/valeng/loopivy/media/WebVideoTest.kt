package io.github.valeng.loopivy.media

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

private const val SECOND = 1_000_000L
private const val PIECE = 4_096

/** Cuts a part out of a file on a website, without fetching the rest. */
@RunWith(AndroidJUnit4::class)
class WebVideoTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val website = VideoWebsite()

    @After
    fun tearDown() = website.close()

    @Test
    fun `gives the same part as the whole file would, for a fraction of it`() {
        for (name in listOf(H264_IN_PIECES, VP9_WEBM, H264_TURNED)) {
            website.show(resource(name))
            val cut = open().use { save(ClipCut(it.place, 2 * SECOND, 4 * SECOND)) }

            assertEquals(name, framesOf(save(ClipCut(resource(name), 2 * SECOND, 4 * SECOND))), framesOf(cut))
            assertEquals("$name: nothing twice", website.ranges.distinct(), website.ranges.toList())
        }

        website.show(resource(H264_IN_PIECES))
        open().use { save(ClipCut(it.place, 10 * SECOND, 12 * SECOND)) }
        assertTrue("${website.sent} bytes", website.sent < resource(H264_IN_PIECES).length() / 3)
    }

    @Test
    fun `sends along what the website wants to see`() {
        open(headers = mapOf("User-Agent" to "Loopivy test")).use { ClipCut(it.place, 0, SECOND) }

        assertTrue(website.requests.all { "User-Agent: Loopivy test" in it && "Accept-Encoding: identity" in it })
    }

    @Test
    fun `says how much it takes before it asks for more`() {
        val announced = mutableListOf<Long>()
        open(onFetch = {
            assertEquals("asked too early", announced.size, website.ranges.size)
            announced += it
        }).use { ClipCut(it.place, 0, SECOND) }

        assertEquals(website.sent, announced.last())
        assertEquals(announced.sorted(), announced)
    }

    @Test
    fun `can be stopped before each piece`() {
        val stop = IOException("Stop")
        val problem = assertThrows(IOException::class.java) {
            open(onFetch = { if (it > 3 * PIECE) throw stop }).use { ClipCut(it.place, 0, 20 * SECOND) }
        }

        assertEquals(stop, problem)
        assertEquals(3, website.ranges.size)
    }

    @Test
    fun `a website that breaks off gives no shorter clip`() {
        for (after in listOf(0, 1, 8)) {
            website.show(resource(H264_IN_PIECES))
            website.breaksAfter = after
            val problem = assertThrows("after $after", WebVideoException::class.java) {
                open().use { save(ClipCut(it.place, 10 * SECOND, 20 * SECOND)) }
            }
            assertNull(problem.status)
            assertEquals("not asked again", after + 1, website.requests.size)
        }
    }

    @Test
    fun `says when the website refuses`() {
        website.status = "403 Forbidden"
        assertEquals("403", refusal())

        // The whole file instead of a piece.
        website.status = "200 OK"
        assertEquals("200", refusal())
    }

    @Test
    fun `refuses a file of another size than was announced`() {
        assertEquals("206", refusal(sizeBytes = resource(H264_IN_PIECES).length() + 5))
    }

    @Test
    fun `asks for nothing once it is closed, and leaves no file behind`() {
        val video = open()
        assertEquals("not even when the TV switches off", 0, folder.root.list()!!.size)
        video.close()

        assertThrows(IOException::class.java) { ClipCut(video.place, 0, SECOND) }
        assertTrue(website.requests.isEmpty())
        video.close()
    }

    private fun refusal(sizeBytes: Long = resource(H264_IN_PIECES).length()) =
        assertThrows(WebVideoException::class.java) {
            open(sizeBytes = sizeBytes).use { ClipCut(it.place, 0, SECOND) }
        }.status.toString()

    private fun open(
        headers: Map<String, String> = emptyMap(),
        sizeBytes: Long = website.video.length(),
        onFetch: (Long) -> Unit = {},
    ) = WebVideo(WebAddress(website.url, headers, sizeBytes), File(folder.root, "kept"), PIECE, onFetch)

    private fun save(cut: Cut): File {
        val file = File.createTempFile("cut", null)
        FileOutputStream(file).use { output -> cut.writeTo(output) {} }
        return file
    }
}

/** Gives the pieces of one video that it is asked for. */
private class VideoWebsite : AutoCloseable {
    private val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    val url = "http://127.0.0.1:${server.localPort}/video"
    var video = resource(H264_IN_PIECES)
    val requests = CopyOnWriteArrayList<List<String>>()
    val ranges get() = requests.map(::rangeIn)
    val sent get() = ranges.sumOf { it.last - it.first + 1L }

    @Volatile var status = "206 Partial Content"

    /** So many answers are whole. Later ones end in the middle. */
    @Volatile var breaksAfter = Int.MAX_VALUE

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                try {
                    server.accept().use(::answer)
                } catch (_: IOException) {
                    // Closed, or the other side hung up.
                }
            }
        }
    }

    fun show(video: File) {
        this.video = video
        requests.clear()
        breaksAfter = Int.MAX_VALUE
    }

    private fun answer(socket: Socket) {
        val request = generateSequence(socket.getInputStream().bufferedReader()::readLine).takeWhile(String::isNotEmpty)
        requests += request.toList()
        val range = rangeIn(requests.last())
        val body = video.readBytes().copyOfRange(range.first, minOf(range.last + 1, video.length().toInt()))
        val head = listOf(
            "HTTP/1.1 $status", "Content-Length: ${body.size}", "Connection: close",
            "Content-Range: bytes ${range.first}-${range.last}/${video.length()}", "", "",
        )
        val count = if (requests.size > breaksAfter) body.size / 2 else body.size
        socket.getOutputStream().write(head.joinToString("\r\n").toByteArray() + body.copyOf(count))
    }

    private fun rangeIn(request: List<String>): IntRange {
        val (first, last) = request.first { it.startsWith("Range: bytes=") }.substringAfter('=').split('-')
        return first.toInt()..last.toInt()
    }

    override fun close() = server.close()
}
