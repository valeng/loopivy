package io.github.valeng.loopivy.media

import android.media.MediaFormat
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.MediaFormatUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.inspector.MediaExtractorCompat
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

private const val LOG_TAG = "Loopivy"
private const val MICROS_PER_BYTE = 8_000_000L

/** 12 Mbit/s at 1080p and 30 frames per second. Most clips need less, and film grain would take more. */
private const val PIXELS_PER_BIT = 5
private const val USUAL_SPEED = 30f

/** This TV cannot make a part of a clip anew. [code] says where it went wrong, for a bug report. */
class ExactCutException(val code: String, cause: Throwable? = null) : IOException("No exact cut: $code", cause)

/** Makes the video anew, as H.264. Use [exactCut], which avoids it when possible. */
@OptIn(UnstableApi::class)
internal class ExactCut(private val file: File, private val startMicros: Long, private val endMicros: Long) : Cut {
    private val maxBitsPerSecond = readVideo(file) { _, format ->
        videoOf(format).run { (width.toLong() * height * frameRate).toLong() / PIXELS_PER_BIT }
    }

    override val sizeBytes: Long = maxBitsPerSecond * (endMicros - startMicros) / MICROS_PER_BYTE

    override fun writeTo(output: FileOutputStream, onProgress: (Long) -> Unit) = try {
        readVideo(file) { video, format -> make(video, format, output, onProgress) }
        onProgress(sizeBytes)
    } catch (e: IllegalStateException) {
        // What Android's decoders throw when they break down on the way.
        throw logged(ExactCutException("DECODER", e))
    } catch (e: ExactCutException) {
        throw logged(e)
    }

    private fun make(
        video: MediaExtractorCompat,
        format: MediaFormat,
        output: FileOutputStream,
        onProgress: (Long) -> Unit,
    ) {
        val began = System.nanoTime()
        val kept = videoOf(format)
        var frames = 0
        FrameReader(video, format).use { reader ->
            Mp4File(output).use { mp4 ->
                var track = 0
                H264Encoder(kept, maxBitsPerSecond.toInt()) { bytes, info ->
                    mp4.writeSampleData(track, bytes, info)
                }.use { encoder ->
                    track = mp4.addTrack(encoder.format())
                    reader.forEachFrame(startMicros until endMicros) { frame, time ->
                        encoder.add(frame, time - startMicros)
                        frames++
                        onProgress(sizeBytes * (time - startMicros) / (endMicros - startMicros))
                    }
                    encoder.finish()
                }
            }
            val millis = (System.nanoTime() - began) / 1_000_000
            Log.i(LOG_TAG, "Exact cut of ${Format.toLogString(kept)} with ${reader.name}: $frames frames in $millis ms")
        }
    }
}

private fun logged(problem: ExactCutException) = problem.also { Log.w(LOG_TAG, it.message, it) }

/** The clip's video, with a usual speed when the file does not say. */
@OptIn(UnstableApi::class)
private fun videoOf(format: MediaFormat): Format = MediaFormatUtil.createFormatFromMediaFormat(format).run {
    if (frameRate > 0) this else buildUpon().setFrameRate(USUAL_SPEED).build()
}
