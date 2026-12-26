package io.github.valeng.loopivy.media

import android.media.Image
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaFormat
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaCodec
import org.robolectric.shadows.ShadowMediaExtractor
import org.robolectric.shadows.util.DataSource

private const val LARGE = "h264-4k.mp4"
private const val FILMED_UPRIGHT = "h264-4k-turned.mp4"

/** Far more than these short clips need. */
private const val TOO_BIG = 20_000_000

/** As in [ExactCutTest], the encoder is the real one and the decoder is a fake. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
@Config(shadows = [ShadowPictureDecoder::class])
class ShrinkTest {
    @get:Rule
    val folder = TemporaryFolder()

    @After
    fun forgetDecoders() {
        ShadowMediaCodec.clearCodecs()
        ShadowPictureDecoder.frame = null
    }

    @Test
    fun `a 4K clip becomes 1080p, with every frame and the right way up`() {
        addPictureDecoder()
        ShadowPictureDecoder.frame = { frameOf { x, y -> Yuv(16 + x / 20, 128, 64 + y / 20) } }
        val whole = tooBig(FILMED_UPRIGHT)
        val shrink = shrinkOf(whole)!!
        val progress = mutableListOf<Long>()
        val file = folder.newFile()
        FileOutputStream(file).use { shrink.writeTo(it, progress::add) }

        assertEquals(1920 to 1080, shrink.width to shrink.height)
        val video = formatsOf(file).single()
        assertEquals(H264, video.mimeType)
        assertEquals(1920 to 1080, video.width to video.height)
        val rotation = MediaFormat.KEY_ROTATION
        assertEquals(formatsOf(whole).single().getInteger(rotation), video.getInteger(rotation))
        assertEquals(framesOf(whole).keys.sorted(), framesOf(file).keys.sorted())
        assertTrue("at most ${shrink.sizeBytes}: ${file.length()}", file.length() <= shrink.sizeBytes)
        assertEquals(shrink.sizeBytes, progress.last())
    }

    @Test
    fun `it is offered only when it saves at least a quarter`() {
        addPictureDecoder()
        assertNull(shrinkOf(padded(LARGE, 100_000)))

        val most = shrinkOf(tooBig(LARGE))!!.sizeBytes
        assertNull(shrinkOf(padded(LARGE, (most * 4 / 3).toInt())))
        assertNotEquals(null, shrinkOf(padded(LARGE, (most * 4 / 3).toInt() + 1)))
    }

    @Test
    fun `a TV that plays less gets a smaller picture`() {
        addDecoder(H264, maxWidth = 1280, maxHeight = 720, profile = CodecProfileLevel.AVCProfileHigh)
        assertEquals(1280 to 720, shrinkOf(tooBig(LARGE))!!.run { width to height })
    }

    @Test
    fun `it is not offered when the TV would not play the result`() {
        addDecoder(H264, maxWidth = 640, maxHeight = 480, profile = CodecProfileLevel.AVCProfileHigh)
        assertNull(shrinkOf(tooBig(LARGE)))
    }

    @Test
    fun `it is not offered for what is not a video`() =
        assertNull(shrinkOf(folder.newFile().apply { writeText("not a video") }))

    @Test
    fun `a TV that cannot do it says where it went wrong`() {
        addPictureDecoder()
        val shrink = shrinkOf(tooBig(LARGE))!!
        val problem = assertThrows(RemakeException::class.java) {
            FileOutputStream(folder.newFile()).use { shrink.writeTo(it) {} }
        }
        assertEquals("NO_PICTURE", problem.code)
        assertTrue(problem is IOException)
    }

    @Test
    fun `each new dot is the average of what it covers`() {
        val small = encoded(1280, 720, frameOf(width = 1280, height = 720, color = ::patches))
        // Two by two dots into one, lighter and darker than what they should become.
        val double = frameOf(width = 2560, height = 1440) { x, y ->
            val color = patches(x / 2, y / 2)
            val off = if ((x + y) % 2 == 0) 8 else -8
            val chromaOff = if ((x / 2 + y / 2) % 2 == 0) 8 else -8
            Yuv(color.y + off, color.u + chromaOff, color.v - chromaOff)
        }
        assertEquals(small, encoded(1280, 720, double))
        // Three by three into two by two, so the dot in the middle counts for both sides.
        val half = frameOf(width = 1920, height = 1080) { x, y -> patches(x * 2 / 3, y * 2 / 3) }
        assertEquals(small, encoded(1280, 720, half))
        val tenBits = frameOf(bytes = 2, width = 1920, height = 1080) { x, y -> patches(x * 2 / 3, y * 2 / 3) }
        assertEquals(small, encoded(1280, 720, tenBits))
    }

    /** Different in each 4 x 4 dots, so also in each 2 x 2 of the colours. */
    private fun patches(x: Int, y: Int) =
        Yuv(40 + (x / 4 * 7 + y / 4 * 13) % 160, 60 + x / 4 % 120, 60 + y / 4 % 120)

    private fun encoded(width: Int, height: Int, frame: Image): List<Byte> {
        val video = Format.Builder().setWidth(width).setHeight(height).setFrameRate(30f).build()
        val source = video.buildUpon().setWidth(frame.width).setHeight(frame.height).build()
        val bytes = mutableListOf<Byte>()
        H264Encoder(source, video, 50_000_000) { data, _ -> while (data.hasRemaining()) bytes += data.get() }.use {
            it.add(frame, 0)
            it.finish()
        }
        return bytes
    }

    private fun tooBig(name: String) = padded(name, TOO_BIG)

    /** The same video in a file of [size] bytes, with a box at the end that players skip. */
    private fun padded(name: String, size: Int): File = folder.newFile().also { file ->
        resource(name).copyTo(file, overwrite = true)
        val extra = size - file.length().toInt()
        RandomAccessFile(file, "rw").use {
            it.seek(it.length())
            it.writeInt(extra)
            it.writeBytes("free")
            it.setLength(size.toLong())
        }
        // Android's own reader is a fake here.
        ShadowMediaExtractor.addTrack(DataSource.toDataSource(file.path), video(H264, 3840, 2160, 10), ByteArray(1))
    }
}
