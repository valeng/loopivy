package io.github.valeng.loopivy

import android.media.MediaDataSource
import io.github.valeng.loopivy.shares.SharedFile
import java.io.IOException

/** A video on a computer, for a picture of it. Reading ends when nobody [isWanted] it any more. */
class FarVideo(private val file: SharedFile, private val sizeBytes: Long, private val isWanted: () -> Boolean) :
    MediaDataSource() {
    override fun getSize() = sizeBytes

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (!isWanted()) throw IOException("The remote has moved on")
        return file.read(position, buffer, offset, size)
    }

    /** Whoever opened [file] closes it: not everyone who reads a video does. */
    override fun close() = Unit
}
