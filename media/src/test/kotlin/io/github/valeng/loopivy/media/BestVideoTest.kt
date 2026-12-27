package io.github.valeng.loopivy.media

import android.app.Application
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaFormat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

private const val VP9 = MediaFormat.MIMETYPE_VIDEO_VP9

@RunWith(AndroidJUnit4::class)
class BestVideoTest {
    /** As the owner's TV reports it (2026-12-26). */
    @Test
    fun `the kind that needs the smallest file comes first, each with the most that the TV plays`() {
        addDecoder(H264, 3840, 2160, profile = CodecProfileLevel.AVCProfileHigh, speed = 30)
        addDecoder(VP9, 3840, 2160)
        addDecoder(HEVC, 3840, 2160)

        assertEquals("HEVC (up to 4K, 60 fps), VP9 (up to 4K, 60 fps), H.264 (up to 4K, 30 fps)", best())
    }

    @Test
    fun `AV1 comes before all others`() {
        addDecoder(HEVC)
        addDecoder(AV1)

        assertEquals("AV1 (up to 1080p, 60 fps), HEVC (up to 1080p, 60 fps)", best())
    }

    @Test
    fun `a decoder that uses the processor does not count`() {
        addDecoder(AV1, software = true)
        addDecoder(H264, 1280, 720, speed = 30)

        assertEquals("H.264 (up to 720p, 30 fps)", best())
    }

    @Test
    fun `a TV that reports nothing gets no advice`() = assertEquals("", best())

    private fun best() = bestVideoHere(ApplicationProvider.getApplicationContext<Application>().resources)
}
