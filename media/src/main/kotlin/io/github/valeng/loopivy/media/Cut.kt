package io.github.valeng.loopivy.media

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

/** Less than one picture at 50 per second, so nobody sees the difference. */
private const val SAME_START_MICROS = 20_000L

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
fun exactCut(context: Context, file: File, startMicros: Long, endMicros: Long): Cut {
    val copyFrom = cutPointsOf(file).startsMicros.find { abs(it - startMicros) < SAME_START_MICROS }
    return if (copyFrom == null) {
        ExactCut(context, file, startMicros, endMicros)
    } else {
        ClipCut(file, copyFrom, endMicros)
    }
}
