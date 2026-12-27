package io.github.valeng.loopivy.media

import java.io.File
import java.io.RandomAccessFile

/** The box in the file that says how to add Dolby Vision to the video, for the profiles 8 and up. */
private const val LABEL = "dvvC"

/** Every player skips a box of this type. */
private const val NOTHING = "free"

/** The only profile here that is also an ordinary video. Phones film in it. */
private const val PROFILE_WITH_BASE = 8

/** What comes before the boxes in the list of formats, and in the format of a video. */
private const val LIST_FIELDS = 8
private const val VIDEO_FIELDS = 78

private const val HALF_BYTE = 4

/** What is under the Dolby Vision, by its number in the label. Any other is not HDR, or has colours of its own. */
private val BASES = mapOf(1 to Hdr.HDR10, 4 to Hdr.HLG)

/**
 * Lets a clip in Dolby Vision that this TV refuses play as the ordinary HDR video that is in it, when the screen shows
 * that. The file then no longer says that it is Dolby Vision. Every picture stays as it was, and decoders skip the
 * notes for Dolby Vision that lie between them.
 *
 * Use it on an incoming file, before [makePlayable]. [screenHdr] is what [hdrOfScreen] says.
 *
 * @return the kind of HDR that the clip has now, for the user, or null when it stayed as it was.
 */
fun playWithoutDolbyVision(file: File, screenHdr: Set<Int>): String? =
    if (isRefusedDolbyVision(file, screenHdr)) hideLabel(file, screenHdr)?.title else null

/** Null when the screen does not show what is under the Dolby Vision. The file is as it was then. */
private fun hideLabel(file: File, screenHdr: Set<Int>): Hdr? = RandomAccessFile(file, "rw").use { mp4 ->
    val label = mp4.dolbyVisionLabel()
    val base = label?.let(mp4::baseUnder)?.takeIf { it.onScreen in screenHdr }
    if (base != null) {
        mp4.rename(label, NOTHING)
        mp4.fd.sync()
    }
    base
}

private fun isRefusedDolbyVision(file: File, screenHdr: Set<Int>): Boolean = try {
    val video = videoTrackOf(file)
    video.hdr == Hdr.DOLBY_VISION && problemWith(video, screenHdr) != null
} catch (_: ClipCannotPlayException) {
    false
}

private fun RandomAccessFile.dolbyVisionLabel(): Box? {
    val video = movie()?.let(::videoIn)
    val formats = listOf("minf", "stbl", "stsd").fold(video) { box, type -> box?.let { child(it, type) } }
        ?: return null
    return childrenOf(formats.after(LIST_FIELDS))
        .filter { it.type == "hvc1" || it.type == "hev1" }
        .firstNotNullOfOrNull { child(it.after(VIDEO_FIELDS), LABEL) }
}

/** After two bytes with a version come the profile, in seven bits, and two bytes later the number of the base. */
private fun RandomAccessFile.baseUnder(label: Box): Hdr? {
    seek(label.start + 2)
    val profile = read() shr 1
    skipBytes(1)
    val base = read() shr HALF_BYTE
    return BASES[base].takeIf { profile == PROFILE_WITH_BASE }
}
