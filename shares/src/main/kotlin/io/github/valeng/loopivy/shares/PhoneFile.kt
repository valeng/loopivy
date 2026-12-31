package io.github.valeng.loopivy.shares

import io.github.valeng.loopivy.phonelink.GoneException
import io.github.valeng.loopivy.phonelink.PhoneLine
import io.github.valeng.loopivy.phonelink.ShelfVideo
import java.io.IOException

/** So many parts are on their way at a time, so that the network never waits for the next question. */
private const val PARTS_AT_ONCE = 4

/**
 * A [video] on the phone, as it was on the phone's list. Only the first part that is read needs a [call]. After trouble
 * the next part calls again. When it is read in order, the next parts are on their way before they are wanted. Not for
 * several threads at a time.
 */
public class PhoneFile(private val video: ShelfVideo, private val call: () -> PhoneLine) : SharedFile {
    private var line: PhoneLine? = null

    /** Where the last part ended. */
    private var end = -1L
    override val sizeBytes: Long get() = video.sizeBytes
    override val changedAtMillis: Long get() = video.changedAtMillis

    override fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int = try {
        val here = line ?: open()
        if (position == end) here.askInOrder(position, length)
        here.read(video.id, position, buffer, offset, length).also { end = position + it }
    } catch (e: GoneException) {
        close()
        throw ShareException(ShareProblem.GONE, e)
    } catch (e: IOException) {
        close()
        throw e as? ShareException ?: ShareException(ShareProblem.NO_ANSWER, e)
    }

    private fun PhoneLine.askInOrder(position: Long, length: Int) {
        repeat(PARTS_AT_ONCE) {
            val start = position + it.toLong() * length
            if (start < sizeBytes) askAhead(video.id, start, minOf(length.toLong(), sizeBytes - start).toInt())
        }
    }

    /** What the player has read so far must not go on in another video. */
    private fun open(): PhoneLine {
        val new = call().also { line = it }
        val now = new.open(video.id)
        if (now.sizeBytes != sizeBytes || now.changedAtMillis != changedAtMillis) {
            throw ShareException(ShareProblem.GONE)
        }
        return new
    }

    override fun close() {
        line?.close()
        line = null
    }
}
