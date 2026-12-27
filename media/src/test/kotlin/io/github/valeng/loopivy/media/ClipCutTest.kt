package io.github.valeng.loopivy.media

import android.media.MediaFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

private const val SECOND = 1_000_000L

/** One frame lasts this long in the test clips: 25 frames per second. */
private const val FRAME = 40_000L

/**
 * Cuts real files. Both are 6 seconds of a moving test picture with sound, made with FFmpeg, and can be cut at 0, 2 and
 * 4 seconds. Their frames are not stored in the order they show. In the HEVC one, the first frames stored after a
 * keyframe show before it and need the part that is cut away ("open GOP").
 */
@RunWith(AndroidJUnit4::class)
class ClipCutTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `finds the places where a clip can start`() {
        listOf(H264_TURNED, HEVC_OPEN).forEach {
            val points = cutPointsOf(resource(it))
            assertEquals(it, listOf(0, 2 * SECOND, 4 * SECOND), points.startsMicros)
            assertEquals(it, 6.0 * SECOND, points.durationMicros.toDouble(), FRAME.toDouble())
        }
    }

    @Test
    fun `keeps every frame between the start and the end as it was`() {
        listOf(H264_TURNED, HEVC_OPEN).forEach {
            val original = framesOf(resource(it))
            val cut = framesOf(cut(it, 2 * SECOND, 4 * SECOND))

            assertEquals(it, (0 until 50).map { frame -> frame * FRAME }, cut.keys.sorted())
            cut.forEach { (time, bytes) -> assertTrue("$it at $time", bytes == original[time + 2 * SECOND]) }
        }
    }

    @Test
    fun `HDR stays HDR`() {
        val video = formatsOf(cut(HEVC_HDR10, 0, SECOND)).single()

        assertEquals(MediaFormat.COLOR_TRANSFER_ST2084, video.getInteger(MediaFormat.KEY_COLOR_TRANSFER))
        assertEquals(MediaFormat.COLOR_STANDARD_BT2020, video.getInteger(MediaFormat.KEY_COLOR_STANDARD))
    }

    @Test
    fun `starts at the last possible place before the wanted start`() {
        val fromKeyframe = framesOf(cut(H264_TURNED, 2 * SECOND, 6 * SECOND))
        assertEquals(fromKeyframe, framesOf(cut(H264_TURNED, 3 * SECOND, 6 * SECOND)))
    }

    @Test
    fun `ends close to the wanted end, without a hole before it`() {
        listOf(H264_TURNED, HEVC_OPEN).forEach {
            for (end in 1..12) {
                val wanted = 2 * SECOND + end * 2 * FRAME
                val times = framesOf(cut(it, 2 * SECOND, wanted)).keys.sorted()
                assertEquals("$it to $wanted", times.indices.map { frame -> frame * FRAME }, times)
                val missing = (wanted - 2 * SECOND) / FRAME - times.size
                assertTrue("$it to $wanted misses $missing frames", missing in 0..4)
            }
        }
    }

    @Test
    fun `goes to the very end`() {
        listOf(H264_TURNED, HEVC_OPEN).forEach {
            assertEquals(it, 50, framesOf(cut(it, 4 * SECOND, 7 * SECOND)).size)
        }
    }

    @Test
    fun `leaves the sound out and keeps the picture the right way up`() {
        val formats = formatsOf(cut(H264_TURNED, 0, 2 * SECOND))
        assertEquals(H264, formats.single().mimeType)
        assertEquals(
            formatsOf(resource(H264_TURNED)).first { it.mimeType == H264 }.getInteger(MediaFormat.KEY_ROTATION),
            formats.single().getInteger(MediaFormat.KEY_ROTATION),
        )
    }

    @Test
    fun `says how big it gets, and how far it is`() {
        val cut = ClipCut(resource(H264_TURNED), 2 * SECOND, 4 * SECOND)
        val progress = mutableListOf<Long>()
        val file = folder.newFile()
        FileOutputStream(file).use { cut.writeTo(it, progress::add) }

        assertEquals(cut.sizeBytes, progress.last())
        assertEquals(50, progress.size)
        assertEquals(progress.sorted(), progress)
        assertTrue("only the list of frames comes on top", file.length() - cut.sizeBytes in 0..10_000)
    }

    @Test
    fun `can be stopped, and leaves the file open for the caller`() {
        val stop = IOException("Cancelled")
        FileOutputStream(folder.newFile()).use {
            val thrown = assertThrows(IOException::class.java) {
                ClipCut(resource(H264_TURNED), 0, SECOND).writeTo(it) { throw stop }
            }
            assertEquals(stop, thrown)
            it.fd.sync()
        }
    }

    @Test
    fun `refuses what cannot be cut`() {
        val text = folder.newFile().apply { writeText("not a video") }
        assertThrows(ClipCutException::class.java) { cutPointsOf(text) }
        assertThrows(ClipCutException::class.java) { ClipCut(text, 0, SECOND) }
        assertThrows(ClipCutException::class.java) { ClipCut(File(folder.root, "gone"), 0, SECOND) }
        assertThrows(ClipCutException::class.java) { ClipCut(resource(H264_TURNED), 2 * SECOND, 2 * SECOND) }
    }

    private fun cut(name: String, startMicros: Long, endMicros: Long): File {
        val file = folder.newFile()
        FileOutputStream(file).use { ClipCut(resource(name), startMicros, endMicros).writeTo(it) {} }
        return file
    }
}
