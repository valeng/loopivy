package io.github.valeng.loopivy.media

import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaFormat
import android.view.Display.HdrCapabilities
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowMediaExtractor
import org.robolectric.shadows.util.DataSource

private const val DOLBY_VISION = MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION

private const val DOLBY = HdrCapabilities.HDR_TYPE_DOLBY_VISION
private const val HDR10 = HdrCapabilities.HDR_TYPE_HDR10
private const val HLG = HdrCapabilities.HDR_TYPE_HLG

@RunWith(AndroidJUnit4::class)
class DolbyVisionTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `without Dolby Vision on the screen, a clip plays as the HLG in it, with every frame as it was`() {
        val clip = clip()
        assertEquals("as both", listOf(DOLBY_VISION, HEVC), formatsOf(clip).map { it.mimeType })

        assertEquals("HLG", playWithoutDolbyVision(clip, setOf(HDR10, HLG)))

        val video = formatsOf(clip).single()
        assertEquals(HEVC, video.mimeType)
        assertEquals(Hdr.HLG, video.hdr)
        assertEquals(framesOf(original), framesOf(clip))
        assertEquals(original.length(), clip.length())
    }

    @Test
    fun `a clip with HDR10 in it plays as that`() {
        assertEquals("HDR10", playWithoutDolbyVision(clip(base = 1), setOf(HDR10)))
    }

    @Test
    fun `a TV that plays Dolby Vision gets the clip as it is`() {
        addDecoder(DOLBY_VISION)

        assertUntouched(clip(), setOf(DOLBY, HLG))
    }

    @Test
    fun `a screen with Dolby Vision does not help without a decoder for it`() {
        assertEquals("HLG", playWithoutDolbyVision(clip(), setOf(DOLBY, HLG)))
    }

    @Test
    fun `a clip stays as it is when the screen does not show what is in it`() {
        assertUntouched(clip(), setOf(HDR10))
        assertUntouched(clip(base = 1), setOf(HLG))
        assertUntouched(clip(), emptySet())
    }

    @Test
    fun `Dolby Vision with colours of its own stays as it is`() {
        assertUntouched(clip(profile = 5, base = 0), setOf(HDR10, HLG))
        assertUntouched(clip(profile = 5), setOf(HDR10, HLG))
        assertUntouched(clip(base = 0), setOf(HDR10, HLG))
        assertUntouched(clip(base = 2), setOf(HDR10, HLG))
    }

    @Test
    fun `other clips stay as they are`() {
        val normal = resource(HEVC_HDR10).copyTo(File(folder.root, "normal"))
        val hevc = video(HEVC, 128, 96, 10, CodecProfileLevel.HEVCProfileMain10)
        assertUntouched(normal.with(hevc), setOf(HLG))
        assertUntouched(clip().also { it.writeText("not a video") }, setOf(HLG))
        assertUntouched(folder.newFile(), setOf(HLG))
        // Android can read more kinds of files than this does.
        assertUntouched(resource(HEVC_OPEN).copyTo(File(folder.root, "mkv")).with(dolby), setOf(HLG))
    }

    private val original = resource(DOLBY_VISION_8)

    private val dolby = video(DOLBY_VISION, 128, 96, 10)

    /** In the label, the third byte has the profile, and the fifth has what is in the clip. */
    private fun clip(profile: Int = 8, base: Int = 4): File {
        val bytes = original.readBytes()
        val label = String(bytes, Charsets.ISO_8859_1).indexOf("dvvC") + 4
        bytes[label + 2] = (profile shl 1).toByte()
        bytes[label + 4] = (base shl 4).toByte()
        return folder.newFile().apply { writeBytes(bytes) }.with(dolby)
    }

    /** What Android says is in the file. */
    private fun File.with(video: MediaFormat) =
        apply { ShadowMediaExtractor.addTrack(DataSource.toDataSource(path), video, ByteArray(1)) }

    private fun assertUntouched(clip: File, screenHdr: Set<Int>) {
        val before = clip.readBytes()
        assertNull(playWithoutDolbyVision(clip, screenHdr))
        assertArrayEquals(before, clip.readBytes())
    }
}
