package io.github.valeng.loopivy.media

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.MediaFormatUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.muxer.BufferInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.FileOutputStream
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

private const val FRAME = 40_000L

@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class Mp4FileTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `stops at the wanted length`() {
        val file = folder.newFile()
        val video = formatsOf(resource(H264_TURNED)).first { it.mimeType == H264 }
        FileOutputStream(file).use { output ->
            Mp4File(output, 3 * FRAME).use {
                val track = it.addTrack(MediaFormatUtil.createFormatFromMediaFormat(video))
                for (time in 0 until 5 * FRAME step FRAME) {
                    val frame = ByteBuffer.wrap(byteArrayOf(0, 0, 0, 1, 0x65, 1))
                    it.writeSampleData(track, frame, BufferInfo(time, frame.remaining(), C.BUFFER_FLAG_KEY_FRAME))
                }
            }
        }
        assertEquals(listOf(0, FRAME, 2 * FRAME), framesOf(file).keys.sorted())
    }
}
