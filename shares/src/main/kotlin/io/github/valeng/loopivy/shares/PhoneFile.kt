package io.github.valeng.loopivy.shares

import io.github.valeng.loopivy.phonelink.GoneException
import io.github.valeng.loopivy.phonelink.PhoneLine
import io.github.valeng.loopivy.phonelink.ShelfVideo
import java.io.IOException

/**
 * A [video] on the phone, as it was on the phone's list. Only the first part that is read needs a [call]. After trouble
 * the next part calls again. Not for several threads at a time.
 */
public class PhoneFile(private val video: ShelfVideo, private val call: () -> PhoneLine) : SharedFile {
    private var line: PhoneLine? = null
    override val sizeBytes: Long get() = video.sizeBytes
    override val changedAtMillis: Long get() = video.changedAtMillis

    override fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int = try {
        (line ?: open()).read(video.id, position, buffer, offset, length)
    } catch (e: GoneException) {
        close()
        throw ShareException(ShareProblem.GONE, e)
    } catch (e: IOException) {
        close()
        throw e as? ShareException ?: ShareException(ShareProblem.NO_ANSWER, e)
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
