package io.github.valeng.loopivy.media

import android.media.MediaFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import org.robolectric.shadows.ShadowMediaCodec

private const val SECOND = 1_000_000L
private const val FILMED_UPRIGHT = "h264-4k-turned.mp4"

/** The encoder is the real one, built for this computer. The decoder is a fake: only a TV shows the pictures. */
@RunWith(AndroidJUnit4::class)
@Config(shadows = [ShadowPictureDecoder::class])
class ExactCutTest {
    @get:Rule
    val folder = TemporaryFolder()

    @After
    fun forgetDecoders() {
        ShadowMediaCodec.clearCodecs()
        ShadowPictureDecoder.frame = null
    }

    @Test
    fun `copies the video when it can be cut at the wanted start`() {
        for (start in listOf(2 * SECOND, 2 * SECOND - 15_000, 2 * SECOND + 15_000)) {
            val part = framesOf(written(exactCut(resource(H264_TURNED), start, 4 * SECOND)))

            val original = framesOf(resource(H264_TURNED))
            assertEquals("from $start", 50, part.size)
            part.forEach { (time, bytes) -> assertTrue("$time", bytes == original[time + 2 * SECOND]) }
        }
    }

    @Test
    fun `makes the video anew when it cannot, with every frame of the part`() {
        addPictureDecoder()
        ShadowPictureDecoder.frame = { frameOf(color = ::someColors) }
        val progress = mutableListOf<Long>()
        val cut = exactCut(resource(FILMED_UPRIGHT), 200_000, 800_000)
        val file = written(cut, progress::add)

        assertEquals((0L until 600_000L step 100_000L).toList(), framesOf(file).keys.sorted())
        val video = formatsOf(file).single()
        assertEquals(H264, video.mimeType)
        assertEquals(3840 to 2160, video.width to video.height)
        val turned = formatsOf(resource(FILMED_UPRIGHT)).single().getInteger(MediaFormat.KEY_ROTATION)
        assertEquals("the right way up", turned, video.getInteger(MediaFormat.KEY_ROTATION))
        assertEquals("starts with a keyframe", 0, cutPointsOf(file).startsMicros.first())
        assertEquals(progress.sorted(), progress)
        assertEquals(cut.sizeBytes, progress.last())
        assertTrue("room for ${cut.sizeBytes}, needs ${file.length()}", file.length() <= cut.sizeBytes)
    }

    @Test
    fun `stops when told to`() {
        addPictureDecoder()
        ShadowPictureDecoder.frame = { frameOf(color = ::someColors) }
        val stop = IOException("Stop")
        val problem = assertThrows(IOException::class.java) {
            written(exactCut(resource(FILMED_UPRIGHT), 200_000, 800_000)) { throw stop }
        }
        assertSame(stop, problem)
    }

    @Test
    fun `a TV without a decoder says so`() = assertEquals("NO_DECODER", code())

    @Test
    fun `a decoder that gives no picture is named`() {
        addPictureDecoder()
        assertEquals("NO_PICTURE", code())
    }

    @Test
    fun `a frame of another size than the file says is not read`() {
        addPictureDecoder()
        ShadowPictureDecoder.frame = { frameOf(width = 1920, height = 1080, color = ::someColors) }
        assertEquals("FRAME_SIZE", code())
    }

    @Test
    fun `a decoder that does not start is named, and the TV's log says why`() {
        addPictureDecoder { false }
        assertEquals("DECODER", code())
        assertTrue(ShadowLog.getLogsForTag("Loopivy").last().throwable is RemakeException)
    }

    @Test
    fun `makes room for a second of video by its size and speed`() {
        // And one more second, which the encoder may use up at once at the start.
        assertEquals(2 * 192L * 108 * 25 / 5 / 8, exactCut(resource(H264_TURNED), 3 * SECOND, 4 * SECOND).sizeBytes)
    }

    @Test
    fun `refuses what is not a video`() {
        val text = folder.newFile().apply { writeText("not a video") }
        assertThrows(ClipCutException::class.java) { exactCut(text, 0, SECOND) }
    }

    private fun someColors(x: Int, y: Int) = Yuv(16 + x / 20, 128, 64 + y / 20)

    private fun written(cut: Cut, onProgress: (Long) -> Unit = {}): File = folder.newFile().also { file ->
        FileOutputStream(file).use { cut.writeTo(it, onProgress) }
    }

    private fun code(): String = assertThrows(RemakeException::class.java) {
        written(exactCut(resource(FILMED_UPRIGHT), 200_000, 800_000))
    }.code
}
