package io.github.valeng.loopivy.media

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo.CodecCapabilities
import android.media.MediaFormat
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.inspector.MediaExtractorCompat
import java.io.File

/** Up to here Android makes a picture in time, also on a slow TV. */
private const val FULL_HD_PIXELS = 1920 * 1088

private const val WAIT_MICROS = 100_000L
private const val WAITS = 50

/**
 * A picture of a video larger than Full HD, or null when it is smaller or gives none.
 *
 * Android itself turns the whole frame into a picture before it makes that smaller, and gives up after two seconds. The
 * Chromecast with Google TV needs almost three for 4K. This reads only the dots that the small picture needs.
 */
@OptIn(UnstableApi::class)
internal fun pictureOfLargeVideo(file: File, size: PictureSize): Bitmap? = try {
    readVideo(file) { video, format ->
        val decoder = hardwareDecodersFor(format.mimeType).firstOrNull()
        if (decoder == null || format.width * format.height <= FULL_HD_PIXELS) {
            null
        } else {
            video.seekTo(format.middle, MediaExtractorCompat.SEEK_TO_PREVIOUS_SYNC)
            decodeOne(video, format, decoder.name, size)
        }
    }
} catch (_: ClipCutException) {
    null
}

/** Some clips begin in black. */
private val MediaFormat.middle: Long
    get() = if (containsKey(MediaFormat.KEY_DURATION)) getLong(MediaFormat.KEY_DURATION) / 2 else 0

/** One key frame is enough for a picture, and the decoder hands it over at once when it knows that no more follow. */
@OptIn(UnstableApi::class)
private fun decodeOne(video: MediaExtractorCompat, format: MediaFormat, name: String, size: PictureSize): Bitmap? {
    format.setInteger(MediaFormat.KEY_COLOR_FORMAT, CodecCapabilities.COLOR_FormatYUV420Flexible)
    // A still picture has no speed, and some decoders refuse the real one. See fitSpeed.
    format.setFloat(MediaFormat.KEY_FRAME_RATE, FILM_SPEED)
    val turn = if (format.containsKey(MediaFormat.KEY_ROTATION)) format.getInteger(MediaFormat.KEY_ROTATION) else 0
    val decoder = MediaCodec.createByCodecName(name)
    return try {
        decoder.configure(format, null, null, 0)
        decoder.start()
        val input = decoder.dequeueInputBuffer(WAIT_MICROS * WAITS)
        val bytes = video.readSampleData(decoder.getInputBuffer(input)!!, 0)
        decoder.queueInputBuffer(input, 0, bytes, video.sampleTime, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        decoder.waitForFrame()?.let { decoder.getOutputImage(it) }?.use { it.toPicture(size, turn) }
    } catch (_: IllegalStateException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } finally {
        decoder.release()
    }
}

/** The number of its buffer. Before the frame, a decoder also reports things such as its format. */
private fun MediaCodec.waitForFrame(): Int? {
    val info = MediaCodec.BufferInfo()
    repeat(WAITS) {
        val buffer = dequeueOutputBuffer(info, WAIT_MICROS)
        if (buffer >= 0) return buffer.takeIf { info.size > 0 }
    }
    return null
}
