package io.github.valeng.loopivy.companion

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.core.ClipSource
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

private const val FORBIDDEN = 403

@RunWith(AndroidJUnit4::class)
class PhonePageTest {
    private val resources = ApplicationProvider.getApplicationContext<Application>().resources
    private val states = CopyOnWriteArrayList<PhonePageState>()
    private val library = FakeLibrary()
    private val memory = FakeMemory()
    private val page = PhonePage(resources, InetAddress.getLoopbackAddress(), library, memory, states::add)
    private val video = byteArrayOf(0, 0, 0, 24) + "ftypmp42".toByteArray() + ByteArray(300_000) { it.toByte() }

    @After
    fun tearDown() = page.close()

    @Test
    fun `the page opens without a code and runs only its own script`() {
        val answer = request("GET", "")

        assertEquals(200, answer.status)
        assertTrue(answer.text, answer.text.contains(resources.getString(R.string.page_title)))
        assertFalse("a text is missing", answer.text.contains("{{"))
        assertTrue(answer.header("Content-Security-Policy").contains("script-src 'self'"))
        assertEquals("no-store", answer.header("Cache-Control"))
        assertEquals("text/css; charset=utf-8", request("GET", "page.css").header("Content-Type"))
        assertEquals("text/javascript; charset=utf-8", request("GET", "page.js").header("Content-Type"))
    }

    @Test
    fun `the QR address carries the code where browsers do not send it`() {
        assertEquals("/", URL(page.urlWith("ABCD2345")).path)
        assertEquals("ABCD2345", URL(page.urlWith("ABCD2345")).ref)
    }

    @Test
    fun `without a session nothing can be sent or read`() {
        assertEquals(FORBIDDEN, request("GET", "transfer", session = "guess").status)
        assertEquals(FORBIDDEN, upload(video, session = "guess").status)
        assertEquals(FORBIDDEN, request("GET", "anything").status)
        assertNull(library.received)
    }

    @Test
    fun `the code lets one phone in, and the TV sees it`() {
        val code = page.state.code!!
        val session = connect()

        assertEquals(PhonePageState(code = null, knowsPhone = true, transfer = null), states.last())
        assertEquals(FORBIDDEN, claim(code).status)
        assertEquals("none", transferSeenBy(session).getString("status"))
        assertEquals(404, request("GET", "anything", session = session).status)
    }

    @Test
    fun `a phone from last time is let in without a code, and the TV sees it`() {
        assertFalse(page.state.knowsPhone)
        val session = connect()
        page.close()

        val later = mutableListOf<PhonePageState>()
        PhonePage(resources, InetAddress.getLoopbackAddress(), library, memory, later::add).use {
            assertTrue(it.state.knowsPhone)
            assertTrue("another phone may still scan", it.state.code != null)
            val connection = URL(it.url + "clips").openConnection() as HttpURLConnection
            connection.setRequestProperty("X-Loopivy-Session", session)
            assertEquals(200, connection.responseCode)
            assertNull(later.single().code)
        }
    }

    @Test
    fun `the phone sees what is on the TV`() {
        library.clips = listOf(TvClip("Mökki 🌊", 12, isWallpaper = false), TvClip("<b>", 34, isWallpaper = true))
        val answer = request("GET", "clips", session = connect())

        assertEquals("application/json; charset=utf-8", answer.header("Content-Type"))
        val clips = JSONArray(answer.text)
        assertEquals(2, clips.length())
        assertEquals("Mökki 🌊", clips.getJSONObject(0).getString("name"))
        assertEquals(false, clips.getJSONObject(0).getBoolean("wallpaper"))
        assertEquals("<b>", clips.getJSONObject(1).getString("name"))
        assertEquals(true, clips.getJSONObject(1).getBoolean("wallpaper"))
        assertEquals(FORBIDDEN, request("GET", "clips", session = "guess").status)
    }

    @Test
    fun `another phone replaces the first`() {
        val first = connect()
        page.renewCode()

        assertEquals(page.state.code, states.last().code)
        connect()
        assertEquals(FORBIDDEN, request("GET", "transfer", session = first).status)
    }

