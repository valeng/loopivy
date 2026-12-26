package io.github.valeng.loopivy.media

import android.annotation.SuppressLint
import android.media.MediaCodecInfo.CodecCapabilities
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaCodecInfo.VideoCapabilities
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.io.IOException

/**
 * Refuses a clip that this TV cannot show as a wallpaper.
 *
 * It trusts what the TV reports about itself. Whether Projectivy plays the clip is only known on a real TV.
 *
 * @throws ClipCannotPlayException with the reason to show.
 */
internal fun requirePlayable(file: File) {
    val problem = problemWith(videoTrackOf(file)) ?: return
    throw ClipCannotPlayException(problem)
}

/** Whether this TV can play the clip once it is H.264, after a [change] to the video, such as a smaller size. */
internal fun playsAsH264(file: File, change: (MediaFormat) -> Unit): Boolean = try {
    val video = videoTrackOf(file)
    video.setString(MediaFormat.KEY_MIME, MediaFormat.MIMETYPE_VIDEO_AVC)
    video.setInteger(MediaFormat.KEY_PROFILE, CodecProfileLevel.AVCProfileHigh)
    change(video)
    problemWith(video) == null
} catch (_: ClipCannotPlayException) {
    false
}

private fun videoTrackOf(file: File): MediaFormat {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(file.path)
        return (0 until extractor.trackCount).map(extractor::getTrackFormat).firstOrNull(::isVideo)
            ?: throw ClipCannotPlayException(ClipProblem.NoVideo)
    } catch (e: IOException) {
        throw e as? ClipCannotPlayException ?: ClipCannotPlayException(ClipProblem.NoVideo, e)
    } finally {
        extractor.release()
    }
}

private fun isVideo(track: MediaFormat) = track.mimeType.startsWith("video/")

private fun problemWith(video: MediaFormat): ClipProblem? {
    val decoders = hardwareDecodersFor(video.mimeType).map { it.getCapabilitiesForType(video.mimeType) }
    val forProfile = decoders.filter { it.playsProfileOf(video) }
    val forSize = forProfile.mapNotNull { it.videoCapabilities }.filter { it.playsSizeOf(video) }
    return when {
        video.isHdr -> ClipProblem.Hdr
        decoders.isEmpty() -> ClipProblem.Codec(video.codecName)
        forProfile.isEmpty() -> ClipProblem.Profile(video.codecName)
        forSize.isEmpty() -> ClipProblem.Size(video.width, video.height)
        forSize.none { it.playsSpeedOf(video) } ->
            ClipProblem.FrameRate(video.width, video.height, video.getInteger(MediaFormat.KEY_FRAME_RATE))
        else -> null
    }
}

/**
 * In each list, a decoder for one profile also plays the ones before it, and not every TV lists them all.
 * Levels are left out on purpose: many files claim a higher one than they need, and size and speed are checked.
 */
@SuppressLint("InlinedApi") // Only compared with numbers in the file. An older Android does not report the newer ones.
private val PROFILE_LADDERS = mapOf(
    MediaFormat.MIMETYPE_VIDEO_AVC to listOf(
        CodecProfileLevel.AVCProfileConstrainedBaseline,
        CodecProfileLevel.AVCProfileBaseline,
        CodecProfileLevel.AVCProfileMain,
        CodecProfileLevel.AVCProfileConstrainedHigh,
        CodecProfileLevel.AVCProfileHigh,
    ),
    MediaFormat.MIMETYPE_VIDEO_HEVC to listOf(
        CodecProfileLevel.HEVCProfileMain,
        CodecProfileLevel.HEVCProfileMain10,
    ),
    MediaFormat.MIMETYPE_VIDEO_AV1 to listOf(
        CodecProfileLevel.AV1ProfileMain8,
        CodecProfileLevel.AV1ProfileMain10,
    ),
)

/** Android 6 does not report a clip's profile. Such a clip gets the benefit of the doubt. */
private fun CodecCapabilities.playsProfileOf(video: MediaFormat): Boolean {
    if (!video.containsKey(MediaFormat.KEY_PROFILE)) return true
    val profile = video.getInteger(MediaFormat.KEY_PROFILE)
    val ladder = PROFILE_LADDERS[video.mimeType].orEmpty()
    val goodEnough = if (profile in ladder) ladder.dropWhile { it != profile } else listOf(profile)
    return profileLevels.any { it.profile in goodEnough }
}

private fun VideoCapabilities.playsSizeOf(video: MediaFormat) =
    isSizeSupported(paddedWidth(video), paddedHeight(video))

private fun VideoCapabilities.playsSpeedOf(video: MediaFormat): Boolean {
    val framesPerSecond = video.framesPerSecond ?: return true
    return areSizeAndRateSupported(paddedWidth(video), paddedHeight(video), framesPerSecond.toDouble())
}

/** Decoders pad a picture to whole blocks, but Android's check refuses a size that is not padded yet. */
private fun VideoCapabilities.paddedWidth(video: MediaFormat) = roundUp(video.width, widthAlignment)

private fun VideoCapabilities.paddedHeight(video: MediaFormat) = roundUp(video.height, heightAlignment)

private fun roundUp(size: Int, step: Int) = (size + step - 1) / step * step
