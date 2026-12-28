package io.github.valeng.loopivy

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.companion.Excerpt
import io.github.valeng.loopivy.companion.FakeWebsite
import io.github.valeng.loopivy.companion.FoundVideo
import io.github.valeng.loopivy.companion.YouTubeException
import io.github.valeng.loopivy.companion.YouTubeProblem
import io.github.valeng.loopivy.core.ClipDraft
import io.github.valeng.loopivy.media.cutPointsOf
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

private const val SECOND = 1_000_000L

/** What Loopivy fetches from YouTube by itself, with a script in the place of yt-dlp. */
@RunWith(AndroidJUnit4::class)
class YtDlpVideoTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val website = FakeWebsite()
    private val programs by lazy { folder.newFolder("programs") }
    private val fetched by lazy { File(folder.root, "fetched") }

    /** 20 seconds, which can be cut at every second one. */
    private val file = javaClass.classLoader!!.getResource("h264-in-pieces.mp4")!!.readBytes()
    private var availableAt = 0L
    private val ready = ReadyYtDlp()
    private val video by lazy {
        val ytDlp = YtDlp(programs, folder.newFolder(), "1", ready)
        YtDlpVideo(ytDlp, fetched, "address", website::open) { _, _, _, _ -> true }
    }

    @Before
    fun setUp() {
        for (name in listOf("libpython.zip.so", "libytdlp.zip.so")) {
            ZipOutputStream(File(programs, name).outputStream()).use { it.putNextEntry(ZipEntry("empty")) }
        }
        website.put("/video", file, "HTTP/1.1 206 Part\r\nContent-Range: bytes 0-${file.size - 1}/${file.size}")
    }

    @After
    fun tearDown() {
        video.close()
        ready.close()
        website.close()
    }

    @Test
    fun `gets a part, with what yt-dlp found out`() {
        val steps = mutableListOf<Long>()
        val clip = save(excerpt { steps += it })

        assertEquals("from 4 to 8", 4.0 * SECOND, cutPointsOf(clip).durationMicros.toDouble(), 0.2 * SECOND)
        assertEquals(listOf(file.size.toLong()), steps)
        assertTrue(website.requests.single().contains("User-Agent: Browser"))
    }

    @Test
    fun `waits until YouTube lets it in, and can be stopped then`() {
        availableAt = System.currentTimeMillis() / 1_000 + 60
        val stop = IOException("Stop")

        assertEquals(stop, assertThrows(IOException::class.java) { excerpt { throw stop } })
        assertTrue(website.requests.isEmpty())
    }

    @Test
    fun `says why YouTube did not give it`() {
        website.put("/video", byteArrayOf(), "HTTP/1.1 403 Forbidden")
        assertEquals(YouTubeProblem.BROKEN, assertThrows(YouTubeException::class.java) { excerpt {} }.problem)

        website.close()
        assertEquals(YouTubeProblem.NO_CONNECTION, assertThrows(YouTubeException::class.java) { excerpt {} }.problem)
    }

    @Test
    fun `asks for nothing once it was closed`() {
        lookUp()
        video.close()

        assertThrows(IOException::class.java) { excerpt {} }
        assertTrue(website.requests.isEmpty())
    }

    @Test
    fun `finds the largest still pictures, and gets them`() {
        val found = lookUp()
        assertEquals(20 * SECOND, found.durationMicros)
        val stills = found.stills!!
        assertEquals(listOf(320, 180, 3, 2, 2), stills.run { listOf(width, height, columns, rows, sheets) })
        assertEquals(2 * SECOND, stills.everyMicros)

        website.put("/sb/L3/M1.jpg?sqp=-oay==&sigh=rs%24A", byteArrayOf(1, 2, 3))
        assertArrayEquals(byteArrayOf(1, 2, 3), video.sheet(1))
        website.putWithoutSize("/sb/L3/M1.jpg?sqp=-oay==&sigh=rs%24A", byteArrayOf(4, 5))
        assertArrayEquals(byteArrayOf(4, 5), video.sheet(1))
        assertThrows(IOException::class.java) { video.sheet(0) }
    }

    @Test
    fun `a sheet that is far too large is not a sheet`() {
        website.put("/sb/L3/M1.jpg?sqp=-oay==&sigh=rs%24A", byteArrayOf(), "HTTP/1.1 200 OK\r\nContent-Length: 2000001")
        lookUp()

        assertThrows(YouTubeException::class.java) { video.sheet(1) }
    }

    @Test
    fun `a video can be without still pictures`() {
        assertNull(storyboardIn(JSONObject("{}")))
        assertNull(storyboardIn(JSONObject("""{"formats":[{"format_note":"storyboard","width":320}]}""")))
    }

    private fun excerpt(onFetch: (Long) -> Unit): ClipDraft {
        return video.excerpt(lookUp().versions.single(), Excerpt(5 * SECOND, 8 * SECOND), onFetch)
    }

    private fun lookUp(): FoundVideo {
        val answer = File(folder.root, "answer.json").apply { writeText("=${answer()}\n") }
        File(programs, "libpython.so").apply { writeText("#!/bin/sh\nread -r link\ncat $answer") }.setExecutable(true)
        return video.lookUp()
    }

    private fun save(draft: ClipDraft): File =
        folder.newFile().also { FileOutputStream(it).use(draft.writer::write) }

    private fun answer() = JSONObject(
        """{"title":"Sea","duration":20,"formats":[
            {"format_id":"sb1","format_note":"storyboard","width":80,"height":45,"columns":10,"rows":10,"fps":0.5,
             "fragments":[{"url":"https://i.example/small.jpg"}]},
            {"format_id":"sb0","format_note":"storyboard","width":320,"height":180,"columns":3,"rows":2,"fps":0.5,
             "fragments":[{"url":"https://i.example/sb/L3/M0.jpg"},
                          {"url":"https://i.example/sb/L3/M1.jpg?sqp=-oay==&sigh=rs%24A"}]},
            {"format_id":"136","width":1280,"height":720,"fps":25,"vcodec":"avc1.64001f","acodec":"none",
             "protocol":"https","filesize":${file.size},"available_at":$availableAt,
             "url":"${website.open("https://v.example/video").url}","http_headers":{"User-Agent":"Browser"}}]}""",
    )
}
