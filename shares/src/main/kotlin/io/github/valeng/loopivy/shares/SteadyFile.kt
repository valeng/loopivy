package io.github.valeng.loopivy.shares

/** What a computer sends in one answer. A player asks for much less at once, and every question takes time. */
private const val BLOCK_BYTES = 1_048_576

/**
 * A video for a player, which gets every byte that it asks for, or a [ShareException]. When the connection was lost,
 * this opens the video once more: computers end one that was quiet for some minutes, such as while the TV showed
 * something else. It opens the video at once. Not for several threads at a time.
 */
public class SteadyFile(private val open: () -> SharedFile) : SharedFile {
    private var file = open()
    override val sizeBytes: Long = file.sizeBytes
    private val block = ByteArray(minOf(BLOCK_BYTES.toLong(), sizeBytes).toInt())

    /** Which part of the video is in [block]. */
    private var blockNumber = -1L

    override fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
        if (position >= sizeBytes) return -1
        val count = minOf(length.toLong(), sizeBytes - position).toInt()
        var done = 0
        while (done < count) {
            val at = position + done
            if (at / BLOCK_BYTES != blockNumber) fetch(at / BLOCK_BYTES)
            val from = (at % BLOCK_BYTES).toInt()
            val part = minOf(count - done, BLOCK_BYTES - from)
            block.copyInto(buffer, offset + done, from, from + part)
            done += part
        }
        return count
    }

    private fun fetch(number: Long) {
        // Until it is complete, it is neither the old part nor the new one.
        blockNumber = -1
        try {
            fill(number * BLOCK_BYTES)
        } catch (e: ShareException) {
            if (e.problem != ShareProblem.NO_ANSWER) throw e
            file = open()
            if (file.sizeBytes != sizeBytes) throw ShareException(ShareProblem.GONE, e)
            fill(number * BLOCK_BYTES)
        }
        blockNumber = number
    }

    private fun fill(start: Long) {
        val wanted = minOf(block.size.toLong(), sizeBytes - start).toInt()
        var done = 0
        while (done < wanted) {
            val count = file.read(start + done, block, done, wanted - done)
            if (count <= 0) throw ShareException(ShareProblem.GONE)
            done += count
        }
    }

    override fun close(): Unit = file.close()
}
