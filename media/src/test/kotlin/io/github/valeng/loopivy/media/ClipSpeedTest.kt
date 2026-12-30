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
    fun `a video that is only read is refused when it would have to be slowed down`() {
        ShadowMediaExtractor.addTrack(DataSource.toDataSource(clip.path), video(H264, 64, 36, 10), ByteArray(1))
        val far = FarVideo(clip)
        ShadowMediaExtractor.addTrack(DataSource.toDataSource(far), video(H264, 64, 36, 10), ByteArray(1))
        val limits = listOf<(Float) -> Boolean>({ it <= 10f }, { it == 24f })
        for (limit in limits) {
            ShadowMediaCodec.clearCodecs()
            decoder(limit)
            val refusal = assertThrows(ClipCannotPlayException::class.java) { requirePlayableAsIs(clip, emptySet()) }
            assertEquals(ClipProblem.FrameRate(64, 36, 11), refusal.problem)
            val farRefusal = assertThrows(ClipCannotPlayException::class.java) { requirePlayableAsIs(far, emptySet()) }
            assertEquals(refusal.problem, farRefusal.problem)
        }
        for (limit in listOf<(Float) -> Boolean>({ true }, { false })) {
            ShadowMediaCodec.clearCodecs()
            decoder(limit)
            requirePlayableAsIs(clip, emptySet())
            requirePlayableAsIs(far, emptySet())
        }
        assertUnchanged()
        val text = folder.newFile().apply { writeText("not a video") }
        assertThrows(ClipCannotPlayException::class.java) { requirePlayableAsIs(text, emptySet()) }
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

        ShadowMediaCodec.clearCodecs()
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

    private fun assertUnchanged() = assertArrayEquals(original.readBytes(), clip.readBytes())

    /** What Projectivy's player works out from the file, and tells the decoder. */
    private fun speedOf(file: File) = formatsOf(file).first { it.mimeType == H264 }.getFloat(MediaFormat.KEY_FRAME_RATE)

    /** Refuses a speed the way the Chromecast with Google TV does. */
    private fun decoder(takes: (Float) -> Boolean) {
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
