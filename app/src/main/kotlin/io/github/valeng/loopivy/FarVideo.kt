package io.github.valeng.loopivy

import android.media.MediaDataSource
import io.github.valeng.loopivy.shares.ShareException
import io.github.valeng.loopivy.shares.SharedFile
import java.io.IOException

/** A video on a computer, for what Android says about it. Reading ends when nobody [isWanted] it any more. */
class FarVideo(private val file: SharedFile, private val isWanted: () -> Boolean = { true }) : MediaDataSource() {
    /** Android takes a computer that goes away for the end of the video. */
    @Volatile
    var trouble: ShareException? = null
        private set

    override fun getSize() = file.sizeBytes

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (!isWanted()) throw IOException("The remote has moved on")
        return try {
            file.read(position, buffer, offset, size)
        } catch (e: ShareException) {
            trouble = e
            throw e
        }
    }

    /** Whoever opened [file] closes it: not everyone who reads a video does. */
    override fun close() = Unit
}