    @Test
    fun `another web site cannot use the TV's address under its own name`() {
        val answer = Socket(InetAddress.getLoopbackAddress(), URL(page.url).port).use {
            it.getOutputStream().write(httpHead("GET / HTTP/1.1", "Host: evil.example"))
            it.getInputStream().bufferedReader().readLine()
        }
        assertEquals("HTTP/1.1 403", answer.trim())
    }

    @Test
    fun `a request that is too long or not HTTP gets no answer`() {
        for (nonsense in listOf(httpHead("hello"), httpHead("GET / HTTP/1.1", "X: " + "x".repeat(9_000)))) {
            Socket(InetAddress.getLoopbackAddress(), URL(page.url).port).use {
                it.getOutputStream().write(nonsense)
                assertEquals(-1, runCatching { it.getInputStream().read() }.getOrDefault(-1))
            }
        }
        assertEquals(200, request("GET", "").status)
    }

    @Test
    fun `a clip arrives whole, with its name and progress on the TV`() {
        val session = connect()
        states.clear()

        assertEquals(200, upload(video, session, "Mökki 100% + aalto 🌊.mp4").status)

        val name = "Mökki 100% + aalto 🌊"
        assertEquals(name, library.receivedName)
        assertArrayEquals(video, library.received)
        val seen = states.map { it.transfer!! }
        assertEquals(Transfer.Receiving(name, 0), seen.first())
        assertEquals(listOf(Transfer.Checking(name), Transfer.Added(name)), seen.takeLast(2))
        val steps = seen.filterIsInstance<Transfer.Receiving>().map { it.percent }
        assertTrue("$steps", steps.size > 3 && steps == steps.distinct().sorted())
        assertEquals("added", transferSeenBy(session).getString("status"))
    }

    @Test
    fun `a file without a name still gets one`() {
        upload(video, connect(), "")
        assertEquals(resources.getString(R.string.transfer_unnamed), library.receivedName)
    }

    @Test
    fun `something that is not a video never reaches the library`() {
        for (file in listOf("<html>".toByteArray(), ByteArray(1_000), ByteArray(0))) {
            page.renewCode()
            val session = connect()
            upload(file, session)

            assertNull(library.received)
            assertEquals("failed", transferSeenBy(session).getString("status"))
            assertEquals("NotAVideoException", transferSeenBy(session).getString("reason"))
        }
    }

    @Test
    fun `when the library refuses a clip both screens say why`() {
        library.refuse = IOException("Too big")
        val session = connect()
        upload(video, session)

        assertEquals(Transfer.Failed("sea", "IOException"), states.last().transfer)
        assertEquals("IOException", transferSeenBy(session).getString("reason"))

        library.refuse = null
        upload(video, session)
        assertEquals("the next one is not held back", Transfer.Added("sea"), states.last().transfer)
    }

    @Test
    fun `a transfer can be cancelled on the TV`() {
        val session = connect()
        startUpload(session).use {
            waitFor { page.state.transfer is Transfer.Receiving }
            page.cancelTransfer()
            waitFor { !page.state.transfer.isRunning }
        }
        assertEquals(Transfer.Cancelled("sea"), page.state.transfer)
        assertEquals("cancelled", transferSeenBy(session).getString("status"))
        assertNull(library.received)
    }

    @Test
    fun `a phone that leaves in the middle does not block the next clip`() {
        val session = connect()
        startUpload(session).close()
        waitFor { page.state.transfer is Transfer.Failed }

        assertEquals(200, upload(video, session).status)
        assertEquals(Transfer.Added("sea"), page.state.transfer)
    }

    @Test
    fun `a second clip has to wait for the first`() {
        val session = connect()
        startUpload(session).use {
            waitFor { page.state.transfer is Transfer.Receiving }
            assertEquals(409, upload(video, session).status)
            assertTrue("the first goes on", page.state.transfer is Transfer.Receiving)
        }
    }

    @Test
    fun `a clip must say how big it is`() {
        val session = connect()
        Socket(InetAddress.getLoopbackAddress(), URL(page.url).port).use {
            it.getOutputStream().write(uploadHead(session, "Transfer-Encoding: chunked"))
            assertEquals("HTTP/1.1 411", it.getInputStream().bufferedReader().readLine().trim())
        }
    }

