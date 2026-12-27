package io.github.valeng.loopivy

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.companion.YouTubeNeed
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TvYouTubeTest {
    private val app = ApplicationProvider.getApplicationContext<LoopivyApp>()
    private var programs: File? = null
    private val formats = mutableListOf<String>()

    @Test
    fun `the notice comes first, once, and then the part`() {
        assertEquals(YouTubeNeed.NOTICE, youTube().need)
        youTube().agree()

        assertEquals("also after a restart", YouTubeNeed.PART, youTube().need)
        programs = File("programs")
        assertNull(youTube().need)
    }

    @Test
    fun `Android 6 cannot run yt-dlp, so nothing else is asked`() {
        assertEquals(YouTubeNeed.GUIDE, youTube(sdk = 23).need)
    }

    @Test
    fun `what the part unpacked goes when the part is gone`() {
        val left = File(app.noBackupFilesDir, "youtube/programs-1/usr").apply { mkdirs() }
        youTube().agree()
        programs = File("programs")
        assertNull(youTube().need)
        assertTrue(left.exists())

        programs = null
        assertEquals(YouTubeNeed.PART, youTube().need)
        assertFalse(left.exists())
    }

    @Test
    fun `the sharpest H264 that the TV plays is chosen, without sound when there is a choice`() {
        format("18", 640, 360, sound = "mp4a.40.2")
        format("136", 1280, 720)
        format("136-with-sound", 1280, 720, sound = "mp4a.40.2")
        format("299", 1920, 1080, speed = 60)
        format("137", 1920, 1080)

        assertEquals("299", chosen())
        assertEquals("137", chosen { _, _, speed -> speed <= 30 })
        assertEquals("136", chosen { width, _, _ -> width <= 1280 })
        assertNull(chosen { _, _, _ -> false })
    }

    @Test
    fun `an upright video counts by its short side`() {
        format("137", 1080, 1920)
        assertEquals("137", chosen())
    }

    @Test
    fun `formats that Loopivy cannot fetch in one piece are left out`() {
        format("too large", 3840, 2160)
        format("other codec", 1920, 1080, video = "vp9")
        format("in pieces", 1920, 1080, protocol = "m3u8_native")
        format("no size", 1920, 1080, size = "null")
        formats += """{"format_id":"storyboard","ext":"mhtml"}"""
        assertNull(chosen())

        format("18", 640, 360, sound = "mp4a.40.2")
        assertEquals("18", chosen())
        assertEquals(5_000L, bestFormatIn(video()) { _, _, _ -> true }?.sizeBytes)
    }

    private fun youTube(sdk: Int = 34) = TvYouTube(app, {}, { programs }, sdk)

    private fun chosen(plays: (Int, Int, Int) -> Boolean = { _, _, _ -> true }) = bestFormatIn(video(), plays)?.id

    private fun video() = JSONObject("""{"title":"Sea","formats":[${formats.joinToString()}]}""")

    private fun format(
        id: String,
        width: Int,
        height: Int,
        speed: Int = 30,
        video: String = "avc1.64001f",
        sound: String = "none",
        protocol: String = "https",
        size: String = "5000",
    ) {
        formats += """{"format_id":"$id","ext":"mp4","width":$width,"height":$height,"fps":$speed,"vcodec":"$video",
            |"acodec":"$sound","protocol":"$protocol","filesize":$size}""".trimMargin()
    }
}
