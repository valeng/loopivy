package io.github.valeng.loopivy.media

import android.media.MediaDataSource
import java.io.File
import java.io.IOException

/** A video on another computer. Breaks off after [breaksAfter] reads. */
internal class FarVideo(file: File, private val breaksAfter: Int = Int.MAX_VALUE) : MediaDataSource() {
    private val bytes = file.readBytes()
    var reads = 0
    var bytesRead = 0L

    override fun getSize() = bytes.size.toLong()

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (reads++ >= breaksAfter) throw IOException("Gone")
        if (position >= bytes.size) return -1
        val count = minOf(size, bytes.size - position.toInt())
        bytes.copyInto(buffer, offset, position.toInt(), position.toInt() + count)
        bytesRead += count
        return count
    }

    override fun close() = Unit
}
