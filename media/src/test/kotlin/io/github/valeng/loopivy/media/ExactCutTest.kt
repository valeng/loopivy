package io.github.valeng.loopivy.media

import android.app.Application
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.MediaFormatUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLog

private const val SECOND = 1_000_000L

/**
 * The JVM has no video chip, so this cannot show that the pictures are right: only a TV can. It covers what is decided
 * before, and what happens when a TV cannot do it.
 */
@RunWith(AndroidJUnit4::class)
class ExactCutTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `copies the video when it can be cut at the wanted start`() {
        for (start in listOf(2 * SECOND, 2 * SECOND - 15_000, 2 * SECOND + 15_000)) {
            val file = folder.newFile()
            FileOutputStream(file).use { cut(H264_TURNED, start, 4 * SECOND).writeTo(it) {} }

            val original = framesOf(resource(H264_TURNED))
            val part = framesOf(file)
            assertEquals("from $start", 50, part.size)
            part.forEach { (time, bytes) -> assertTrue("$time", bytes == original[time + 2 * SECOND]) }
        }
    }

    @Test
    fun `makes the video anew when it cannot, and a TV without a video chip for that says so`() {
        listOf(H264_TURNED, HEVC_OPEN).forEach {
            FileOutputStream(folder.newFile()).use { output ->
                val problem = assertThrows(ExactCutException::class.java) {
                    cut(it, 3 * SECOND, 4 * SECOND).writeTo(output) {}
                }
                assertTrue("$it: ${problem.code}", problem.code.startsWith("ERROR_CODE_"))
                val logged = ShadowLog.getLogsForTag("Loopivy").last()
                assertSame("the TV's log says why", problem.cause, logged.throwable)
                output.fd.sync()
            }
        }
    }

    @Test
    fun `reads only the wanted part`() {
        listOf(H264_TURNED, HEVC_OPEN).forEach {
            val player = ExoPlayer.Builder(app, partReader()).build()
            player.setMediaItem(partOf(resource(it), 3 * SECOND, 4 * SECOND))
            player.prepare()
            while (player.duration == C.TIME_UNSET && player.playerError == null) {
                shadowOf(Looper.getMainLooper()).idleFor(10, TimeUnit.MILLISECONDS)
            }
            assertEquals(it, 1_000, player.duration)
            player.release()
        }
    }

    @Test
    fun `says how big it gets`() {
        val bytesPerSecond = 192L * 108 * 25 / 10 / 8
        assertEquals(bytesPerSecond, cut(H264_TURNED, 3 * SECOND, 4 * SECOND).sizeBytes)
        assertEquals(bytesPerSecond * 3 / 2, cut(H264_TURNED, 3 * SECOND, 4 * SECOND + SECOND / 2).sizeBytes)
    }

    @Test
    fun `a clip gets enough bits for its size and speed, but not many more than it had`() {
        val plenty = 100_000_000L
        assertEquals(6_220_800, bitsPerSecond(1920, 1080, 30, plenty))
        assertEquals("half the pictures", 3_110_400, bitsPerSecond(1920, 1080, 15, plenty))
        assertEquals("four times the pixels", 24_883_200, bitsPerSecond(3840, 2160, 30, plenty))
        assertEquals("the file does not say how fast", 6_220_800, bitsPerSecond(1920, 1080, null, plenty))
        assertEquals("a quiet scene", 3_000_000, bitsPerSecond(1920, 1080, 30, 1_500_000))
    }

    @Test
    fun `refuses what is not a video`() {
        val text = folder.newFile().apply { writeText("not a video") }
        assertThrows(ClipCutException::class.java) { exactCut(app, text, 0, SECOND) }
    }

    @OptIn(UnstableApi::class)
    private fun bitsPerSecond(width: Int, height: Int, framesPerSecond: Int?, original: Long): Int {
        val video = video(HEVC, width, height, framesPerSecond)
        return bitsPerSecond(MediaFormatUtil.createFormatFromMediaFormat(video), original)
    }

    private fun cut(name: String, startMicros: Long, endMicros: Long): Cut =
        exactCut(app, resource(name), startMicros, endMicros)
}
