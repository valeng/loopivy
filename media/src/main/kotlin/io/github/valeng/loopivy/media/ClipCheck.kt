package io.github.valeng.loopivy.media

import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import java.io.File
import java.io.IOException
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Refuses a clip that this TV cannot show as a wallpaper.
 *
 * It trusts what the TV reports about itself. Whether Projectivy plays the clip is only known on a real TV.
 * [screenHdr] is what [hdrOfScreen] says.
 *
 * @throws ClipCannotPlayException with the reason to show.
 */
internal fun requirePlayable(file: File, screenHdr: Set<Int>) = requirePlayable(videoTrackOf(file), screenHdr)

internal fun requirePlayable(video: MediaFormat, screenHdr: Set<Int>) {
    val problem = problemWith(video, screenHdr) ?: return
    throw ClipCannotPlayException(problem)
}

/** Whether this TV plays [video] once it is made anew as H.264 like [target]. */
internal fun playsAsH264(video: MediaFormat, target: Target): Boolean {
    val made = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, target.width, target.height)
    made.setInteger(MediaFormat.KEY_PROFILE, CodecProfileLevel.AVCProfileHigh)
    val speed = video.framesPerSecond?.let { ceil(it / target.keepsOneIn.toFloat()).toInt() }
    if (speed != null) made.setInteger(MediaFormat.KEY_FRAME_RATE, speed)
    return video.hdr == null && problemWith(made) == null
}

/** What Android says about the video, and its measured speed when Android does not know that. Null without a video. */
@OptIn(UnstableApi::class)
internal fun videoTrackOrNull(file: File): MediaFormat? = videoTrackOrNull(placeOf(file)) { setDataSource(file.path) }

@OptIn(UnstableApi::class)
internal fun videoTrackOrNull(place: VideoPlace, open: MediaExtractor.() -> Unit): MediaFormat? = try {
    videoTrackOf(open).also { track ->
        val speed = if (track.framesPerSecond == null) readVideo(place) { video, _ -> video.measuredSpeed() } else null
        if (speed != null) track.setInteger(MediaFormat.KEY_FRAME_RATE, speed.roundToInt())
    }
} catch (_: ClipCutException) {
    null
} catch (_: ClipCannotPlayException) {
    null
}

internal fun videoTrackOf(file: File): MediaFormat = videoTrackOf { setDataSource(file.path) }

internal fun videoTrackOf(open: MediaExtractor.() -> Unit): MediaFormat {
    val extractor = MediaExtractor()
    try {
        extractor.open()
        return (0 until extractor.trackCount).map(extractor::getTrackFormat).firstOrNull(::isVideo)
            ?: throw ClipCannotPlayException(ClipProblem.NoVideo)
    } catch (e: IOException) {
        throw e as? ClipCannotPlayException ?: ClipCannotPlayException(ClipProblem.NoVideo, e)
    } finally {
        extractor.release()
    }
}

private fun isVideo(track: MediaFormat) = track.mimeType.startsWith("video/")

internal fun problemWith(video: MediaFormat, screenHdr: Set<Int> = emptySet()): ClipProblem? {
    val hdr = video.hdr
    val decoders = hardwareDecodersFor(video.mimeType).map { it.getCapabilitiesForType(video.mimeType) }
    val forProfile = decoders.filter { it.playsProfileOf(video) }
    val forSize = forProfile.mapNotNull { it.videoCapabilities }.filter { it.playsSizeOf(video) }
    return when {
        hdr != null && hdr.onScreen !in screenHdr -> ClipProblem.Hdr(hdr.title)
        decoders.isEmpty() -> ClipProblem.Codec(video.codecName)
        forProfile.isEmpty() -> ClipProblem.Profile(video.codecName)
        forSize.isEmpty() -> ClipProblem.Size(video.width, video.height)
        forSize.none { it.playsSpeedOf(video) } ->
            ClipProblem.FrameRate(video.width, video.height, video.getInteger(MediaFormat.KEY_FRAME_RATE))
        else -> null
    }
}
