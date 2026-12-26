package io.github.valeng.loopivy.media

import android.media.MediaFormat
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.roundToInt

/** 6 Mbit/s at 1080p and 30 frames per second. See `docs/ENCODING.md`. */
private const val PIXELS_PER_BIT = 10

private const val WORTHWHILE = 0.75

/** The long and the short side of the picture. The first one that the TV plays is used. */
private val PICTURES = listOf(1920 to 1080, 1280 to 720)

/** This TV cannot make a smaller version. [code] says where it went wrong, for a bug report. */
class ShrinkException(val code: String, cause: Throwable) : IOException("Not made smaller: $code", cause)

/** A whole clip in a smaller file of at most [sizeBytes]. Its picture is [width] x [height], as it is stored. */
class Shrink(val width: Int, val height: Int, private val cut: Cut) : Cut by cut {
    override fun writeTo(output: FileOutputStream, onProgress: (Long) -> Unit) = try {
        cut.writeTo(output, onProgress)
    } catch (e: RemakeException) {
        throw ShrinkException(e.code, e)
    }
}

/**
 * The clip as H.264 of at most 1080p. Null when that saves less than a quarter, because it costs some quality, and when
 * this TV cannot play it. Reads the file, so not from the main thread.
 */
fun shrinkOf(file: File): Shrink? {
    val (video, duration) = videoIn(file) ?: return null
    val target = PICTURES.map { (long, short) -> video.within(long, short) }.find { size ->
        playsAsH264(file) {
            it.setInteger(MediaFormat.KEY_WIDTH, size.width)
            it.setInteger(MediaFormat.KEY_HEIGHT, size.height)
        }
    }
    return target?.run { Shrink(width, height, Remake(file, 0, duration) { this }) }
        ?.takeIf { it.sizeBytes < file.length() * WORTHWHILE }
}

/** The video and how long it lasts, or null when the file does not say. */
@OptIn(UnstableApi::class)
private fun videoIn(file: File): Pair<Format, Long>? = try {
    readVideo(file) { _, format ->
        if (format.containsKey(MediaFormat.KEY_DURATION)) {
            videoOf(format) to format.getLong(MediaFormat.KEY_DURATION)
        } else {
            null
        }
    }
} catch (_: ClipCutException) {
    null
}

/** The largest size of the same shape that fits, and never a larger one. */
@OptIn(UnstableApi::class)
private fun Format.within(long: Int, short: Int): Target {
    val scale = minOf(1.0, long.toDouble() / maxOf(width, height), short.toDouble() / minOf(width, height))
    return Target(even(width * scale), even(height * scale), PIXELS_PER_BIT)
}

/** H.264 stores colours for two by two pixels. */
private fun even(size: Double): Int = (size / 2).roundToInt() * 2
