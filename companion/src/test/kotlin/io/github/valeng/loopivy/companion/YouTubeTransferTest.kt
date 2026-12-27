package io.github.valeng.loopivy.companion

import androidx.test.ext.junit.runners.AndroidJUnit4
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

    private val small = VideoVersion("136", lines = 720, speed = 30, sizeBytes = video.size.toLong())
    private val large = VideoVersion("315", lines = 2160, speed = 60, sizeBytes = 2_000_000_000)

    private val stills =
        Stills(width = 160, height = 90, columns = 5, rows = 4, sheets = 2, everyMicros = 2_000_000)
    private val sea = FoundVideo("Sea", listOf(large, small), durationMicros = 65_000_000, stills)

    @Test
    fun `the TV looks for the video, and the phone gets what there is to choose from`() {
        val found = CountDownLatch(1)
        youTube.look = {
            found.await()
            sea
        }
        library.roomBytes = 1_000_000_000
        val session = connect()

        assertEquals(202, send(session).status)
        waitFor { page.state.transfer is Transfer.Looking }
        val seen = transferSeenBy(session)
        assertEquals("running", seen.getString("status"))
        assertTrue(seen.getBoolean("looking"))
        assertFalse(seen.has("percent"))

        found.countDown()
        waitFor { page.state.transfer is Transfer.Found }
        assertEquals("https://www.youtube.com/watch?v=aqz-KE-bpKQ", youTube.asked)
        val answer = transferSeenBy(session)
        assertEquals("found", answer.getString("status"))
        assertEquals("Sea", answer.getString("name"))
        assertEquals(
            """[{"id":"315","lines":2160,"speed":60,"bytes":2000000000},""" +
                """{"id":"136","lines":720,"speed":30,"bytes":${video.size}}]""",
            answer.getJSONArray("versions").toString(),
        )
        assertEquals(1_000_000_000, answer.getLong("room"))
        assertEquals(65_000_000, answer.getLong("duration"))
        assertEquals(
            """{"width":160,"height":90,"columns":5,"rows":4,"sheets":2,"every":2000000}""",
            answer.getJSONObject("stills").toString(),
        )
        assertNull("nothing is fetched yet", youTube.fetched)
        assertFalse("the look is still of use", youTube.closed)
    }

    @Test
    fun `the TV gets the chosen version, and both screens can follow`() {
        val session = find()

        assertEquals(202, choose(session, "136").status)
        waitFor { page.state.transfer == Transfer.Added("Sea") }
        assertEquals(small, youTube.fetched)
        assertArrayEquals(video, library.received)
        assertTrue(states.any { it.transfer == Transfer.Receiving("Sea", 0) })
        assertTrue("the program has ended", youTube.closed)
        assertTrue("YouTube was not asked for a file", website.requests.isEmpty())
    }

    @Test
    fun `the TV gets only the chosen part, and names the clip after it`() {
        // 5 of 65 seconds, and up to 5 more to where the video can be cut.
        youTube.steps = listOf(0, small.sizeBytes / 13, small.sizeBytes / 13 * 2, small.sizeBytes)
        val session = find()

        assertEquals(202, choose(session, "136", 10_000_000, 15_000_000).status)
        waitFor { page.state.transfer == Transfer.Added("Sea 0:10–0:15") }
        assertEquals(small, youTube.fetched)
        assertEquals(Excerpt(10_000_000, 15_000_000), youTube.excerpt)
        assertArrayEquals(video, library.received)
        assertEquals("Sea 0:10–0:15", library.receivedName)
        val percents = states.mapNotNull { (it.transfer as? Transfer.Receiving)?.percent }.distinct()
        assertEquals("never done before it is written", listOf(0, 49, 99), percents)
        assertTrue(states.any { it.transfer is Transfer.Checking })
        assertTrue("the program has ended", youTube.closed)
    }

    @Test
    fun `a part that needs too much room stops on the way`() {
        library.roomBytes = 50_000
        youTube.steps = listOf(20_000, 40_000, 60_000, 80_000)
        choose(find(), "136", 0, 5_000_000)

        waitFor { page.state.transfer is Transfer.Failed }
        assertNull(library.received)
        assertTrue(youTube.closed)
    }

    @Test
    fun `a part can be cancelled`() {
        val session = find()
        youTube.fetch = {
            waitFor { youTube.closed }
            throw IOException("Ended")
        }
        choose(session, "136", 0, 5_000_000)
        waitFor { page.state.transfer is Transfer.Receiving }

        page.cancelTransfer()
        waitFor { page.state.transfer == Transfer.Cancelled("Sea 0:00–0:05") }
        assertNull(library.received)
    }

    @Test
    fun `a part has to be in the video`() {
        val session = find()

        for ((start, end) in listOf(-1L to 5L, 5L to 5L, 6L to 5L, 0L to 65_000_001L)) {
            assertEquals("$start to $end", 400, choose(session, "136", start, end).status)
        }
        assertEquals(400, request("POST", "version", session, body = "136".toByteArray()).status)
        assertNull(youTube.fetched)
        assertTrue(page.state.transfer is Transfer.Found)
    }

    @Test
    fun `the phone gets the still pictures through the TV, only for what was found`() {
        youTube.sheets[1] = byteArrayOf(1, 2, 3)
        val session = connect()
        assertEquals("nothing was looked up", 404, sheet(session, "1").status)

        find(session)
        assertEquals(200, sheet(session, "1").status)
        assertEquals("YouTube did not give it", 404, sheet(session, "0").status)
        for (wrong in listOf("-1", "2", "", "x")) assertEquals(wrong, 404, sheet(session, wrong).status)
        assertEquals(403, sheet("guess", "1").status)
        assertTrue(page.state.transfer is Transfer.Found)
    }

    @Test
    fun `a video without still pictures can still be chosen from`() {
        youTube.look = { FoundVideo("Sea", listOf(small), durationMicros = 65_000_000, stills = null) }
        val session = connect()
        send(session)
        waitFor { page.state.transfer is Transfer.Found }

        assertFalse(transferSeenBy(session).has("stills"))
        assertEquals(404, sheet(session, "0").status)
    }

    @Test
    fun `only what was found can be chosen, and only by the linked phone`() {
        val session = connect()
        assertEquals("nothing was looked up", 410, choose(session, "136").status)

        find(session)
        assertEquals(410, choose(session, "137").status)
        assertEquals(403, choose("guess", "136").status)
        assertNull(youTube.fetched)
        assertTrue(page.state.transfer is Transfer.Found)
    }

    @Test
    fun `another clip can come first, and then the look is forgotten`() {
        val session = find()
        website.put("/wave.mp4", video)

        assertEquals(202, send(session, "https://videos.example/wave.mp4").status)
        waitFor { page.state.transfer == Transfer.Added("wave") }
        assertEquals(410, choose(session, "136").status)
    }

    @Test
    fun `choosing nothing ends it`() {
        val session = find()

        assertEquals(200, request("DELETE", "transfer", session).status)
        assertEquals(Transfer.Cancelled("Sea"), page.state.transfer)
        assertEquals(410, choose(session, "136").status)
        assertNull(youTube.fetched)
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
        assertTrue(youTube.closed)
    }

    @Test
    fun `a download that fails leads to the guide too`() {
        val session = find()
        youTube.fetch = { throw YouTubeException(YouTubeProblem.NO_CONNECTION) }
        choose(session, "136")

        waitFor { page.state.transfer is Transfer.Failed }
        assertTrue(transferSeenBy(session).getBoolean("guide"))
        assertTrue(youTube.closed)
    }

    @Test
    fun `a failure of the TV itself has nothing to do with YouTube`() {
        library.refuse = IOException("Too big")
        val session = find()
        choose(session, "136")

        waitFor { page.state.transfer == Transfer.Failed("Sea", "IOException") }
        assertFalse(transferSeenBy(session).getBoolean("guide"))
    }

    @Test
    fun `cancelling ends the look, and closing the page too`() {
        for (end in listOf(page::cancelTransfer, page::close)) {
            youTube.closed = false
            youTube.look = {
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

    /** Up to where the user can choose. */
    private fun find(session: String = connect()): String {
        youTube.look = { sea }
        youTube.fetch = video::inputStream
        assertEquals(202, send(session).status)
        waitFor { page.state.transfer is Transfer.Found }
        return session
    }

    private fun choose(session: String, id: String) =
        request("POST", "version", session, body = """{"id":"$id"}""".toByteArray())

    private fun choose(session: String, id: String, start: Long, end: Long) =
        request("POST", "version", session, body = """{"id":"$id","start":$start,"end":$end}""".toByteArray())

    private fun sheet(session: String, number: String) =
        request("GET", "stills", session, headers = mapOf("X-Loopivy-Sheet" to number))

    private fun send(session: String, link: String = LINK) =
        request("POST", "link", session, body = link.toByteArray())
}
