package io.github.valeng.loopivy.media

import java.io.RandomAccessFile

private const val HEADER_BYTES = 8
private const val TYPE_BYTES = 4
private const val UNSIGNED = 0xFFFFFFFFL

/** A part of an MP4 file, without its header. */
internal class Box(val type: String, val start: Long, val end: Long) {
    /** The boxes in some boxes come after a few other [bytes]. */
    fun after(bytes: Int) = Box(type, start + bytes, end)
}

/** What describes the first video, or null when the file is not an MP4 file with one. */
internal fun RandomAccessFile.videoIn(movie: Box): Box? =
    childrenOf(movie).mapNotNull { child(it, "mdia") }.firstOrNull(::isVideo)

internal fun RandomAccessFile.movie(): Box? = child(Box("", 0, length()), "moov")

private fun RandomAccessFile.isVideo(media: Box): Boolean {
    val handler = child(media, "hdlr") ?: return false
    seek(handler.start + 2 * Int.SIZE_BYTES)
    return readType() == "vide"
}

internal fun RandomAccessFile.child(parent: Box, type: String): Box? = childrenOf(parent).find { it.type == type }

internal fun RandomAccessFile.childrenOf(parent: Box): Sequence<Box> = sequence {
    var place = parent.start
    while (place + HEADER_BYTES <= parent.end) {
        seek(place)
        val shortSize = readInt().toLong() and UNSIGNED
        val type = readType()
        val size = if (shortSize == 1L) readLong() else shortSize
        if (size !in HEADER_BYTES..parent.end - place) break
        yield(Box(type, filePointer, place + size))
        place += size
    }
}

private fun RandomAccessFile.readType(): String =
    ByteArray(TYPE_BYTES).also(::readFully).toString(Charsets.ISO_8859_1)

/** For a box of less than 4 GB, whose type is the last part of its header. */
internal fun RandomAccessFile.rename(box: Box, type: String) {
    seek(box.start - TYPE_BYTES)
    write(type.toByteArray(Charsets.ISO_8859_1))
}
