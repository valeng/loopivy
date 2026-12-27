package io.github.valeng.loopivy.core

private const val BOX_NAME_LENGTH = 4
private const val PACKET_BYTES = 188
private const val PACKET_MARKER: Byte = 0x47
private const val MAX_NAME_LENGTH = 100
private const val SHORT_NAME_LENGTH = 24
private const val SMALL = " (small)"
private const val MICROS_PER_SECOND = 1_000_000
private const val SECONDS_PER_MINUTE = 60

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
    return withoutEnding.shortenedTo(MAX_NAME_LENGTH)
}

/** For a narrow place on the screen. The end stays, because parts of one clip only differ there. */
public fun shortNameOf(clipName: String): String {
    if (clipName.length <= SHORT_NAME_LENGTH) return clipName
    val end = clipName.takeLast(SHORT_NAME_LENGTH / 2 - 1)
    return clipName.shortenedTo(SHORT_NAME_LENGTH / 2) + "…" + if (end.first().isLowSurrogate()) end.drop(1) else end
}

private val TRIMMED_PART = Regex(""" \d+:\d\d–\d+:\d\d$""")

/** Says which part of [clipName] it is, so that several parts can be told apart: "Beach 0:04–0:16". */
public fun trimmedNameOf(clipName: String, startMicros: Long, endMicros: Long): String {
    val part = " ${clockTime(startMicros)}–${clockTime(endMicros)}"
    return clipName.replace(TRIMMED_PART, "").shortenedTo(MAX_NAME_LENGTH - part.length) + part
}

/** For a version of a clip that takes less storage, while both are on the TV. */
public fun smallNameOf(clipName: String): String = clipName.shortenedTo(MAX_NAME_LENGTH - SMALL.length) + SMALL

private fun clockTime(micros: Long): String {
    val seconds = micros / MICROS_PER_SECOND
    return "${seconds / SECONDS_PER_MINUTE}:${(seconds % SECONDS_PER_MINUTE).toString().padStart(2, '0')}"
}

/** Never splits a character that takes two places, such as an emoji. */
private fun String.shortenedTo(length: Int): String {
    val end = if (getOrNull(length - 1)?.isHighSurrogate() == true) 1 else 0
    return take(length - end)
}
