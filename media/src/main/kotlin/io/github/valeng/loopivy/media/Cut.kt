package io.github.valeng.loopivy.media

import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

/** Less than one picture at 50 per second, so nobody sees the difference. */
private const val SAME_START_MICROS = 20_000L

/** 12 Mbit/s at 1080p and 30 frames per second. Most clips need less, and film grain would take more. */
private const val PIXELS_PER_BIT = 5

/** A part of a clip, on its way to a file of its own. The sound is left out: a wallpaper is silent. */
interface Cut {
    /** About how big the new file gets. */
    val sizeBytes: Long

    /**
     * Writes an MP4 file and leaves [output] open. [onProgress] gets the bytes written so far, up to [sizeBytes]. Throw
     * from it to stop.
     */
    fun writeTo(output: FileOutputStream, onProgress: (Long) -> Unit)
}

/**
 * The part of a clip that starts at the wanted picture. It copies the video when that is possible, because making it
 * anew costs time and quality.
 *
 * @throws ClipCutException when there is nothing to cut.
 */
fun exactCut(file: File, startMicros: Long, endMicros: Long): Cut {
    val copyFrom = cutPointsOf(file).startsMicros.find { abs(it - startMicros) < SAME_START_MICROS }
    return if (copyFrom == null) {
        Remake(placeOf(file), startMicros, endMicros) { Target(it.width, it.height, PIXELS_PER_BIT) }
    } else {
        ClipCut(file, copyFrom, endMicros)
    }
}

/** Whether this TV can play the clip once it is H.264, which is what an exact start makes of it. */
fun canCutExactly(file: File): Boolean =
    videoTrackOrNull(file)?.let { playsAsH264(it, Target(it.width, it.height, PIXELS_PER_BIT)) } ?: false
