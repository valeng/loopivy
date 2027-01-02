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
import org.robolectric.shadows.ShadowMediaCodecList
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

    /** The owner's TV says that its AV1 decoder ends at 720 x 720, and that decoder reads 1080p (2026-12-26). */
    @Test
    fun `a clip too large for the TV's hardware is read by its processor, whatever that says about its size`() {
        addDecoder(H264, profile = CodecProfileLevel.AVCProfileHigh)
        addPictureDecoder(software = true, maxWidth = 720, maxHeight = 720)
        ShadowPictureDecoder.frame = { frameOf { x, y -> Yuv(16 + x / 20, 128, 64 + y / 20) } }
        val large = clip(LARGE, video(H264, 3840, 2160, 10))
        val file = written(playableVersionsOf(large).single())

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
        val file = written(playableVersionsOf(fast).single())

        val video = formatsOf(file).single()
        assertEquals(128 to 96, video.width to video.height)
        val times = framesOf(fast).keys.sorted()
        assertEquals(times.filterIndexed { index, _ -> index % 2 == 0 }, framesOf(file).keys.sorted())
    }

    @Test
    fun `a TV with room for more speed still gets no more than its screen shows`() {
        addPictureDecoder()
        ShadowPictureDecoder.frame = { frameOf(width = 128, height = 96, color = ::grey) }
        val version = playableVersionsOf(clip(H264_120, video(H264, 128, 96, 120))).single()
        assertEquals(2, version.keepsOneIn)
        ShadowPictureDecoder.frame = { frameOf(color = ::grey) }
        val usual = playableVersionsOf(clip(LARGE, video(H264, 3840, 2160, 60))).first()
        assertEquals(1, usual.keepsOneIn)
    }

    @Test
    fun `a TV that plays more than 1080p can keep 4K`() {
        addPictureDecoder()
        ShadowPictureDecoder.frame = { frameOf { x, y -> Yuv(16 + x / 20, 128, 64 + y / 20) } }
        val large = clip(LARGE, video(H264, 3840, 2160, 60))
        val (usual, full) = playableVersionsOf(large)

        assertEquals(1920 to 1080, usual.width to usual.height)
        assertEquals(3840 to 2160, full.width to full.height)
        assertEquals("four times the dots", usual.sizeBytes * 4.0, full.sizeBytes.toDouble(), 100.0)
        assertEquals(3840 to 2160, formatsOf(written(full)).single().run { width to height })
    }

    /** Like the TVs that play H.264 in 4K at 30 pictures per second, and in 1080p at 60. */
    @Test
    fun `4K can need fewer pictures per second than 1080p`() {
        addPictureDecoder(speed = 30)
        ShadowPictureDecoder.frame = { frameOf(color = ::grey) }
        val (usual, full) = playableVersionsOf(clip(H264_4K_120, video(H264, 3840, 2160, 120)))
        assertEquals(1920 to 2, usual.width to usual.keepsOneIn)
        assertEquals(3840 to 4, full.width to full.keepsOneIn)
    }

    /** The owner's TV worked for minutes on a WebM file with 60, and then refused the result (2026-12-26). */
    @Test
    fun `a file that does not say how fast it is gets measured`() {
        addPictureDecoder(speed = 30)
        ShadowPictureDecoder.frame = { frameOf(color = ::grey) }
        val (usual, full) = playableVersionsOf(clip(H264_4K_120_SILENT, video(H264, 3840, 2160, null)))
        assertEquals(1920 to 2, usual.width to usual.keepsOneIn)
        assertEquals(3840 to 4, full.width to full.keepsOneIn)
    }

    @Test
    fun `there is none when the decoder gives no picture, or only a part of it`() {
        addDecoder(H264, profile = CodecProfileLevel.AVCProfileHigh)
        addPictureDecoder(software = true, maxWidth = 720, maxHeight = 720)
        assertNone(playableVersionsOf(clip(LARGE, video(H264, 3840, 2160, 10))))
        ShadowPictureDecoder.frame = { frameOf(width = 2048, height = 2048, color = ::grey) }
        assertNone(playableVersionsOf(clip(LARGE, video(H264, 3840, 2160, 10))))
    }

    @Test
    fun `there is none when nothing on the TV can read the clip`() {
        addDecoder(H264, profile = CodecProfileLevel.AVCProfileHigh)
        assertNone(playableVersionsOf(clip(LARGE, video(H264, 3840, 2160, 10))))
    }

    @Test
    fun `there is none when the TV would not play that either`() {
        addDecoder(H264, maxWidth = 640, maxHeight = 480, profile = CodecProfileLevel.AVCProfileHigh)
        addPictureDecoder(software = true)
        ShadowPictureDecoder.frame = { frameOf(color = ::grey) }
        assertNone(playableVersionsOf(clip(LARGE, video(H264, 3840, 2160, 10))))
    }

    @Test
    fun `there is none in HDR, because the colours would be wrong`() {
        addPictureDecoder()
        ShadowPictureDecoder.frame = { frameOf(color = ::grey) }
        val hdr = video(H264, 3840, 2160, 10)
        hdr.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_ST2084)
        assertNone(playableVersionsOf(clip(LARGE, hdr)))
    }

    @Test
    fun `there is none of what is not a video`() =
        assertNone(playableVersionsOf(folder.newFile().apply { writeText("not a video") }))

    @Suppress("UNUSED_PARAMETER") // The same everywhere.
    private fun grey(x: Int, y: Int) = Yuv(128, 128, 128)

    /** Android's own reader is a fake here, and says that the video is like [format]. */
    private fun clip(name: String, format: MediaFormat): File = folder.newFile().also {
        resource(name).copyTo(it, overwrite = true)
        ShadowMediaExtractor.addTrack(DataSource.toDataSource(it.path), format, ByteArray(1))
    }

    @Test
    fun `another device hears the largest version that this TV plays, and makes it`() {
        addDecoder(H264, profile = CodecProfileLevel.AVCProfileHigh)
        val large = FarVideo(resource(LARGE))
        ShadowMediaExtractor.addTrack(DataSource.toDataSource(large), video(H264, 3840, 2160, 10), ByteArray(1))
        val target = checkNotNull(targetFor(large) { true })
        assertEquals(listOf(1920, 1080, 1), target.run { listOf(width, height, keepsOneIn) })

        // The phone, which reads what the TV does not.
        ShadowMediaCodecList.reset()
        addPictureDecoder()
        ShadowPictureDecoder.frame = { frameOf { x, y -> Yuv(16 + x / 20, 128, 64 + y / 20) } }
        val file = written(versionFor(FarVideo(resource(LARGE)), target))
        assertEquals(1920 to 1080, formatsOf(file).single().run { width to height })
        assertEquals(framesOf(resource(LARGE)).size, framesOf(file).size)
    }

    @Test
    fun `another device hears about 4K only when that arrives in time`() {
        addDecoder(H264, maxWidth = 3840, maxHeight = 2160, profile = CodecProfileLevel.AVCProfileHigh)
        val large = FarVideo(resource(LARGE))
        ShadowMediaExtractor.addTrack(DataSource.toDataSource(large), video(H264, 3840, 2160, 10), ByteArray(1))
        val asked = mutableListOf<Stream>()
        val target = checkNotNull(targetFor(large) { asked.add(it) })
        assertEquals(3840, target.width)
        val full = asked.single()
        assertEquals("as the phone makes it", versionFor(large, target).sizeBytes, full.sizeBytes)
        assertEquals("a tenth of a bit for each pixel", 3840L * 2160 * 10 / 10, full.bitsPerSecond)

        assertEquals(1920, targetFor(large) { it.bitsPerSecond < full.bitsPerSecond }?.width)
        assertEquals(1280, targetFor(large) { it.sizeBytes < full.sizeBytes / 5 }?.width)
        assertNull(targetFor(large) { false })
    }

    @Test
    fun `what a video asks of the network is its size over its length`() {
        val bytes = resource(LARGE).readBytes()
        val seconds = framesOf(resource(LARGE)).size / 10.0
        val stream = checkNotNull(streamOf(FarVideo(resource(LARGE))))
        assertEquals(bytes.size.toLong(), stream.sizeBytes)
        assertEquals(bytes.size * 8 / seconds, stream.bitsPerSecond.toDouble(), 1.0)
        assertNull(streamOf(FarVideo(folder.newFile().apply { writeText("not a video") })))
    }

    @Test
    fun `another device hears nothing about HDR, because the colours would be wrong`() {
        addPictureDecoder()
        val hdr = video(H264, 3840, 2160, 10)
        hdr.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_ST2084)
        val far = FarVideo(resource(LARGE))
        ShadowMediaExtractor.addTrack(DataSource.toDataSource(far), hdr, ByteArray(1))
        assertNull(targetFor(far) { true })
    }

    private fun assertNone(versions: List<Shrink>) = assertEquals(emptyList<Shrink>(), versions)

    private fun written(cut: Cut): File = folder.newFile().also { file ->
        FileOutputStream(file).use { cut.writeTo(it) {} }
    }
}
