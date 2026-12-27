package io.github.valeng.loopivy

import android.media.MediaFormat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.companion.VideoVersion
import io.github.valeng.loopivy.companion.YouTubeNeed
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

private const val VP9 = MediaFormat.MIMETYPE_VIDEO_VP9

@RunWith(AndroidJUnit4::class)
class TvYouTubeTest {
    @get:Rule
    val folder = TemporaryFolder()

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
        val left = File(app.noBackupFilesDir, "youtube/cache").apply { mkdirs() }
        programs = File("programs")
        youTube().agree()
        assertNull(youTube().need)
        assertTrue(left.exists())

        programs = null
        assertEquals(YouTubeNeed.PART, youTube().need)
        assertFalse(left.exists())
    }

    @Test(timeout = 20_000)
    fun `YouTube is asked for nothing before the user agreed, and then gets ready`() {
        val asked = File(folder.root, "asked.txt")
        programs = folder.newFolder("programs").also { programs ->
            for (name in listOf("libpython.zip.so", "libytdlp.zip.so")) {
                ZipOutputStream(File(programs, name).outputStream()).use { it.putNextEntry(ZipEntry("empty")) }
            }
            val python = File(programs, "libpython.so")
            python.writeText("#!/bin/sh\necho x >> $asked\nread -r link")
            python.setExecutable(true)
        }

        youTube().use { youTube ->
            youTube.prepare()
            Thread.sleep(500)
            assertFalse(asked.exists())

            youTube.agree()
            while (!asked.exists()) Thread.sleep(10)
        }
        asked.delete()
        youTube().use { youTube ->
            youTube.prepare()
            while (!asked.exists()) Thread.sleep(10)
        }
    }

    @Test
    fun `offers each resolution once, the sharpest first`() {
        format("18", 640, 360, sound = "mp4a.40.2")
        format("135", 854, 480)
        format("136", 1280, 720)
        format("299", 1920, 1080, speed = 60, size = "9000")
        vp9("315", 3840, 2160, speed = 60)
        vp9("308", 2560, 1440, speed = 60)

        assertEquals(listOf("315", "308", "299", "136", "135"), offered().map { it.id })
        assertEquals(listOf(2160, 1440, 1080, 720, 480), offered().map { it.lines })
        assertEquals(VideoVersion("299", lines = 1080, speed = 60, sizeBytes = 9_000), offered()[2])
    }

    @Test
    fun `of each resolution it takes the smoothest, then H264, then the one without sound`() {
        format("136", 1280, 720)
        format("136-with-sound", 1280, 720, sound = "mp4a.40.2")
        vp9("247", 1280, 720)
        format("137", 1920, 1080)
        format("299", 1920, 1080, speed = 60)
        vp9("303", 1920, 1080, speed = 60)

        assertEquals(listOf("299", "136"), offered().map { it.id })
        assertEquals(listOf("137", "136"), offered { _, _, speed -> speed <= 30 }.map { it.id })
        val onlyVp9Fast = versionsIn(video()) { kind, _, _, speed -> speed <= 30 || kind == VP9 }
        assertEquals(listOf("303", "136"), onlyVp9Fast.map { it.id })
    }

    @Test
    fun `offers only what the TV plays`() {
        format("136", 1280, 720)
        vp9("315", 3840, 2160)

        assertEquals(listOf("136"), offered { width, _, _ -> width <= 1920 }.map { it.id })
        assertEquals(emptyList<VideoVersion>(), offered { _, _, _ -> false })
    }

    @Test
    fun `the blurry ones only show when there is nothing else`() {
        format("133", 426, 240)
        format("134", 640, 360)
        assertEquals(listOf(360, 240), offered().map { it.lines })

        format("135", 854, 480)
        assertEquals(listOf(480), offered().map { it.lines })
    }

    @Test
    fun `an upright or a wide video counts like a normal one`() {
        format("137", 1080, 1920)
        format("136", 1280, 534)

        assertEquals(listOf(1080, 720), offered().map { it.lines })
    }

    @Test
    fun `formats that Loopivy cannot use are left out`() {
        format("other codec", 1920, 1080, video = "av01.0.08M.08")
        format("HDR", 1920, 1080, video = "vp09.02.51.10.01.09.16.09.00", ending = "webm")
        format("in pieces", 1920, 1080, protocol = "m3u8_native")
        format("no size", 1920, 1080, size = "null")
        formats += """{"format_id":"storyboard","ext":"mhtml"}"""
        assertEquals(emptyList<VideoVersion>(), offered())

        format("136", 1280, 720)
        assertEquals(listOf("136"), offered().map { it.id })
    }

    private fun youTube(sdk: Int = 34) = TvYouTube(app, {}, { programs }, sdk)

    private fun offered(plays: (Int, Int, Int) -> Boolean = { _, _, _ -> true }) =
        versionsIn(video()) { _, width, height, speed -> plays(width, height, speed) }

    private fun vp9(id: String, width: Int, height: Int, speed: Int = 30) =
        format(id, width, height, speed, video = "vp9", ending = "webm")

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
        ending: String = "mp4",
    ) {
        formats += """{"format_id":"$id","ext":"$ending","width":$width,"height":$height,"fps":$speed,"vcodec":"$video",
            |"acodec":"$sound","protocol":"$protocol","filesize":$size}""".trimMargin()
    }
}
