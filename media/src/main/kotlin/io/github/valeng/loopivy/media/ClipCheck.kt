package io.github.valeng.loopivy.media

import android.media.MediaCodecInfo.CodecProfileLevel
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

internal fun isInHdr(file: File): Boolean = videoTrackOf(file).isHdr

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
