package io.github.valeng.loopivy.media

import android.content.Context
import android.hardware.display.DisplayManager
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaFormat
import android.view.Display
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.LibraryStore
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowMediaExtractor
import org.robolectric.shadows.util.DataSource

private const val DOLBY_VISION = MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION

private const val DOLBY = Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION
private const val HDR10 = Display.HdrCapabilities.HDR_TYPE_HDR10
private const val HLG = Display.HdrCapabilities.HDR_TYPE_HLG

@RunWith(AndroidJUnit4::class)
class ClipCheckTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `a clip within the limits of the hardware plays`() {
        addDecoder(H264)

        assertPlays(video(H264, 1920, 1080, 30))
    }

    @Test
    fun `a file without video is refused`() {
        addDecoder(H264)

        assertProblem(ClipProblem.NoVideo, MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 48_000, 2))
    }

    @Test
    fun `an exact start is offered when the TV also plays the clip as H_264`() {
        addDecoder(HEVC, maxWidth = 3840, maxHeight = 2176)
        addDecoder(H264, profile = CodecProfileLevel.AVCProfileHigh)

        assertTrue(canCutExactly(file(video(HEVC, 1920, 1080, 30))))
        assertFalse("too large", canCutExactly(file(video(HEVC, 3840, 2160, 30))))
        assertFalse("too fast", canCutExactly(file(video(HEVC, 1920, 1080, 120))))
    }

    @Test
    fun `a file that is not media at all is refused`() {
        val notMedia = folder.newFile()

        assertEquals(ClipProblem.NoVideo, problemOf(notMedia))
        assertFalse(canCutExactly(notMedia))
    }

    @Test
    fun `sound before the video does not hide the video`() {
        addDecoder(H264)

        requirePlayable(
            file(
                MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 48_000, 2),
                video(H264, 1920, 1080, 30),
            ),
            emptySet(),
        )
    }

    @Test
    fun `a codec the TV does not have is refused by name`() {
        addDecoder(H264)

        assertProblem(ClipProblem.Codec("HEVC"), video(HEVC, 1920, 1080, 30))
        assertProblem(ClipProblem.Codec("AV1"), video(AV1, 1920, 1080, 30))
        assertProblem(ClipProblem.Codec("VP9"), video(MediaFormat.MIMETYPE_VIDEO_VP9, 1920, 1080, 30))
        assertProblem(ClipProblem.Codec("MP4V-ES"), video(MediaFormat.MIMETYPE_VIDEO_MPEG4, 640, 480, 30))
    }

    @Test
    fun `a software decoder does not count`() {
        addDecoder(HEVC, software = true)

        assertProblem(ClipProblem.Codec("HEVC"), video(HEVC, 1920, 1080, 30))
    }

    @Test
    fun `an encoder does not count`() {
        addDecoder(HEVC, encoder = true)

        assertProblem(ClipProblem.Codec("HEVC"), video(HEVC, 1920, 1080, 30))
    }

    @Test
    fun `a clip that is too large is refused with its size`() {
        addDecoder(H264)

        assertProblem(ClipProblem.Size(3840, 2160), video(H264, 3840, 2160, 30))
    }

    @Test
    fun `a clip that is too fast for its size is refused with its speed`() {
        addDecoder(H264)

        assertProblem(ClipProblem.FrameRate(1920, 1080, 120), video(H264, 1920, 1080, 120))
    }

    @Test
    fun `without a known speed only the size counts`() {
        addDecoder(H264)

        assertPlays(video(H264, 1920, 1080, framesPerSecond = null))
        // Android reports 0 for a clip that is one long still picture.
        assertPlays(video(H264, 1920, 1080, framesPerSecond = 0))
        assertProblem(ClipProblem.Size(3840, 2160), video(H264, 3840, 2160, framesPerSecond = null))
    }

    @Test
    fun `a size that the decoder pads to whole blocks plays`() {
        addDecoder(H264, alignment = 16)

        assertPlays(video(H264, 1920, 1080, 30))
        assertPlays(video(H264, 854, 480, 30))
    }

    @Test
    fun `one capable decoder is enough`() {
        addDecoder(H264, maxWidth = 1280, maxHeight = 720)
        addDecoder(H264, maxWidth = 3840, maxHeight = 2160)

        assertPlays(video(H264, 3840, 2160, 30))
    }

    @Test
    fun `10-bit HEVC is refused by an 8-bit decoder`() {
        addDecoder(HEVC, profile = CodecProfileLevel.HEVCProfileMain)

        assertProblem(
            ClipProblem.Profile("HEVC"),
            video(HEVC, 1920, 1080, 30, profile = CodecProfileLevel.HEVCProfileMain10),
        )
    }

    @Test
    fun `10-bit HEVC plays on a 10-bit decoder`() {
        addDecoder(HEVC, profile = CodecProfileLevel.HEVCProfileMain10)

        assertPlays(video(HEVC, 1920, 1080, 30, profile = CodecProfileLevel.HEVCProfileMain10))
        assertPlays(video(HEVC, 1920, 1080, 30, profile = CodecProfileLevel.HEVCProfileMain))
    }

    @Test
    fun `a decoder also plays the simpler profiles it does not list`() {
        addDecoder(H264, profile = CodecProfileLevel.AVCProfileHigh)

        assertPlays(video(H264, 1920, 1080, 30, profile = CodecProfileLevel.AVCProfileConstrainedBaseline))
        assertPlays(video(H264, 1920, 1080, 30, profile = CodecProfileLevel.AVCProfileMain))
        assertProblem(
            ClipProblem.Profile("H.264"),
            video(H264, 1920, 1080, 30, profile = CodecProfileLevel.AVCProfileHigh10),
        )
    }

    @Test
    fun `HDR plays when the decoder and the screen both know that kind`() {
        addDecoder(HEVC, profile = CodecProfileLevel.HEVCProfileMain10)
        addDecoder(DOLBY_VISION)

        mapOf(HDR10 to pq, HLG to hlg, DOLBY to dolby).forEach { (kind, clip) -> assertPlays(clip, setOf(kind)) }
    }

    @Test
    fun `HDR that the screen does not show is refused by name, even when the TV decodes it`() {
        addDecoder(HEVC, profile = CodecProfileLevel.HEVCProfileMain10)
        addDecoder(DOLBY_VISION)

        assertProblem(ClipProblem.Hdr("HDR10"), pq, screenHdr = setOf(HLG, DOLBY))
        assertProblem(ClipProblem.Hdr("HLG"), hlg, screenHdr = setOf(HDR10, DOLBY))
        assertProblem(ClipProblem.Hdr("Dolby Vision"), dolby, screenHdr = setOf(HDR10, HLG))
    }

    @Test
    fun `HDR that only the screen knows is refused for the decoder`() {
        addDecoder(HEVC, profile = CodecProfileLevel.HEVCProfileMain)

        assertProblem(ClipProblem.Profile("HEVC"), pq, screenHdr = setOf(HDR10))
        assertProblem(ClipProblem.Codec("DOLBY-VISION"), dolby, screenHdr = setOf(DOLBY))
    }

    @Test
    fun `a clip without HDR plays on any screen`() {
        addDecoder(HEVC)

        assertPlays(video(HEVC, 1920, 1080, 30).with(MediaFormat.COLOR_TRANSFER_SDR_VIDEO))
    }

    @Test
    fun `HDR has no exact start, because that makes H_264 without it`() {
        addDecoder(HEVC, profile = CodecProfileLevel.HEVCProfileMain10)
        addDecoder(H264, profile = CodecProfileLevel.AVCProfileHigh)

        assertFalse(canCutExactly(file(hlg)))
    }

    @Test
    fun `reads the kinds of HDR from the screen`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(emptySet<Int>(), hdrOfScreen(context))

        shadowOf(context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY))
            .setDisplayHdrCapabilities(Display.DEFAULT_DISPLAY, 500f, 500f, 0f, HDR10, HLG)

        assertEquals(setOf(HDR10, HLG), hdrOfScreen(context))
    }

    @Test
    fun `an import that cannot play leaves the library empty`() {
        addDecoder(H264)
        val store = LibraryStore.open(folder.newFolder(), freeBytes = { Long.MAX_VALUE })
        val source = ClipSource("Forest.mp4", 3, byteArrayOf(1, 2, 3).inputStream())

        assertThrows(ClipCannotPlayException::class.java) {
            store.import(source, onProgress = {}) { incoming ->
                incoming.addTracks(video(HEVC, 1920, 1080, 30))
                requirePlayable(incoming, emptySet())
            }
        }

        assertTrue(store.library.clips.isEmpty())
    }

    @Test
    fun `every problem tells the user what is wrong`() {
        val resources = ApplicationProvider.getApplicationContext<Context>().resources
        val problems = mapOf(
            ClipProblem.NoVideo to "cannot find a video",
            ClipProblem.Hdr("HLG") to "is in HLG, a kind of HDR",
            ClipProblem.Codec("AV1") to "AV1",
            ClipProblem.Profile("HEVC") to "a form of HEVC",
            ClipProblem.Size(3840, 2160) to "picture size of this clip, 3840 × 2160",
            ClipProblem.FrameRate(1920, 1080, 120) to "120, is too high for this TV at 1920 × 1080",
        )

        problems.forEach { (problem, expected) ->
            val text = problem.describe(resources)
            assertTrue(text, expected in text)
        }
    }

    private val pq = video(HEVC, 1920, 1080, 30, CodecProfileLevel.HEVCProfileMain10)
        .with(MediaFormat.COLOR_TRANSFER_ST2084)

    private val hlg = video(HEVC, 1920, 1080, 30, CodecProfileLevel.HEVCProfileMain10)
        .with(MediaFormat.COLOR_TRANSFER_HLG)

    private val dolby = video(DOLBY_VISION, 1920, 1080, 30)

    private fun MediaFormat.with(transfer: Int) = apply { setInteger(MediaFormat.KEY_COLOR_TRANSFER, transfer) }

    private fun assertPlays(video: MediaFormat, screenHdr: Set<Int> = emptySet()) =
        requirePlayable(file(video), screenHdr)

    private fun assertProblem(expected: ClipProblem, vararg tracks: MediaFormat, screenHdr: Set<Int> = emptySet()) =
        assertEquals(expected, problemOf(file(*tracks), screenHdr))

    private fun problemOf(file: File, screenHdr: Set<Int> = emptySet()): ClipProblem =
        assertThrows(ClipCannotPlayException::class.java) { requirePlayable(file, screenHdr) }.problem

    private fun file(vararg tracks: MediaFormat): File = folder.newFile().apply { addTracks(*tracks) }

    private fun File.addTracks(vararg tracks: MediaFormat) =
        tracks.forEach { ShadowMediaExtractor.addTrack(DataSource.toDataSource(path), it, ByteArray(1)) }
}
