package io.github.valeng.loopivy.companion

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.io.IOException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

private const val BAD_REQUEST = 400
private const val FORBIDDEN = 403
private const val NOT_FOUND = 404
private const val CONFLICT = 409

/** Looking at a clip on the phone, and cutting it on the TV. */
@RunWith(AndroidJUnit4::class)
internal class TrimTest : PhonePageFixture() {
    @get:Rule
    val folder = TemporaryFolder()

    private val text = "\u0000\u0000\u0000\u0018ftypmp42" + "0123456789".repeat(20_000)
    private val name = "Sea 0:02–0:04"

    @Before
    fun setUp() {
        library.clips = listOf(TvClip("sea", "Sea", text.length.toLong(), isWallpaper = false))
        library.files["sea"] = file(text)
    }

    @Test
    fun `the phone learns where the clip can be cut, and gets an address to play it`() {
        val clip = open(connect())

        assertEquals(6_000_000, clip.getLong("duration"))
        assertEquals("[0,2000000]", clip.getJSONArray("starts").toString())
        assertTrue("may start anywhere", clip.getBoolean("exact"))
        val video = request("GET", clip.getString("video"))
        assertEquals(200, video.status)
        assertEquals(text, video.text)
        assertEquals("video/mp4", video.header("Content-Type"))
        assertEquals("bytes", video.header("Accept-Ranges"))
        assertTrue(request("GET", "").header("Content-Security-Policy").contains("media-src 'self'"))
    }

    @Test
    fun `a browser can jump in the video`() {
        val video = open(connect()).getString("video")
        val size = text.length
        mapOf(
            "bytes=0-" to 0..<size,
            "bytes=12-14" to 12..14,
            "bytes=150000-" to 150_000..<size,
            "bytes=-5" to size - 5..<size,
            "bytes=-999999999" to 0..<size,
            "bytes=10-999999999" to 10..<size,
        ).forEach { (range, part) ->
            val answer = request("GET", video, headers = mapOf("Range" to range))
            assertEquals(range, 206, answer.status)
            assertEquals(range, "bytes ${part.first}-${part.last}/$size", answer.header("Content-Range"))
            assertEquals(range, text.substring(part), answer.text)
        }
    }

    @Test
    fun `a range that makes no sense gets the whole video, and one after the end gets nothing`() {
        val video = open(connect()).getString("video")
        for (range in listOf("bytes=-", "bytes=9-3", "lines=1-2", "bytes=1-2,5-6", "bytes=99999999999999999999-")) {
            assertEquals(range, 200, request("GET", video, headers = mapOf("Range" to range)).status)
        }
        for (range in listOf("bytes=${text.length}-", "bytes=-0")) {
            val answer = request("GET", video, headers = mapOf("Range" to range))
            assertEquals(range, 416, answer.status)
            assertEquals(range, "bytes */${text.length}", answer.header("Content-Range"))
        }
    }

    @Test
    fun `the browser hears what kind of video it is`() {
        val session = connect()
        val types = mapOf("\u001aE" to "video/webm", "G" + "x".repeat(20) to "video/mp2t", "" to "video/mp4")
        types.forEach { (start, type) ->
            library.files["sea"] = file(start)
            assertEquals(type, request("GET", open(session).getString("video")).header("Content-Type"))
        }
    }

    @Test
    fun `only the linked phone can look, and only at the clip it opened last`() {
        val session = connect()
        assertEquals(FORBIDDEN, request("GET", "trim", "guess", mapOf("X-Loopivy-Clip" to "sea")).status)
        assertEquals(FORBIDDEN, request("GET", "video/").status)
        assertEquals(FORBIDDEN, request("GET", "video/guess").status)

        val first = open(session).getString("video")
        val second = open(session).getString("video")
        assertNotEquals(first, second)
        assertEquals(FORBIDDEN, request("GET", first).status)
        assertEquals(200, request("GET", second).status)

        page.renewCode()
        assertEquals("the phone was sent away", FORBIDDEN, request("GET", second).status)
    }

    @Test
    fun `a clip that was deleted on the TV cannot be opened, played or cut`() {
        val session = connect()
        val video = open(session).getString("video")
        library.clips = emptyList()
        library.files.clear()

        assertEquals(NOT_FOUND, request("GET", "trim", session, mapOf("X-Loopivy-Clip" to "sea")).status)
        assertEquals(NOT_FOUND, request("GET", video).status)
        assertEquals(NOT_FOUND, trim(session).status)
        assertNull(page.state.transfer)
    }

    @Test
    fun `a clip that cannot be cut says why when it is opened`() {
        library.refuse = IOException("odd")
        val answer = request("GET", "trim", connect(), mapOf("X-Loopivy-Clip" to "sea"))
        assertEquals(422, answer.status)
        assertEquals("IOException", answer.text)
    }

    @Test
    fun `the TV cuts the clip, and both screens follow it`() {
        val session = connect()
        states.clear()
        assertEquals(202, trim(session).status)
        waitFor { page.state.transfer == Transfer.Added(name) }

        assertEquals(Trim("sea", name, 2_000_000, 4_000_000), library.trimmed)
        assertEquals(
            listOf(
                Transfer.Trimming(name, 0),
                Transfer.Trimming(name, 50),
                Transfer.Checking(name),
                Transfer.Added(name),
            ),
            states.map { it.transfer },
        )
        assertEquals("added", transferSeenBy(session).getString("status"))
    }

    @Test
    fun `the phone can ask for an exact start`() {
        val session = connect()
        val exact = JSONObject(cut(1_500_000, 4_000_000)).put("exact", true).toString()
        assertEquals(202, request("POST", "trim", session, body = exact.toByteArray()).status)
        waitFor { page.state.transfer is Transfer.Added }

        assertEquals(Trim("sea", "Sea 0:01–0:04", 1_500_000, 4_000_000, isExact = true), library.trimmed)
    }

    @Test
    fun `a cut can be cancelled, and nothing else runs meanwhile`() {
        val session = connect()
        library.duringTrim = {
            assertEquals(50, transferSeenBy(session).getInt("percent"))
            assertEquals(CONFLICT, trim(session).status)
            assertEquals(200, request("DELETE", "transfer", session).status)
        }
        trim(session)
        waitFor { page.state.transfer == Transfer.Cancelled(name) }
        assertNull(library.trimmed)
    }

    @Test
    fun `when the cut fails both screens say why, and the next one goes on`() {
        val session = connect()
        library.refuse = IOException("full")
        trim(session)
        waitFor { page.state.transfer == Transfer.Failed(name, "IOException") }

        library.refuse = null
        trim(session)
        waitFor { page.state.transfer == Transfer.Added(name) }
    }

    @Test
    fun `a request that is not a part of a clip is refused`() {
        val session = connect()
        for (body in listOf("", "nonsense", "{}", cut(start = 4, end = 4), cut(start = -1, end = 4))) {
            assertEquals(body, BAD_REQUEST, request("POST", "trim", session, body = body.toByteArray()).status)
        }
        assertEquals(413, request("POST", "trim", session, body = ByteArray(5_000)).status)
        assertNull(page.state.transfer)
    }

    private fun file(text: String): File =
        folder.newFile().apply { writeText(text, Charsets.ISO_8859_1) }

    private fun open(session: String) =
        JSONObject(request("GET", "trim", session, mapOf("X-Loopivy-Clip" to "sea")).text)

    private fun trim(session: String) =
        request("POST", "trim", session, body = cut(2_000_000, 4_000_000).toByteArray())

    private fun cut(start: Long, end: Long) =
        JSONObject().put("clip", "sea").put("start", start).put("end", end).toString()
}
