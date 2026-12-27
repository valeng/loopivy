package io.github.valeng.loopivy.companion

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.core.ClipSource
import java.io.IOException
import java.util.concurrent.CountDownLatch
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

private const val LINK = "https://youtu.be/aqz-KE-bpKQ?si=abc"

@RunWith(AndroidJUnit4::class)
internal class YouTubeTransferTest : PhonePageFixture() {
    private val video = byteArrayOf(0, 0, 0, 24) + "ftypmp42".toByteArray() + ByteArray(300_000) { it.toByte() }

    @Test
    fun `the TV looks for the video, gets it, and both screens can follow`() {
        val found = CountDownLatch(1)
        youTube.answer = {
            found.await()
            ClipSource("Sea", video.size.toLong(), video.inputStream())
        }
        val session = connect()

        assertEquals(202, send(session).status)
        waitFor { page.state.transfer is Transfer.Looking }
        val seen = transferSeenBy(session)
        assertEquals("running", seen.getString("status"))
        assertTrue(seen.getBoolean("looking"))
        assertFalse(seen.has("percent"))

        found.countDown()
        waitFor { page.state.transfer == Transfer.Added("Sea") }
        assertEquals("https://www.youtube.com/watch?v=aqz-KE-bpKQ", youTube.asked)
        assertArrayEquals(video, library.received)
        assertTrue(states.any { it.transfer == Transfer.Receiving("Sea", 0) })
        assertTrue("the program has ended", youTube.closed)
        assertTrue("YouTube was not asked for a file", website.requests.isEmpty())
    }

    @Test
    fun `nothing starts before the notice about rights was read`() {
        youTube.need = YouTubeNeed.NOTICE
        val session = connect()

        assertEquals(428, send(session).status)
        assertNull(youTube.asked)
        assertNull(page.state.transfer)

        assertEquals(403, request("POST", "youtube", "guess", body = ByteArray(0)).status)
        assertEquals(YouTubeNeed.NOTICE, youTube.need)
        assertEquals(200, request("POST", "youtube", session, body = ByteArray(0)).status)
        assertEquals(202, send(session).status)
    }

    @Test
    fun `without the part the TV shows how to add it`() {
        youTube.need = YouTubeNeed.PART

        assertEquals(424, send(connect()).status)
        assertEquals(1, youTube.offers)
        assertNull(youTube.asked)
    }

    @Test
    fun `a TV that cannot do it leads to the guide`() {
        youTube.need = YouTubeNeed.GUIDE

        assertEquals(501, send(connect()).status)
        assertEquals(0, youTube.offers)
    }

    @Test
    fun `other links need none of this`() {
        youTube.need = YouTubeNeed.NOTICE
        website.put("/sea.mp4", video)

        assertEquals(202, send(connect(), "https://videos.example/sea.mp4").status)
        waitFor { page.state.transfer == Transfer.Added("sea") }
    }

    @Test
    fun `a failure says why, and leads to the guide`() {
        val session = connect()
        send(session)
        waitFor { !page.state.transfer.isRunning }

        assertEquals(YouTubeProblem.BROKEN, (page.state.transfer as Transfer.Failed).youTube)
        assertTrue(transferSeenBy(session).getBoolean("guide"))
        assertNull(library.received)
    }

    @Test
    fun `a failure of the TV itself has nothing to do with YouTube`() {
        youTube.answer = { ClipSource("Sea", video.size.toLong(), video.inputStream()) }
        library.refuse = IOException("Too big")
        val session = connect()
        send(session)

        waitFor { page.state.transfer == Transfer.Failed("Sea", "IOException") }
        assertFalse(transferSeenBy(session).getBoolean("guide"))
    }

    @Test
    fun `cancelling ends the look, and closing the page too`() {
        for (end in listOf(page::cancelTransfer, page::close)) {
            youTube.closed = false
            youTube.answer = {
                waitFor { youTube.closed }
                throw IOException("Ended")
            }
            assertEquals(202, send(connect()).status)
            waitFor { page.state.transfer is Transfer.Looking }

            end()
            waitFor { page.state.transfer is Transfer.Cancelled }
            if (end == page::cancelTransfer) page.renewCode()
        }
    }

    private fun send(session: String, link: String = LINK) =
        request("POST", "link", session, body = link.toByteArray())
}
