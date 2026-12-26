package io.github.valeng.loopivy.media

import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.io.FileOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaCodec
import org.robolectric.shadows.ShadowMediaExtractor
import org.robolectric.shadows.util.DataSource

private const val LARGE = "h264-4k.mp4"
private const val FILM = 24f

/** As in [ShrinkTest], the encoder is the real one and the decoder is a fake. */
@RunWith(AndroidJUnit4::class)
@Config(shadows = [ShadowPictureDecoder::class])
class PlayableVersionTest {
    @get:Rule
    val folder = TemporaryFolder()

    @After
    fun forgetDecoders() {
        ShadowMediaCodec.clearCodecs()
        ShadowPictureDecoder.frame = null
    }

    @Test
    fun `a clip too large for the TV's hardware is read by its processor, and gets a size that plays`() {
        addDecoder(H264, profile = CodecProfileLevel.AVCProfileHigh)
        addPictureDecoder(software = true)
        ShadowPictureDecoder.frame = { frameOf { x, y -> Yuv(16 + x / 20, 128, 64 + y / 20) } }
        val large = clip(LARGE, video(H264, 3840, 2160, 10))
        val file = written(playableVersionOf(large)!!)

        assertEquals(1920 to 1080, formatsOf(file).single().run { width to height })
        assertEquals(framesOf(large).keys.sorted(), framesOf(file).keys.sorted())
    }

    @Test
    fun `a clip that is too fast keeps every second picture, evenly, and its size`() {
        // A decoder that refuses the real speed still has to give the pictures.
        val takes = { format: MediaFormat -> format.getFloat(MediaFormat.KEY_FRAME_RATE) <= FILM }
        addPictureDecoder(maxWidth = 128, maxHeight = 96, takes = takes)
        ShadowPictureDecoder.frame = { frameOf(width = 128, height = 96) { x, y -> Yuv(16 + x, 128, 64 + y) } }
        val fast = clip(H264_120, video(H264, 128, 96, 120))
        val file = written(playableVersionOf(fast)!!)

        val video = formatsOf(file).single()
        assertEquals(128 to 96, video.width to video.height)
        val times = framesOf(fast).keys.sorted()
        assertEquals(times.filterIndexed { index, _ -> index % 2 == 0 }, framesOf(file).keys.sorted())
    }

    @Test
    fun `a TV with room for more speed still gets no more than its screen shows`() {
        addPictureDecoder()
        val version = playableVersionOf(clip(H264_120, video(H264, 128, 96, 120)))!!
        assertEquals(2, version.keepsOneIn)
        val usual = playableVersionOf(clip(LARGE, video(H264, 3840, 2160, 60)))!!
        assertEquals(1, usual.keepsOneIn)
    }

    @Test
    fun `there is none when nothing on the TV can read the clip`() {
        addDecoder(H264, profile = CodecProfileLevel.AVCProfileHigh)
        assertNull(playableVersionOf(clip(LARGE, video(H264, 3840, 2160, 10))))
    }

    @Test
    fun `there is none when the TV would not play that either`() {
        addDecoder(H264, maxWidth = 640, maxHeight = 480, profile = CodecProfileLevel.AVCProfileHigh)
        addPictureDecoder(software = true)
        assertNull(playableVersionOf(clip(LARGE, video(H264, 3840, 2160, 10))))
    }

    @Test
    fun `there is none in HDR, because the colours would be wrong`() {
        addPictureDecoder()
        val hdr = video(H264, 3840, 2160, 10)
        hdr.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_ST2084)
        assertNull(playableVersionOf(clip(LARGE, hdr)))
    }

    @Test
    fun `there is none of what is not a video`() =
        assertNull(playableVersionOf(folder.newFile().apply { writeText("not a video") }))

    /** Android's own reader is a fake here, and says that the video is like [format]. */
    private fun clip(name: String, format: MediaFormat): File = folder.newFile().also {
        resource(name).copyTo(it, overwrite = true)
        ShadowMediaExtractor.addTrack(DataSource.toDataSource(it.path), format, ByteArray(1))
    }

    private fun written(cut: Cut): File = folder.newFile().also { file ->
        FileOutputStream(file).use { cut.writeTo(it) {} }
    }
}
