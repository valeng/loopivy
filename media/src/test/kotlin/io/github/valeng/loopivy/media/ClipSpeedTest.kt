package io.github.valeng.loopivy.media

import android.media.MediaCodec
import android.media.MediaCrypto
import android.media.MediaFormat
import android.view.Surface
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowMediaCodec
import org.robolectric.shadows.ShadowMediaExtractor
import org.robolectric.shadows.util.DataSource

@RunWith(AndroidJUnit4::class)
class ClipSpeedTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val original = resource(H264_JUST_OVER_10)
    private val clip by lazy { original.copyTo(File(folder.root, "clip")) }

    @After
    fun forgetDecoders() = ShadowMediaCodec.clearCodecs()

    @Test
    fun `a clip just over the speed that the decoder takes is slowed down to it, with every frame`() {
        decoder { it <= 10f }
        assertEquals(10.05f, speedOf(clip), 0.001f)

        assertTrue(fitSpeed(clip))

        assertEquals(10f, speedOf(clip), 0.001f)
        assertTrue("${speedOf(clip)}", speedOf(clip) <= 10f)
        assertEquals(300, framesOf(clip).size)
        assertEquals(framesOf(original).values.toList(), framesOf(clip).values.toList())
        assertEquals(original.length(), clip.length())
        assertFalse("once is enough", repairSpeed(clip))
    }

    @Test
    fun `a trimmed copy is slowed down too`() {
        decoder { it <= 10f }
        val part = File(folder.root, "part")
        FileOutputStream(part).use { ClipCut(original, 0, 20_000_000).writeTo(it) {} }
        val frames = framesOf(part).values.toList()
        assertTrue("${speedOf(part)}", speedOf(part) > 10f)

        assertTrue(fitSpeed(part))

        assertTrue("${speedOf(part)}", speedOf(part) <= 10f)
        assertEquals(frames, framesOf(part).values.toList())
    }

    @Test
    fun `a decoder that takes the speed gets the clip as it is`() {
        decoder { true }

        assertFalse(fitSpeed(clip))
        assertUnchanged()
    }

    @Test
    fun `a video on a drive that nobody corrects is refused when it would have to be slowed down`() {
        ShadowMediaExtractor.addTrack(DataSource.toDataSource(clip.path), video(H264, 64, 36, 10), ByteArray(1))
        for (limit in listOf<(Float) -> Boolean>({ it <= 10f }, { it == 24f })) {
            decoder(limit)
            val refusal = assertThrows(ClipCannotPlayException::class.java) { requirePlayableInPlace(clip, false) }
            assertEquals(ClipProblem.FrameRate(64, 36, 11), refusal.problem)
        }
        for (limit in listOf<(Float) -> Boolean>({ true }, { false })) {
            decoder(limit)
            requirePlayableInPlace(clip, false)
        }
        assertUnchanged()
        val text = folder.newFile().apply { writeText("not a video") }
        assertThrows(ClipCannotPlayException::class.java) { requirePlayableInPlace(text, false) }
    }

    @Test
    fun `a video on a drive that is corrected on its way may be just too fast, but not far too fast`() {
        ShadowMediaExtractor.addTrack(DataSource.toDataSource(clip.path), video(H264, 64, 36, 10), ByteArray(1))
        decoder { it <= 10f }
        requirePlayableInPlace(clip, true)
        assertUnchanged()

        decoder { it == 24f }
        assertThrows(ClipCannotPlayException::class.java) { requirePlayableInPlace(clip, true) }
    }

    @Test
    fun `a video on a computer may be just too fast, but not far too fast`() {
        val far = FarVideo(clip)
        ShadowMediaExtractor.addTrack(DataSource.toDataSource(far), video(H264, 64, 36, 10), ByteArray(1))
        for (limit in listOf<(Float) -> Boolean>({ it <= 10f }, { true }, { false })) {
            decoder(limit)
            requirePlayableFromAfar(far, emptySet())
        }
        decoder { it == 24f }
        val refusal = assertThrows(ClipCannotPlayException::class.java) { requirePlayableFromAfar(far, emptySet()) }
        assertEquals(ClipProblem.FrameRate(64, 36, 11), refusal.problem)
    }

    @Test
    fun `a video on a computer is slowed down on its way, exactly like a clip on the TV`() {
        decoder { it <= 10f }
        val changes = changesForSpeed(FarVideo(clip))
        assertUnchanged()
        assertEquals("the clock of the file and the one of the video", 2, changes.size)

        val arrived = original.readBytes()
        for (change in changes) change.bytes.copyInto(arrived, change.position.toInt())
        fitSpeed(clip)
        assertArrayEquals(clip.readBytes(), arrived)
    }

    /** Then the decoder that is busy can be the one of Projectivy. A black screen is worse than 0.4% slower. */
    @Test
    fun `a video on a computer is slowed down too when the decoder is busy`() {
        decoder { throw IllegalStateException("busy") }

        assertEquals(2, changesForSpeed(FarVideo(clip)).size)
    }

    @Test
    fun `a video on a computer that needs nothing arrives as it is`() {
        decoder { true }
        assertEquals(0, changesForSpeed(FarVideo(clip)).size)

        decoder { throw AssertionError("nothing to ask") }
        assertEquals("a whole speed", 0, changesForSpeed(FarVideo(resource("h264-120-fps.mp4"))).size)
        assertEquals("no exact speed", 0, changesForSpeed(FarVideo(resource(HEVC_OPEN))).size)
        val text = folder.newFile().apply { writeText("not a video") }
        assertEquals("no video", 0, changesForSpeed(FarVideo(text)).size)
    }

    @Test
    fun `a clip far too fast is refused with its speed`() {
        decoder { it == 24f }

        val problem = assertThrows(ClipCannotPlayException::class.java) { fitSpeed(clip) }.problem

        assertEquals(ClipProblem.FrameRate(64, 36, 11), problem)
        assertFalse("in the library it stays", repairSpeed(clip))
        assertUnchanged()
    }

    @Test
    fun `a decoder that takes nothing, or is busy, says nothing about the speed`() {
        decoder { false }
        assertFalse(fitSpeed(clip))

        decoder { throw IllegalStateException("busy") }
        assertFalse(fitSpeed(clip))
        assertUnchanged()
    }

    @Test
    fun `a file without an exact speed, or that cannot be read, is left alone`() {
        decoder { it <= 10f }
        val text = folder.newFile().apply { writeText("not a video") }

        assertFalse(fitSpeed(resource(HEVC_OPEN)))
        assertFalse(fitSpeed(text))
        assertFalse(fitSpeed(File(folder.root, "gone")))
        assertEquals("not a video", text.readText())
        assertFalse(File(folder.root, "gone").exists())
    }

    @Test
    fun `an import checks the clip and then its speed`() {
        decoder { it <= 10f }
        assertThrows("no video for Android", ClipCannotPlayException::class.java) { makePlayable(clip, emptySet()) }
        assertUnchanged()

        ShadowMediaExtractor.addTrack(DataSource.toDataSource(clip.path), video(H264, 64, 36, 10), ByteArray(1))
        makePlayable(clip, emptySet())
        assertTrue(speedOf(clip) <= 10f)
    }

    private fun requirePlayableInPlace(file: File, isCorrected: Boolean) =
        requirePlayableInPlace(file, emptySet(), isCorrected)

    private fun assertUnchanged() = assertArrayEquals(original.readBytes(), clip.readBytes())

    /** What Projectivy's player works out from the file, and tells the decoder. */
    private fun speedOf(file: File) = formatsOf(file).first { it.mimeType == H264 }.getFloat(MediaFormat.KEY_FRAME_RATE)

    /** Refuses a speed the way the Chromecast with Google TV does. */
    private fun decoder(takes: (Float) -> Boolean) {
        ShadowMediaCodec.clearCodecs()
        addDecoder(H264)
        val codec = object : ShadowMediaCodec.CodecConfig.Codec {
            override fun process(input: ByteBuffer, output: ByteBuffer) = Unit

            override fun onConfigured(format: MediaFormat, surface: Surface?, crypto: MediaCrypto?, flags: Int) {
                assertEquals("not an encoder", 0, flags and MediaCodec.CONFIGURE_FLAG_ENCODE)
                require(takes(format.getFloat(MediaFormat.KEY_FRAME_RATE)))
            }
        }
        ShadowMediaCodec.addDecoder("OMX.vendor.video", ShadowMediaCodec.CodecConfig(1, 1, codec))
    }
}
