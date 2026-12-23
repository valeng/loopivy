package io.github.valeng.loopivy.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HardwareDecodersTest {
    @Test
    fun `before Android 10 a software decoder is known by its name`() {
        assertTrue(isSoftwareName("OMX.google.h264.decoder"))
        assertTrue(isSoftwareName("OMX.ffmpeg.hevc.decoder"))
        assertTrue(isSoftwareName("c2.android.av1.decoder"))
    }

    @Test
    fun `before Android 10 a decoder from the chip maker is hardware`() {
        assertFalse(isSoftwareName("OMX.amlogic.avc.decoder.awesome"))
        assertFalse(isSoftwareName("OMX.MTK.VIDEO.DECODER.HEVC"))
        assertFalse(isSoftwareName("c2.qti.avc.decoder"))
    }
}
