package io.github.valeng.loopivy.shares

import java.util.concurrent.TimeUnit

/** Some 1.3 seconds on a fast home network. */
private const val MOST_PARTS = 32

/** Longer than most pauses of a Wi-Fi. */
private const val MOST_SECONDS = 3L

private const val BITS = 8

/**
 * How many bits of this video arrive per second. Reads it in order, as for a player, and starts again at its end. The
 * first part does not count, because the connection has to open for it. Slow.
 *
 * @throws ShareException when the video does not come.
 */
public fun SharedFile.measureSpeed(nanoTime: () -> Long = System::nanoTime): Long {
    val part = ByteArray(minOf(BLOCK_BYTES.toLong(), sizeBytes).toInt())
    val starts = generateSequence(0L) { (it + BLOCK_BYTES).takeIf { next -> next < sizeBytes } ?: 0L }.iterator()
    fun readNext(): Int {
        val start = starts.next()
        return minOf(part.size.toLong(), sizeBytes - start).toInt().also { readAll(start, part, it) }
    }
    readNext()
    val began = nanoTime()
    var parts = 0
    var bytes = 0L
    var nanos = 0L
    while (parts++ < MOST_PARTS && nanos < TimeUnit.SECONDS.toNanos(MOST_SECONDS)) {
        bytes += readNext()
        nanos = nanoTime() - began
    }
    return bytes * BITS * TimeUnit.SECONDS.toNanos(1) / nanos.coerceAtLeast(1)
}
