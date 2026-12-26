package io.github.valeng.loopivy.media

import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.io.IOException
import kotlin.math.ceil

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

/** Whether this TV plays [video] once it is made anew as H.264 like [target]. */
internal fun playsAsH264(video: MediaFormat, target: Target): Boolean {
    val made = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, target.width, target.height)
    made.setInteger(MediaFormat.KEY_PROFILE, CodecProfileLevel.AVCProfileHigh)
    val speed = video.framesPerSecond?.let { ceil(it / target.keepsOneIn.toFloat()).toInt() }
    if (speed != null) made.setInteger(MediaFormat.KEY_FRAME_RATE, speed)
    return !video.isHdr && problemWith(made) == null
}

/** What Android says about the video. Null when it finds none. */
internal fun videoTrackOrNull(file: File): MediaFormat? = try {
    videoTrackOf(file)
} catch (_: ClipCannotPlayException) {
    null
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
