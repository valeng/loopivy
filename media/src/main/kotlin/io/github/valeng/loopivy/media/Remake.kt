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
private const val MICROS_PER_SECOND = 1_000_000L

private const val USUAL_SPEED = 30f

/** Pictures to look at for the speed. Enough to even out times in whole milliseconds. */
private const val MEASURED = 240

/** This TV cannot make a clip anew. [code] says where it went wrong, for a bug report. */
class RemakeException(val code: String, cause: Throwable? = null) : IOException("Not made anew: $code", cause)

/**
 * What a clip becomes when it is made anew. More [pixelsPerBit] make a smaller file, and cost some quality. Of every
 * [keepsOneIn] pictures it keeps the first.
 */
internal class Target(val width: Int, val height: Int, val pixelsPerBit: Int, val keepsOneIn: Int = 1)

/**
 * Makes a part of a clip anew, as H.264. Use [exactCut], [shrinkOf] or [playableVersionsOf], which avoid it when it
 * does not help.
 */
@OptIn(UnstableApi::class)
internal class Remake(
    private val file: File,
    private val startMicros: Long,
    private val endMicros: Long,
    target: (Format) -> Target,
) : Cut {
    private val source = readVideo(file, ::videoOf)
    private val aim = target(source)
    private val video = source.buildUpon().setWidth(aim.width).setHeight(aim.height)
        .setFrameRate(source.frameRate / aim.keepsOneIn).build()
    private val maxBitsPerSecond = (aim.width.toLong() * aim.height * video.frameRate).toLong() / aim.pixelsPerBit

    /** At most. The encoder may use up one second's worth more at the start. */
    override val sizeBytes: Long = maxBitsPerSecond * (endMicros - startMicros + MICROS_PER_SECOND) / MICROS_PER_BYTE

    override fun writeTo(output: FileOutputStream, onProgress: (Long) -> Unit) = try {
        readVideo(file) { extractor, format -> make(extractor, format, output, onProgress) }
        onProgress(sizeBytes)
    } catch (e: IllegalStateException) {
        // What Android's decoders throw when they break down on the way.
        throw logged(RemakeException("DECODER", e))
    } catch (e: RemakeException) {
        throw logged(e)
    }

    private fun make(
        extractor: MediaExtractorCompat,
        format: MediaFormat,
        output: FileOutputStream,
        onProgress: (Long) -> Unit,
    ) {
        val began = System.nanoTime()
        var frames = 0
        FrameReader(extractor, format).use { reader ->
            Mp4File(output).use { mp4 ->
                var track = 0
                H264Encoder(source, video, maxBitsPerSecond.toInt()) { bytes, info ->
                    mp4.writeSampleData(track, bytes, info)
                }.use { encoder ->
                    track = mp4.addTrack(encoder.format())
                    reader.forEachFrame(startMicros until endMicros) { frame, time ->
                        if (frames++ % aim.keepsOneIn == 0) encoder.add(frame, time - startMicros)
                        onProgress(sizeBytes * (time - startMicros) / (endMicros - startMicros))
                    }
                    encoder.finish()
                }
            }
            val millis = (System.nanoTime() - began) / 1_000_000
            Log.i(LOG_TAG, "Made ${Format.toLogString(video)} with ${reader.name}: $frames frames in $millis ms")
        }
    }
}

private fun logged(problem: RemakeException) = problem.also { Log.w(LOG_TAG, it.message, it) }

/** The clip's video, with its measured speed when the file does not say it, as WebM files do not. */
@OptIn(UnstableApi::class)
internal fun videoOf(extractor: MediaExtractorCompat, format: MediaFormat): Format =
    MediaFormatUtil.createFormatFromMediaFormat(format).run {
        if (frameRate > 0) this else buildUpon().setFrameRate(extractor.measuredSpeed() ?: USUAL_SPEED).build()
    }

/** Pictures per second at the start of the video. Null when there is only one. Leaves the extractor further on. */
@OptIn(UnstableApi::class)
internal fun MediaExtractorCompat.measuredSpeed(): Float? {
    val times = generateSequence { sampleTime.takeIf { it >= 0 }?.also { advance() } }.take(MEASURED).sorted().toList()
    // They are not stored in the order they show, so some of the last ones are missing.
    val whole = times.take((times.size + 1) / 2)
    val micros = if (whole.isEmpty()) 0 else whole.last() - whole.first()
    return if (micros == 0L) null else (whole.size - 1) * MICROS_PER_SECOND.toFloat() / micros
}
