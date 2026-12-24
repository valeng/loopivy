package io.github.valeng.loopivy.core

/** A few clips more and nothing fits, so this is the time to say so. */
private const val ALMOST_FULL_BYTES = 300_000_000L

/** How full the TV is. */
public data class Storage(val clipsBytes: Long, val freeBytes: Long, val totalBytes: Long) {
    /** Android, other apps and what they keep. */
    val otherBytes: Long get() = (totalBytes - freeBytes - clipsBytes).coerceAtLeast(0)

    val isAlmostFull: Boolean get() = freeBytes < ALMOST_FULL_BYTES

    /** What has to go before something that needs [neededBytes] fits. */
    public fun missingFor(neededBytes: Long): Long = (neededBytes - freeBytes).coerceAtLeast(0)
}
