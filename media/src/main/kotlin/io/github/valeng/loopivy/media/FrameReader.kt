package io.github.valeng.loopivy.media

import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo.CodecCapabilities
import android.media.MediaFormat
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.inspector.MediaExtractorCompat
import java.io.Closeable
import java.io.File
import java.io.IOException

private const val WAIT_MICROS = 5_000L

/** Ten seconds without a sign of life. */
private const val WAITS = 2_000

/**
 * The frames of [video] as the TV's own decoder gives them, one after the other.
 *
 * @throws RemakeException when it gives none.
 */
@OptIn(UnstableApi::class)
internal class FrameReader(private val video: MediaExtractorCompat, format: MediaFormat) : Closeable {
    val name = readerOf(format) ?: throw RemakeException("NO_DECODER")
    private val decoder = MediaCodec.createByCodecName(name)
    private val info = MediaCodec.BufferInfo()
    private var allRead = false

    init {
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, CodecCapabilities.COLOR_FormatYUV420Flexible)
        // Nobody watches, so the real speed does not matter, and some decoders refuse it. See fitSpeed.
        format.setFloat(MediaFormat.KEY_FRAME_RATE, FILM_SPEED)
        try {
            decoder.configure(format, null, null, 0)
            decoder.start()
        } catch (e: IllegalArgumentException) {
            throw giveUp(e)
        } catch (e: IllegalStateException) {
            throw giveUp(e)
        }
    }

    /** [action] gets each frame that shows in [part]. The decoder goes through the ones before it at full speed. */
    fun forEachFrame(part: LongRange, action: (Image, Long) -> Unit) {
        video.seekTo(part.first, MediaExtractorCompat.SEEK_TO_PREVIOUS_SYNC)
        var waits = 0
        while (waits < WAITS) {
            feed()
            val buffer = decoder.dequeueOutputBuffer(info, WAIT_MICROS)
            if (buffer >= 0) {
                waits = 0
                val time = info.presentationTimeUs
                val isFrame = info.size > 0
                if (isFrame && time in part) use(buffer) { action(it, time) }
                decoder.releaseOutputBuffer(buffer, false)
                if (isFrame && time > part.last || info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            } else {
                waits++
            }
        }
        throw RemakeException("DECODER_STUCK")
    }

    private fun feed() {
        val buffer = if (allRead) -1 else decoder.dequeueInputBuffer(0)
        if (buffer < 0) return
        val bytes = video.readSampleData(decoder.getInputBuffer(buffer)!!, 0)
        allRead = bytes < 0
        if (allRead) {
            decoder.queueInputBuffer(buffer, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        } else {
            decoder.queueInputBuffer(buffer, 0, bytes, video.sampleTime, 0)
            video.advance()
        }
    }

    private fun use(buffer: Int, action: (Image) -> Unit) =
        (decoder.getOutputImage(buffer) ?: throw RemakeException("NO_PICTURE")).use(action)

    private fun giveUp(cause: Exception): RemakeException {
        close()
        return RemakeException("DECODER", cause)
    }

    override fun close() = decoder.release()
}

/** Whether a decoder on this TV really reads the video, by its first picture. */
@OptIn(UnstableApi::class)
internal fun givesWholePicture(file: File): Boolean = try {
    readVideo(file) { video, format ->
        val first = video.sampleTime
        var isWhole = false
        FrameReader(video, format).use { reader ->
            reader.forEachFrame(first..first) { frame, _ ->
                isWhole = frame.cropRect.run { width() == format.width && height() == format.height }
            }
        }
        isWhole
    }
} catch (_: IOException) {
    false
} catch (_: IllegalStateException) {
    // What Android's decoders throw when they break down.
    false
}
