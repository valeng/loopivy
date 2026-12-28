package io.github.valeng.loopivy.media

import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaCodecInfo.CodecCapabilities
import android.media.MediaDataSource
import android.media.MediaFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.io.IOException
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowMediaCodec
import org.robolectric.shadows.ShadowMediaMetadataRetriever
import org.robolectric.shadows.util.DataSource

private val RED = Yuv(63, 102, 240)
private val BLUE = Yuv(32, 240, 118)
private val WHITE = Yuv(235, 128, 128)

/** Android gives up on a picture of a 4K video when the TV needs more than two seconds for it. */
@RunWith(AndroidJUnit4::class)
@Config(shadows = [ShadowPictureDecoder::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LargeVideoPictureTest {
    private val clip = resource("h264-4k.mp4")

    @After
    fun forgetDecoders() {
        ShadowMediaCodec.clearCodecs()
        ShadowPictureDecoder.frame = null
    }

    @Test
    fun `a 4K clip has a small picture and a large one, in its own colours`() {
        addPictureDecoder()
        ShadowPictureDecoder.frame = { frameOf(color = ::redBlueWhite) }

        for (size in PictureSize.entries) {
            val picture = pictureOf(clip, size)!!
            assertEquals(size.width to size.height, picture.width to picture.height)
            assertLooksLike(Color.RED, picture, 0, 0)
            assertLooksLike(Color.BLUE, picture, size.width - 1, 0)
            assertLooksLike(Color.WHITE, picture, 0, size.height - 1)
            assertLooksLike(Color.WHITE, picture, size.width - 1, size.height - 1)
        }
    }

    @Test
    fun `a 10-bit clip looks the same`() {
        addPictureDecoder()
        ShadowPictureDecoder.frame = { frameOf(bytes = 2, color = ::redBlueWhite) }

        val picture = pictureOf(clip, PictureSize.SMALL)!!
        assertLooksLike(Color.RED, picture, 0, 0)
        assertLooksLike(Color.BLUE, picture, 319, 0)
        assertLooksLike(Color.WHITE, picture, 0, 179)
    }

    @Test
    fun `a clip filmed upright stands upright and fits`() {
        addPictureDecoder()
        ShadowPictureDecoder.frame = { frameOf(color = ::redBlueWhite) }

        val turned = resource("h264-4k-turned.mp4")
        assertEquals(270, formatsOf(turned).first().getInteger(MediaFormat.KEY_ROTATION))
        val picture = pictureOf(turned, PictureSize.SMALL)!!

        assertEquals(101 to 180, picture.width to picture.height)
        assertLooksLike(Color.BLUE, picture, 0, 0)
        assertLooksLike(Color.RED, picture, 0, 179)
        assertLooksLike(Color.WHITE, picture, 100, 90)
    }

    @Test
    fun `the decoder gets one frame from the middle, and no speed that it could refuse`() {
        val samples = mutableListOf<Int>()
        addPictureDecoder(samples) {
            it.getFloat(MediaFormat.KEY_FRAME_RATE) <= 24f &&
                it.getInteger(MediaFormat.KEY_COLOR_FORMAT) == CodecCapabilities.COLOR_FormatYUV420Flexible
        }
        ShadowPictureDecoder.frame = { frameOf { _, _ -> RED } }

        pictureOf(clip, PictureSize.SMALL)!!

        val frames = framesOf(clip)
        assertEquals(10, frames.size)
        assertEquals(listOf(frames.getValue(500_000).size), samples)
    }

    @Test
    fun `without a frame from the decoder, Android may still have a picture`() {
        assertNull("no decoder, and nothing from Android", pictureOf(clip, PictureSize.SMALL))
        addAndroidPicture(clip)

        assertAndroidPicture("no decoder", clip)
        addPictureDecoder()
        assertAndroidPicture("a decoder without a readable frame", clip)
        ShadowMediaCodec.clearCodecs()
        addPictureDecoder { false }
        assertAndroidPicture("a decoder that refuses", clip)
    }

    @Test
    fun `smaller clips stay with Android`() {
        val samples = mutableListOf<Int>()
        addPictureDecoder(samples)
        ShadowPictureDecoder.frame = { frameOf { _, _ -> RED } }
        val small = resource(H264_JUST_OVER_10)
        addAndroidPicture(small)

        assertAndroidPicture("small", small)
        assertEquals(emptyList<Int>(), samples)
    }

    @Test
    fun `a video on another computer has the same picture, and is not read to the end`() {
        val far = FarVideo(clip)
        addPictureDecoder()
        ShadowPictureDecoder.frame = { frameOf(color = ::redBlueWhite) }

        val picture = pictureOf(far, PictureSize.SMALL)!!

        assertLooksLike(Color.RED, picture, 0, 0)
        assertLooksLike(Color.BLUE, picture, 319, 0)
        // This clip is small, so its first frame and the one in the middle are most of it.
        assertTrue("${far.bytesRead} of ${clip.length()} bytes", far.bytesRead < clip.length() * 3 / 4)
    }

    @Test
    fun `Android makes the picture of a small video on another computer`() {
        val far = FarVideo(resource(H264_JUST_OVER_10))
        addPictureDecoder()
        assertNull(pictureOf(far, PictureSize.SMALL))
        addAndroidPicture(DataSource.toDataSource(far))

        assertEquals(Color.GREEN, pictureOf(far, PictureSize.SMALL)!!.getPixel(0, 0))
    }

    @Test
    fun `a computer that goes away halfway leaves no picture`() {
        addPictureDecoder()
        ShadowPictureDecoder.frame = { frameOf(color = ::redBlueWhite) }
        val all = FarVideo(clip).apply { pictureOf(this, PictureSize.SMALL)!! }.reads

        for (reads in 0 until all) assertNull("after $reads", pictureOf(FarVideo(clip, reads), PictureSize.SMALL))
    }

    /** Breaks off after [breaksAfter] reads. */
    private class FarVideo(file: File, private val breaksAfter: Int = Int.MAX_VALUE) : MediaDataSource() {
        private val bytes = file.readBytes()
        var reads = 0
        var bytesRead = 0L

        override fun getSize() = bytes.size.toLong()

        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (reads++ >= breaksAfter) throw IOException("Gone")
            if (position >= bytes.size) return -1
            val count = minOf(size, bytes.size - position.toInt())
            bytes.copyInto(buffer, offset, position.toInt(), position.toInt() + count)
            bytesRead += count
            return count
        }

        override fun close() = Unit
    }

    private fun addAndroidPicture(file: File) = addAndroidPicture(DataSource.toDataSource(file.path))

    private fun addAndroidPicture(source: DataSource) {
        val picture = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
        picture.eraseColor(Color.GREEN)
        ShadowMediaMetadataRetriever.addScaledFrame(source, -1, 320, 180, picture)
    }

    private fun assertAndroidPicture(why: String, file: File) =
        assertEquals(why, Color.GREEN, pictureOf(file, PictureSize.SMALL)!!.getPixel(0, 0))

    /** Red on the left, blue on the right and white below. */
    private fun redBlueWhite(x: Int, y: Int) = if (y >= 1080) WHITE else if (x < 1920) RED else BLUE

    private fun assertLooksLike(expected: Int, picture: Bitmap, x: Int, y: Int) {
        val actual = picture.getPixel(x, y)
        val off = listOf(Color::red, Color::green, Color::blue).maxOf { part -> abs(part(expected) - part(actual)) }
        assertTrue("${Integer.toHexString(actual)} at $x, $y", off <= 4)
        assertEquals(255, Color.alpha(actual))
    }
}
