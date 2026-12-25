package io.github.valeng.loopivy.media

import java.io.File
import java.io.RandomAccessFile
import kotlin.math.ceil

private const val HEADER_BYTES = 8
private const val TYPE_BYTES = 4
private const val UNSIGNED = 0xFFFFFFFFL

/** A part of an MP4 file, without its header. */
private class Box(val type: String, val start: Long, val end: Long)

/**
 * Makes an MP4 file last longer, by a [factor] just under 1, without touching the pictures. MP4 counts time in ticks,
 * so it only takes fewer ticks per second. The video has its own number, and the file as a whole has another: with only
 * the first, the player would stop at the old length and miss the last frames.
 *
 * Each number is written in one go, and the file plays whichever of them are changed.
 *
 * @return false when the file has no video with such a number.
 */
internal fun slowDown(file: File, factor: Double): Boolean = RandomAccessFile(file, "rw").use { mp4 ->
    val movie = mp4.child(Box("", 0, mp4.length()), "moov") ?: return false
    val video = mp4.childrenOf(movie).mapNotNull { mp4.child(it, "mdia") }.firstOrNull(mp4::isVideo) ?: return false
    listOfNotNull(mp4.child(movie, "mvhd"), mp4.child(video, "mdhd")).forEach { mp4.slowDown(it, factor) }
    mp4.fd.sync()
    true
}

/** After the version come two dates, in 32 or 64 bits, and then the ticks per second. */
private fun RandomAccessFile.slowDown(clock: Box, factor: Double) {
    seek(clock.start)
    val dateBytes = if (read() == 0) Int.SIZE_BYTES else Long.SIZE_BYTES
    val place = clock.start + Int.SIZE_BYTES + 2 * dateBytes
    seek(place)
    val ticks = readInt()
    seek(place)
    // Always below the target, because a hair above it is what the decoder refuses.
    writeInt((ceil(ticks * factor).toInt() - 1).coerceAtLeast(1))
}

private fun RandomAccessFile.isVideo(media: Box): Boolean {
    val handler = child(media, "hdlr") ?: return false
    seek(handler.start + 2 * Int.SIZE_BYTES)
    return readType() == "vide"
}

private fun RandomAccessFile.child(parent: Box, type: String): Box? = childrenOf(parent).find { it.type == type }

private fun RandomAccessFile.childrenOf(parent: Box): Sequence<Box> = sequence {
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