    @Test
    fun `closing the page ends a running transfer and stops answering`() {
        val session = connect()
        startUpload(session).use {
            waitFor { page.state.transfer is Transfer.Receiving }
            page.close()
            waitFor { !page.state.transfer.isRunning }
        }
        assertNull(library.received)
        assertThrows(ConnectException::class.java) { request("GET", "") }
    }

    @Test
    fun `closing the page hangs up on a phone that is not sending anything`() {
        Socket(InetAddress.getLoopbackAddress(), URL(page.url).port).use {
            it.getOutputStream().write("GET".toByteArray())
            it.soTimeout = 200
            assertThrows(SocketTimeoutException::class.java) { it.getInputStream().read() }

            page.close()
            it.soTimeout = 5_000
            assertEquals(-1, it.getInputStream().read())
        }
    }

    @Test
    fun `a second page finds a free port`() {
        PhonePage(resources, InetAddress.getLoopbackAddress(), library, memory) {}.use {
            assertTrue(it.url != page.url)
            assertEquals(200, (URL(it.url).openConnection() as HttpURLConnection).responseCode)
        }
    }

    private class Answer(val status: Int, val text: String, private val connection: HttpURLConnection) {
        fun header(name: String): String = connection.getHeaderField(name).orEmpty()
    }

    private fun request(
        method: String,
        path: String,
        session: String = "",
        headers: Map<String, String> = emptyMap(),
        body: ByteArray? = null,
    ): Answer {
        val connection = URL(page.url + path).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.setRequestProperty("X-Loopivy-Session", session)
        headers.forEach(connection::setRequestProperty)
        if (body != null) {
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(body.size)
            connection.outputStream.use { it.write(body) }
        }
        val status = connection.responseCode
        val stream = if (status < 400) connection.inputStream else connection.errorStream
        return Answer(status, stream?.use { String(it.readBytes()) }.orEmpty(), connection)
    }

    private fun claim(code: String) =
        request("POST", "session", headers = mapOf("X-Loopivy-Code" to code), body = ByteArray(0))

    private fun connect(): String = claim(page.state.code!!).text

    private fun transferSeenBy(session: String) = JSONObject(request("GET", "transfer", session = session).text)

    /** Like a browser: the answer may get lost when the TV hangs up early. */
    private fun upload(file: ByteArray, session: String, name: String = "sea.mp4"): Answer = try {
        request("POST", "clips", session, mapOf("X-Loopivy-Name" to android.net.Uri.encode(name)), file)
    } catch (_: IOException) {
        waitFor { !page.state.transfer.isRunning }
        request("GET", "transfer", session = session)
    }

    private fun uploadHead(session: String, length: String) = httpHead(
        "POST /clips HTTP/1.1",
        "Host: ${URL(page.url).authority}",
        "X-Loopivy-Session: $session",
        "X-Loopivy-Name: sea.mp4",
        length,
    )

    private fun httpHead(vararg lines: String): ByteArray =
        (lines.toList() + listOf("", "")).joinToString("\r\n").toByteArray()

    /** Sends the start of a clip and then nothing, as a phone that lost its Wi-Fi. */
    private fun startUpload(session: String): Socket {
        val socket = Socket(InetAddress.getLoopbackAddress(), URL(page.url).port)
        socket.getOutputStream().write(uploadHead(session, "Content-Length: ${video.size}"))
        socket.getOutputStream().write(video, 0, 100_000)
        return socket
    }

    private fun waitFor(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!condition()) {
            assertTrue("Still ${page.state} after 5 seconds", System.nanoTime() < deadline)
            Thread.sleep(5)
        }
    }

    private class FakeLibrary : ClipTarget {
        @Volatile var received: ByteArray? = null

        @Volatile var receivedName: String? = null

        @Volatile var refuse: IOException? = null

        override var clips: List<TvClip> = emptyList()

        override fun add(source: ClipSource, onProgress: (Long) -> Unit) {
            refuse?.let { throw it }
            val file = ByteArray(source.sizeBytes.toInt())
            var count = 0
            while (count < file.size) {
                val next = source.stream.read(file, count, minOf(8_192, file.size - count))
                if (next == -1) throw IOException("Cut off")
                count += next
                onProgress(count.toLong())
            }
            assertEquals("the stream ends with the clip", -1, source.stream.read())
            receivedName = source.name
            received = file
        }

        override fun explain(problem: IOException): String = problem.javaClass.simpleName
    }
}
