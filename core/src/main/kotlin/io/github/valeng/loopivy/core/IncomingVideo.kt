package io.github.valeng.loopivy.core

private const val BOX_NAME_LENGTH = 4
private const val PACKET_BYTES = 188
private const val PACKET_MARKER: Byte = 0x47
private const val MAX_NAME_LENGTH = 100

/** How much of a file [startsLikeVideo] looks at. */
public const val VIDEO_START_BYTES: Int = PACKET_BYTES + 1

private val MATROSKA_START = listOf(0x1A, 0x45, 0xDF, 0xA3).map(Int::toByte)
private val MP4_BOXES = setOf("ftyp", "moov", "mdat", "wide", "free", "skip")

/**
 * A quick look at the first [VIDEO_START_BYTES], to refuse a photo or a document before it is copied.
 * It covers the containers that every Android reads. Whether the video plays is checked on the whole file.
 */
public fun startsLikeVideo(start: ByteArray): Boolean =
    boxNameIn(start) in MP4_BOXES ||
        start.take(MATROSKA_START.size) == MATROSKA_START ||
        start.getOrNull(0) == PACKET_MARKER && start.getOrNull(PACKET_BYTES) == PACKET_MARKER

/** An MP4 file starts with the length of its first box, in four bytes, and then the name. */
private fun boxNameIn(start: ByteArray) =
    String(start, Charsets.ISO_8859_1).drop(BOX_NAME_LENGTH).take(BOX_NAME_LENGTH)

/** A short, single-line name to show, from a file name that someone else chose. Empty when nothing is left. */
public fun clipNameOf(fileName: String): String {
    val name = fileName.substringAfterLast('/').substringAfterLast('\\').filterNot(Char::isISOControl)
    val withoutEnding = name.substringBeforeLast('.').trim().ifEmpty { name.trim() }
    val end = if (withoutEnding.getOrNull(MAX_NAME_LENGTH - 1)?.isHighSurrogate() == true) 1 else 0
    return withoutEnding.take(MAX_NAME_LENGTH - end)
}
