package io.github.valeng.loopivy.media

import android.annotation.SuppressLint
import android.media.MediaCodecInfo.CodecCapabilities
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaCodecInfo.VideoCapabilities
import android.media.MediaFormat

/**
 * What gives the pictures of [video] when it does not have to keep up with them. Null when nothing can. The software
 * decoders come last, and the sizes that they report do not count: those are about keeping up. See [givesWholePicture].
 */
internal fun readerOf(video: MediaFormat): String? = allDecodersFor(video.mimeType).firstOrNull {
    val capabilities = it.getCapabilitiesForType(video.mimeType)
    val fits = !it.isHardware || capabilities.videoCapabilities?.playsSizeOf(video) == true
    fits && capabilities.playsProfileOf(video)
}?.name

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
internal fun CodecCapabilities.playsProfileOf(video: MediaFormat): Boolean {
    if (!video.containsKey(MediaFormat.KEY_PROFILE)) return true
    val profile = video.getInteger(MediaFormat.KEY_PROFILE)
    val ladder = PROFILE_LADDERS[video.mimeType].orEmpty()
    val goodEnough = if (profile in ladder) ladder.dropWhile { it != profile } else listOf(profile)
    return profileLevels.any { it.profile in goodEnough }
}

internal fun VideoCapabilities.playsSizeOf(video: MediaFormat) =
    isSizeSupported(paddedWidth(video), paddedHeight(video))

internal fun VideoCapabilities.playsSpeedOf(video: MediaFormat): Boolean {
    val framesPerSecond = video.framesPerSecond ?: return true
    return areSizeAndRateSupported(paddedWidth(video), paddedHeight(video), framesPerSecond.toDouble())
}

/** Decoders pad a picture to whole blocks, but Android's check refuses a size that is not padded yet. */
private fun VideoCapabilities.paddedWidth(video: MediaFormat) = roundUp(video.width, widthAlignment)

private fun VideoCapabilities.paddedHeight(video: MediaFormat) = roundUp(video.height, heightAlignment)

private fun roundUp(size: Int, step: Int) = (size + step - 1) / step * step
