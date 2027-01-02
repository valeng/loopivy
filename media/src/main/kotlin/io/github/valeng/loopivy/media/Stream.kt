package io.github.valeng.loopivy.media

import android.media.MediaDataSource
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi

private const val MICROS_PER_BYTE = 8_000_000L
private const val MICROS_PER_SECOND = 1_000_000L

/** What a video asks of the network when it plays from another device. */
class Stream(val sizeBytes: Long, val bitsPerSecond: Long)

/** On average. Null when the video does not say how long it lasts. Reads only parts of it. Slow. */
@OptIn(UnstableApi::class)
fun streamOf(video: MediaDataSource): Stream? {
    val (_, micros) = videoIn(placeOf(video)) ?: return null
    return if (micros > 0) Stream(video.size, video.size * MICROS_PER_BYTE / micros) else null
}

/**
 * At most, for a part of so many [micros] of a video with so many pictures per second. The encoder may use up one
 * second's worth more at the start.
 */
internal fun Target.streamFor(framesPerSecond: Float, micros: Long): Stream {
    val bitsPerSecond = (width.toLong() * height * (framesPerSecond / keepsOneIn)).toLong() / pixelsPerBit
    return Stream(bitsPerSecond * (micros + MICROS_PER_SECOND) / MICROS_PER_BYTE, bitsPerSecond)
}
