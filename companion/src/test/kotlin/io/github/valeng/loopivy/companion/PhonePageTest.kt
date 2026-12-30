package io.github.valeng.loopivy.companion

import android.text.TextUtils
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.core.NotEnoughSpaceException
import io.github.valeng.loopivy.core.Storage
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

private const val FORBIDDEN = 403

@RunWith(AndroidJUnit4::class)
internal class PhonePageTest : PhonePageFixture() {
    private val video = byteArrayOf(0, 0, 0, 24) + "ftypmp42".toByteArray() + ByteArray(300_000) { it.toByte() }

    @Test
    fun `the page opens without a code and runs only its own script`() {
        val answer = request("GET", "")

        assertEquals(200, answer.status)
        assertTrue(answer.text, answer.text.contains(resources.getString(R.string.page_title)))
        assertFalse("a text is missing", answer.text.contains("{{"))
        assertTrue(answer.header("Content-Security-Policy").contains("script-src 'self'"))
        assertEquals("no-store", answer.header("Cache-Control"))
        assertEquals("text/css; charset=utf-8", request("GET", "page.css").header("Content-Type"))
        val names = listOf("page", "time", "trim", "excerpt", "cipher", "network", "lists", "playlists", "schedules")
        for (script in names.map { "$it.js" }) {
            assertTrue(answer.text, answer.text.contains("src=\"$script\""))
            assertEquals("text/javascript; charset=utf-8", request("GET", script).header("Content-Type"))
        }
    }

