package io.github.valeng.loopivy.companion

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.net.URL
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

private const val LINK = "https://videos.example/sea.mp4"

@RunWith(AndroidJUnit4::class)
internal class LinkTransferTest : PhonePageFixture() {
    private val video = byteArrayOf(0, 0, 0, 24) + "ftypmp42".toByteArray() + ByteArray(300_000) { it.toByte() }

    @Test
    fun `the TV gets the video behind a link by itself, with progress on both screens`() {
        website.put("/sea.mp4", video)
        val session = connect()
        states.clear()

        assertEquals(202, sendLink(session, " $LINK ").status)
        waitFor { page.state.transfer == Transfer.Added("sea") }

        assertArrayEquals(video, library.received)
        assertEquals("sea", library.receivedName)
        val steps = states.map { it.transfer }.filterIsInstance<Transfer.Receiving>().map { it.percent }
        assertTrue("$steps", steps.first() == 0 && steps.size > 3 && steps == steps.sorted())
        assertEquals("added", transferSeenBy(session).getString("status"))
        assertTrue("compressed answers hide the size", "Accept-Encoding: identity" in website.requests.single())
    }

    @Test
    fun `the phone sees how far the TV is`() {
        website.stalls = true
        website.put("/sea.mp4", video, "HTTP/1.1 200 OK\r\nContent-Length: ${video.size * 2}")
        val session = connect()
        sendLink(session)
        waitFor { page.state.transfer == Transfer.Receiving("sea", 50) }

        assertEquals("running", transferSeenBy(session).getString("status"))
        assertEquals(50, transferSeenBy(session).getInt("percent"))
    }

    @Test
    fun `a link without a session is refused`() {
        assertEquals(403, sendLink("guess").status)
        assertTrue(website.requests.isEmpty())
    }

    @Test
    fun `a website can send the TV on to the video`() {
        website.put("/sea.mp4", byteArrayOf(), "HTTP/1.1 302 Found\r\nLocation: files/1?key=a%2Fb")
        website.put("/files/1?key=a%2Fb", video)
        sendLink(connect())

        waitFor { page.state.transfer == Transfer.Added("sea") }
    }

    @Test
    fun `the TV does not follow a website in circles or to an unsafe address`() {
        website.put("/sea.mp4", byteArrayOf(), "HTTP/1.1 302 Found\r\nLocation: /sea.mp4")
        failsWith(LinkProblem.REFUSED)
        assertTrue("${website.requests.size}", website.requests.size in 2..10)

        website.put("/sea.mp4", byteArrayOf(), "HTTP/1.1 302 Found\r\nLocation: http://videos.example/sea.mp4")
        failsWith(LinkProblem.REFUSED)
        website.put("/sea.mp4", byteArrayOf(), "HTTP/1.1 302 Found")
        failsWith(LinkProblem.REFUSED)
    }

    @Test
    fun `each problem with a link has its own reason, and adds nothing`() {
        failsWith(LinkProblem.NOT_A_LINK, "http://videos.example/sea.mp4")
        assertTrue("nothing was asked for", website.requests.isEmpty())
        failsWith(LinkProblem.REFUSED, "https://videos.example/gone.mp4")

        website.put("/sea.mp4", "<!DOCTYPE html>".toByteArray())
        failsWith(LinkProblem.NOT_A_VIDEO)
        website.put("/sea.mp4", video, "HTTP/1.1 200 OK")
        failsWith(LinkProblem.NO_SIZE)
        website.put("/sea.mp4", video, "HTTP/1.1 200 OK\r\nContent-Length: ${video.size + 1}")
        failsWith(LinkProblem.CONNECTION_LOST)
        website.close()
        failsWith(LinkProblem.CONNECTION_LOST)
    }

    @Test
    fun `when the library refuses the clip both screens say why`() {
        website.put("/sea.mp4", video)
        library.refuse = IOException("Too big")
        sendLink(connect())

        waitFor { page.state.transfer == Transfer.Failed("sea", "IOException") }
    }

    @Test
    fun `a download can be cancelled on the TV and on the phone, and does not block the next clip`() {
        website.stalls = true
        website.put("/sea.mp4", video, "HTTP/1.1 200 OK\r\nContent-Length: ${video.size * 2}")
        val session = connect()

        val onTv: () -> Unit = { page.cancelTransfer() }
        val onPhone: () -> Unit = { assertEquals(200, request("DELETE", "transfer", session).status) }
        for (cancel in listOf(onTv, onPhone)) {
            assertEquals(202, sendLink(session).status)
            waitFor { page.state.transfer == Transfer.Receiving("sea", 50) }
            assertEquals("one clip at a time", 409, sendLink(session).status)

            cancel()
            waitFor { page.state.transfer == Transfer.Cancelled("sea") }
        }
        assertNull(library.received)
    }

    @Test
    fun `cancelling before the website has answered adds nothing`() {
        website.put("/sea.mp4", video)
        website.beforeOpening = { page.cancelTransfer() }
        sendLink(connect())

        waitFor { page.state.transfer == Transfer.Cancelled("sea") }
        assertNull(library.received)
    }

    @Test
    fun `closing the page ends a download`() {
        website.stalls = true
        website.put("/sea.mp4", video, "HTTP/1.1 200 OK\r\nContent-Length: ${video.size * 2}")
        sendLink(connect())
        waitFor { page.state.transfer == Transfer.Receiving("sea", 50) }

        page.close()
        waitFor { page.state.transfer == Transfer.Cancelled("sea") }
    }

    @Test
    fun `a text that is far too long is not read`() {
        val session = connect()
        Socket(InetAddress.getLoopbackAddress(), URL(page.url).port).use {
            val host = "Host: ${URL(page.url).authority}"
            it.getOutputStream().write(
                httpHead("POST /link HTTP/1.1", host, "X-Loopivy-Session: $session", "Content-Length: 5000"),
            )
            assertEquals("HTTP/1.1 413", it.getInputStream().bufferedReader().readLine().trim())
        }
    }

    private fun sendLink(session: String, link: String = LINK) =
        request("POST", "link", session, body = link.toByteArray())

    private fun failsWith(problem: LinkProblem, link: String = LINK) {
        page.renewCode()
        val session = connect()
        assertEquals(202, sendLink(session, link).status)
        waitFor { !page.state.transfer.isRunning }

        assertEquals(link, problem.name, transferSeenBy(session).getString("reason"))
        assertNull(library.received)
    }
}
