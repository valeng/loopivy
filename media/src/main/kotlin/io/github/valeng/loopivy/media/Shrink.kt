package io.github.valeng.loopivy.media

import android.media.MediaFormat
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import java.io.File
import kotlin.math.roundToInt

/** 6 Mbit/s at 1080p and 30 frames per second. See `docs/ENCODING.md`. */
private const val PIXELS_PER_BIT = 10

private const val WORTHWHILE = 0.75

/** Pictures per second. */
private const val SCREEN_SPEED = 60

/** The long and the short side of the picture. The first one that the TV plays is used. */
private val PICTURES = listOf(1920 to 1080, 1280 to 720)

/** 4K has four times the pixels, so it takes longer to make and more room. Only when the user asks for it. */
private val FULL_PICTURE = listOf(3840 to 2160)

/**
 * A whole clip made anew, in a file of at most [sizeBytes]. Its picture is [width] x [height], as it is stored. It has
 * the first of every [keepsOneIn] pictures.
 */
class Shrink(val width: Int, val height: Int, private val cut: Cut, val keepsOneIn: Int = 1) : Cut by cut

/**
 * The clip as H.264 of at most 1080p. Null when that saves less than a quarter, because it costs some quality, and when
 * this TV cannot play it. Reads the file, so not from the main thread.
 */
fun shrinkOf(file: File): Shrink? =
    versionOf(file, PICTURES) { listOf(1) }?.takeIf { it.sizeBytes < file.length() * WORTHWHILE }

/**
 * Versions that play of a clip that this TV refuses: H.264 of at most 1080p, and of at most 4K where that is more and
 * the TV plays it. With fewer pictures per second when it is too fast. Empty when the TV cannot even read the clip
 * slowly, and for HDR, whose colours would come out wrong. Reads the file, so not from the main thread.
 */
fun playableVersionsOf(file: File): List<Shrink> {
    val usual = versionOf(file, PICTURES, ::evenSteps)
    val full = usual?.let { versionOf(file, FULL_PICTURE, ::evenSteps) }?.takeIf { it.width > usual.width }
    return listOfNotNull(usual, full).takeIf { it.isNotEmpty() && givesWholePicture(file) }.orEmpty()
}

/**
 * Every picture, or every second or fourth one: anything else would look jerky. The first is the fullest one that a TV
 * shows, and the last still has the speed of a film.
 */
private fun evenSteps(speed: Float): List<Int> {
    val smooth = generateSequence(1) { it * 2 }.takeWhile { it == 1 || speed / it * JUST_OVER >= FILM_SPEED }.toList()
    return smooth.filter { speed / it <= SCREEN_SPEED * JUST_OVER }.ifEmpty { smooth.takeLast(1) }
}

/** The best one that this TV plays: rather a smaller picture than fewer of them. */
@OptIn(UnstableApi::class)
private fun versionOf(file: File, pictures: List<Pair<Int, Int>>, steps: (Float) -> List<Int>): Shrink? {
    val (video, duration) = videoIn(file) ?: return null
    val track = videoTrackOrNull(file)
    val targets = steps(video.frameRate).flatMap { step ->
        pictures.map { (long, short) -> video.within(long, short, step) }
    }
    val best = targets.find { track != null && playsAsH264(track, it) }
    return best?.run { Shrink(width, height, Remake(file, 0, duration) { this }, keepsOneIn) }
}

/** The video and how long it lasts, or null when the file does not say. */
@OptIn(UnstableApi::class)
private fun videoIn(file: File): Pair<Format, Long>? = try {
    readVideo(file) { extractor, format ->
        if (format.containsKey(MediaFormat.KEY_DURATION)) {
            videoOf(extractor, format) to format.getLong(MediaFormat.KEY_DURATION)
        } else {
            null
        }
    }
} catch (_: ClipCutException) {
    null
}

/** The largest size of the same shape that fits, and never a larger one. */
@OptIn(UnstableApi::class)
private fun Format.within(long: Int, short: Int, step: Int): Target {
    val scale = minOf(1.0, long.toDouble() / maxOf(width, height), short.toDouble() / minOf(width, height))
    return Target(even(width * scale), even(height * scale), PIXELS_PER_BIT, step)
}

/** H.264 stores colours for two by two pixels. */
private fun even(size: Double): Int = (size / 2).roundToInt() * 2
