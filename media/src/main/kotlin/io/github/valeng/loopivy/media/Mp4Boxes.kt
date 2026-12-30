package io.github.valeng.loopivy.media

import android.media.MediaDataSource
import java.io.EOFException
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer

private const val HEADER_BYTES = 8
private const val TYPE_BYTES = 4
private const val UNSIGNED = 0xFFFFFFFFL

/** A part of an MP4 file, without its header. */
internal class Box(val type: String, val start: Long, val end: Long) {
    /** The boxes in some boxes come after a few other [bytes]. */
    fun after(bytes: Int) = Box(type, start + bytes, end)
}

/** [bytes] to write over the ones at [position] in a video. It stays as long as it was. */
internal class Change(val position: Long, val bytes: ByteArray)

/** An MP4 file on this TV, to read and to change. */
internal class OpenMp4(file: File) : MediaDataSource() {
    private val file = RandomAccessFile(file, "rw")

    override fun getSize() = file.length()

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        file.seek(position)
        return file.read(buffer, offset, size)
    }

    fun make(changes: List<Change>) {
        for (change in changes) {
            file.seek(change.position)
            file.write(change.bytes)
        }
        file.fd.sync()
    }

    override fun close() = file.close()
}

/** What describes the first video, or null when the file is not an MP4 file with one. */
internal fun MediaDataSource.videoIn(movie: Box): Box? =
    childrenOf(movie).mapNotNull { child(it, "mdia") }.firstOrNull(::isVideo)

internal fun MediaDataSource.movie(): Box? = child(Box("", 0, size), "moov")

private fun MediaDataSource.isVideo(media: Box): Boolean {
    val handler = child(media, "hdlr") ?: return false
    return bytesAt(handler.start + 2 * Int.SIZE_BYTES, TYPE_BYTES).text() == "vide"
}

internal fun MediaDataSource.child(parent: Box, type: String): Box? = childrenOf(parent).find { it.type == type }

internal fun MediaDataSource.childrenOf(parent: Box): Sequence<Box> = sequence {
    var place = parent.start
    while (place + HEADER_BYTES <= parent.end) {
        val header = bytesAt(place, HEADER_BYTES)
        val shortSize = header.getInt().toLong() and UNSIGNED
        val type = header.text()
        var start = place + HEADER_BYTES
        val size = if (shortSize == 1L) bytesAt(start, Long.SIZE_BYTES).getLong() else shortSize
        if (shortSize == 1L) start += Long.SIZE_BYTES
        if (size !in HEADER_BYTES..parent.end - place) break
        yield(Box(type, start, place + size))
        place += size
    }
}

/** @throws EOFException when the video ends before. */
internal fun MediaDataSource.bytesAt(position: Long, count: Int): ByteBuffer {
    val bytes = ByteArray(count)
    var done = 0
    while (done < count) {
        val more = readAt(position + done, bytes, done, count - done)
        if (more <= 0) throw EOFException()
        done += more
    }
    return ByteBuffer.wrap(bytes)
}

internal fun MediaDataSource.byteAt(position: Long): Int = bytesAt(position, 1).get().toUByte().toInt()

/** The rest of it. */
private fun ByteBuffer.text() = ByteArray(remaining()).also(::get).toString(Charsets.ISO_8859_1)

/** For a box of less than 4 GB, whose type is the last part of its header. */
internal fun Box.renamedTo(type: String) = Change(start - TYPE_BYTES, type.toByteArray(Charsets.ISO_8859_1))
