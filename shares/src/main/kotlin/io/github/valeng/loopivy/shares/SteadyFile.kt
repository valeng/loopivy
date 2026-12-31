package io.github.valeng.loopivy.shares

/** What a computer sends in one answer. A player asks for much less at once, and every question takes time. */
internal const val BLOCK_BYTES: Int = 1_048_576

/**
 * A video for a player, which gets every byte that it asks for, or a [ShareException]. When the connection was lost,
 * this opens the video once more: computers end one that was quiet for some minutes, such as while the TV showed
 * something else. It opens the video at once. Not for several threads at a time.
 */
public class SteadyFile(private val open: () -> SharedFile) : SharedFile {
    private var file = open()
    override val sizeBytes: Long = file.sizeBytes
    override val changedAtMillis: Long = file.changedAtMillis
    private val block = ByteArray(minOf(BLOCK_BYTES.toLong(), sizeBytes).toInt())

    /** Which part of the video is in [block]. */
    private var blockNumber = -1L

    override fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int =
        readByBlock(position, length) { at, done, count ->
            if (at / BLOCK_BYTES != blockNumber) fetch(at / BLOCK_BYTES)
            val from = (at % BLOCK_BYTES).toInt()
            block.copyInto(buffer, offset + done, from, from + count)
        }

    private fun fetch(number: Long) {
        // Until it is complete, it is neither the old part nor the new one.
        blockNumber = -1
        try {
            fill(number * BLOCK_BYTES)
        } catch (e: ShareException) {
            if (e.problem != ShareProblem.NO_ANSWER) throw e
            file = open()
            if (!file.isSameAs(this)) throw ShareException(ShareProblem.GONE, e)
            fill(number * BLOCK_BYTES)
        }
        blockNumber = number
    }

    private fun fill(start: Long) = file.readAll(start, block, minOf(block.size.toLong(), sizeBytes - start).toInt())

    override fun close(): Unit = file.close()
}

/** False when somebody has changed the video, or put another one in its place. */
internal fun SharedFile.isSameAs(other: SharedFile) =
    sizeBytes == other.sizeBytes && changedAtMillis == other.changedAtMillis

/** @throws ShareException also when the video ends before [wanted] bytes of it are in [buffer]. */
internal fun SharedFile.readAll(start: Long, buffer: ByteArray, wanted: Int) {
    var done = 0
    while (done < wanted) {
        val count = read(start + done, buffer, done, wanted - done)
        if (count <= 0) throw ShareException(ShareProblem.GONE)
        done += count
    }
}

/**
 * Splits what a player asks for where a block ends. [readPart] gets the place in the video, how much is done already,
 * and how much to read there. Returns what [SharedFile.read] does.
 */
internal inline fun SharedFile.readByBlock(position: Long, length: Int, readPart: (Long, Int, Int) -> Unit): Int {
    if (position >= sizeBytes) return -1
    val wanted = minOf(length.toLong(), sizeBytes - position).toInt()
    var done = 0
    while (done < wanted) {
        val at = position + done
        val count = minOf(wanted - done, BLOCK_BYTES - (at % BLOCK_BYTES).toInt())
        readPart(at, done, count)
        done += count
    }
    return wanted
}