    /** They share their names, so a second `let` with the same one stops a whole script. */
    @Test
    fun `the scripts of the page fit together`() {
        val names = Regex("""src="(\w+\.js)"""").findAll(request("GET", "").text).map { it.groupValues[1] }.toList()
        assertTrue("$names", "network.js" in names)
        val all = File.createTempFile("page", ".js")
        all.writeText(names.joinToString("\n") { request("GET", it).text })

        val node = ProcessBuilder("node", "--check", all.path).redirectErrorStream(true).start()
        val problem = node.inputStream.use { String(it.readBytes()) }
        assertTrue("Node ended", node.waitFor(30, TimeUnit.SECONDS))
        assertEquals("", problem)
        all.delete()
    }

    @Test
    fun `the page says what plays best on this TV`() {
        library.bestVideo = "HEVC (up to 4K, 60 fps)"

        val advice = resources.getString(R.string.page_best, "HEVC (up to 4K, 60 fps)")
        assertTrue(request("GET", "").text.contains(advice))
    }

    @Test
    fun `the page leaves the advice out when the TV does not say what it plays`() {
        assertFalse(request("GET", "").text.contains(resources.getString(R.string.page_best, "").trim()))
    }

    @Test
    fun `a report of a problem starts with the facts about this TV, also for a phone that cannot connect`() {
        library.facts = "Loopivy 1.2.3\nTV: Box <4K>"

        val page = request("GET", "").text
        assertTrue(page, page.contains("""<pre id="facts">Loopivy 1.2.3${'\n'}TV: Box &lt;4K&gt;</pre>"""))
        assertTrue(page, page.contains("""href="https://github.com/valeng/loopivy/issues/new""""))
    }

    @Test
    fun `the steps for shared folders are there, also for a phone that is not linked`() {
        val page = request("GET", "", session = "guess").text
        val steps = listOf(
            R.string.page_folders_title,
            R.string.page_folders_share,
            R.string.page_folders_private,
            R.string.page_folders_sharing,
            R.string.page_folders_firewall,
            R.string.page_folders_vpn,
            R.string.page_folders_password,
        )
        for (step in steps.map(resources::getString)) assertTrue(step, page.contains(TextUtils.htmlEncode(step)))
        assertFalse("every text is filled in", page.contains("{{"))
    }

    /** A phone can keep the page open while the TV gets an update. */
    @Test
    fun `an open page can see that the TV has another version of it`() {
        val shown = versionIn(request("GET", "").text)
        assertEquals("\"$shown\"", request("GET", "version").text)
        page.close()

        pageFor {}.use { assertEquals("the same page", shown, versionIn(URL(it.url).readText())) }
        library.facts = "Loopivy 9.9.9"
        pageFor {}.use { assertNotEquals(shown, versionIn(URL(it.url).readText())) }
    }

    private fun versionIn(html: String) = Regex("""data-version="(\w{64})"""").find(html)?.groupValues?.get(1)

    @Test
    fun `the QR address carries the code and the key where browsers do not send them`() {
        val address = URL(page.urlWith("ABCD2345"))
        assertEquals("/", address.path)
        assertEquals("ABCD2345", address.ref.substringBefore('.'))

        val key = address.ref.substringAfter('.')
        val other = URL(pageFor {}.use { it.urlWith("ABCD2345") })
        assertNotEquals("each code has its own", key, other.ref.substringAfter('.'))
        connect()
        assertEquals(key, memory.key)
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
        pageFor(later::add).use {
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
        library.clips = listOf(
            TvClip("a", "Mökki 🌊", 12, isChosen = true),
            TvClip("b", "<b>", 34, isWallpaper = true, spot = ClipSpot.DRIVE),
        )
        val answer = request("GET", "clips", session = connect())

        assertEquals("application/json; charset=utf-8", answer.header("Content-Type"))
        val clips = JSONArray(answer.text)
        assertEquals(2, clips.length())
        assertEquals("a", clips.getJSONObject(0).getString("id"))
        assertEquals("Mökki 🌊", clips.getJSONObject(0).getString("name"))
        assertEquals(false, clips.getJSONObject(0).getBoolean("wallpaper"))
        assertEquals(true, clips.getJSONObject(0).getBoolean("chosen"))
        assertEquals("<b>", clips.getJSONObject(1).getString("name"))
        assertEquals(true, clips.getJSONObject(1).getBoolean("wallpaper"))
        assertEquals(false, clips.getJSONObject(1).getBoolean("chosen"))
        assertEquals(listOf("tv", "drive"), List(2) { clips.getJSONObject(it).getString("spot") })
        assertEquals(FORBIDDEN, request("GET", "clips", session = "guess").status)
    }

    @Test
    fun `the phone sees how full the TV is`() {
        library.storage = Storage(clipsBytes = 20, freeBytes = 30, totalBytes = 100)

        val storage = JSONObject(request("GET", "storage", session = connect()).text)
        val parts = storage.keys().asSequence().associateWith(storage::getLong)
        assertEquals(mapOf("clips" to 20L, "other" to 50L, "free" to 30L), parts)
        assertEquals(FORBIDDEN, request("GET", "storage", session = "guess").status)
    }

    @Test
    fun `the phone gets a picture of each clip, when there is one`() {
        library.pictures["1"] = "a picture".toByteArray()
        val session = connect()

        val answer = request("GET", "picture", session, mapOf("X-Loopivy-Clip" to "1"))
        assertEquals(200, answer.status)
        assertEquals("a picture", answer.text)
        assertEquals("image/jpeg", answer.header("Content-Type"))
        assertEquals(404, request("GET", "picture", session, mapOf("X-Loopivy-Clip" to "2")).status)
        assertEquals(403, request("GET", "picture", headers = mapOf("X-Loopivy-Clip" to "1")).status)
    }

    @Test
    fun `the page brings its own drawings`() {
        for (path in listOf("mark.svg", "screen.svg")) {
            val answer = request("GET", path)
            assertEquals(200, answer.status)
            assertEquals("image/svg+xml; charset=utf-8", answer.header("Content-Type"))
            assertTrue(answer.text.startsWith("<svg "))
        }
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

    /** [upload] would ask again and hide it. */
    @Test
    fun `the phone gets an answer when its clip has arrived`() {
        assertEquals(200, request("POST", "clips", connect(), mapOf("X-Loopivy-Name" to "sea.mp4"), video).status)
    }

    @Test
    fun `both screens hear what the TV changed about a clip`() {
        val session = connect()
        library.change = "Shows as HLG."

        upload(video, session)

        assertEquals("Shows as HLG.", (page.state.transfer as Transfer.Added).change)
        val seen = transferSeenBy(session)
        assertEquals("added", seen.getString("status"))
        assertEquals("Shows as HLG.", seen.getString("reason"))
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
    fun `when the TV is full the transfer says how much room the clip needs`() {
        library.refuse = NotEnoughSpaceException(neededBytes = 200, freeBytes = 50)
        upload(video, connect())

        assertEquals(Transfer.Failed("sea", "NotEnoughSpaceException", neededBytes = 200), states.last().transfer)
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
        pageFor {}.use {
            assertTrue(it.url != page.url)
            assertEquals(200, (URL(it.url).openConnection() as HttpURLConnection).responseCode)
        }
    }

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

    /** Sends the start of a clip and then nothing, as a phone that lost its Wi-Fi. */
    private fun startUpload(session: String): Socket {
        val socket = Socket(InetAddress.getLoopbackAddress(), URL(page.url).port)
        socket.getOutputStream().write(uploadHead(session, "Content-Length: ${video.size}"))
        socket.getOutputStream().write(video, 0, 100_000)
        return socket
    }
}
