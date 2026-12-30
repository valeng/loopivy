package io.github.valeng.loopivy.media

import android.media.MediaDataSource
import java.nio.ByteBuffer
import kotlin.math.ceil

/**
 * What makes an MP4 video last longer, by a [factor] just under 1, without touching the pictures. MP4 counts time in
 * ticks, so it only takes fewer ticks per second. The video has its own number, and the file as a whole has another:
 * with only the first, the player would stop at the old length and miss the last frames.
 *
 * Each number is one change, and the file plays whichever of them are made. None when it has no video with such a
 * number.
 */
internal fun MediaDataSource.slowerClock(factor: Double): List<Change> {
    val movie = movie() ?: return emptyList()
    val clocks = videoIn(movie)?.let { listOfNotNull(child(movie, "mvhd"), child(it, "mdhd")) }
    return clocks.orEmpty().map { slower(it, factor) }
}

/** After the version come two dates, in 32 or 64 bits, and then the ticks per second. */
private fun MediaDataSource.slower(clock: Box, factor: Double): Change {
    val dateBytes = if (byteAt(clock.start) == 0) Int.SIZE_BYTES else Long.SIZE_BYTES
    val place = clock.start + Int.SIZE_BYTES + 2 * dateBytes
    val ticks = bytesAt(place, Int.SIZE_BYTES).getInt()
    // Always below the target, because a hair above it is what the decoder refuses.
    val fewer = (ceil(ticks * factor).toInt() - 1).coerceAtLeast(1)
    return Change(place, ByteBuffer.allocate(Int.SIZE_BYTES).putInt(fewer).array())
}
